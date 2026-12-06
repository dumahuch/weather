package io.github.dumahuch.pogodaapp.map

import java.time.Duration
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** Что подгружается заранее: дождь модели (кадры по 15 минут после радара), облака, температура, ветер. */
enum class PreloadKind { Rain, Clouds, Temperature, Wind }

/** Один кадр подгрузки: вид и время (для облаков, температуры и ветра целый час). */
data class PreloadTask(val kind: PreloadKind, val time: Instant)

/** Итог подгрузки: сколько кадров обработано и сколько не удалось. */
data class PreloadResult(val done: Int, val failed: Int)

/**
 * Фоновая подгрузка карты (с 0.8.151 после каждого прогона ICON-D2, а не раз в сутки утром): прогон стартует каждые три
 * часа ([RUN]), файлы DWD появляются примерно через 45–65 минут, и задача проверяет список папки с [FIRST_CHECK] после
 * старта, при необходимости раз в [RETRY] до [RETRY_FOR] ([nextWake]). Как только прогон выложен, все слои модели на
 * шкалу карты ([MapTimeline.range]) ложатся на диск ([ModelFrames]), чтобы карта открывалась без ожидания. Радар
 * заранее не качается (его будущего нет, а последние полтора часа и так грузятся быстро). Что уже лежит на диске от
 * нынешнего прогона, не скачивается второй раз. Решения Димы 05.12.2026: окно три часа, фон только по Wi-Fi.
 */
object MapPreload {
    /** Прогоны ICON-D2 идут каждые три часа (00, 03, ... 21 UTC). */
    val RUN: Duration = Duration.ofHours(3)

    /**
     * Через сколько после старта прогона задача первый раз заглядывает в список папки. DWD выкладывает файлы первых
     * часов через 43–45 мин после старта, весь прогон через 65 мин (замер 05–06.12.2026 по `content.log` и спискам
     * папок); заглянуть пораньше ничего не стоит: список папки это один небольшой запрос.
     */
    val FIRST_CHECK: Duration = Duration.ofMinutes(45)

    /** Если прогона ещё нет (или не всё легло), следующая попытка через столько. */
    val RETRY: Duration = Duration.ofMinutes(10)

    /** Сколько после [FIRST_CHECK] ещё повторять; потом ждать следующего прогона. */
    val RETRY_FOR: Duration = Duration.ofMinutes(60)

    /** Если карту не открывали дольше, фон останавливается: не тратить трафик и батарею на то, что никто не смотрит. */
    val IDLE_STOP: Duration = Duration.ofHours(24)

    /** После стольких неудач подряд работа по этому виду останавливается (пропала сеть, DWD не отвечает). */
    private const val MAX_FAILURES = 3

    /** Прогон, который проверяют в момент [now]: тот, что начался не позже чем [FIRST_CHECK] назад. */
    fun runAt(now: Instant): Instant = MapTimeline.floorTo(now.minus(FIRST_CHECK), RUN)

    /** Первая проверка следующего прогона строго после [now]. */
    fun nextCheck(now: Instant): Instant = runAt(now).plus(RUN).plus(FIRST_CHECK)

    /**
     * Когда задаче проснуться в следующий раз: через [RETRY], если нужен повтор (прогона ещё нет или не всё легло) и
     * повторы этого прогона не вышли за [RETRY_FOR], иначе на первую проверку следующего прогона.
     */
    fun nextWake(now: Instant, retry: Boolean): Instant {
        val again = now.plus(RETRY)
        return if (retry && !again.isAfter(runAt(now).plus(FIRST_CHECK).plus(RETRY_FOR))) again else nextCheck(now)
    }

    /** Карту открывали недавно ([IDLE_STOP]); никогда не открывали: нет. */
    fun wanted(shown: Instant?, now: Instant): Boolean = shown != null && Duration.between(shown, now) <= IDLE_STOP

    /** Номер файла (час прогноза) в прогоне [run] для самого дальнего часа шкалы: когда он выложен, прогон готов. */
    fun lastLead(run: Instant, now: Instant): Int =
        Duration.between(run, MapTimeline.cloudHour(MapTimeline.range(now).second)).toHours().toInt().coerceAtLeast(0)

    /** Кадры для подгрузки (всё, кроме радара): часы облаков, температуры и ветра и дождь модели после радара. */
    fun tasks(now: Instant): List<PreloadTask> =
        MapTimeline.pieces(PreloadKind.entries.toSet(), now)
            .filter { it.kind != PreloadKind.Rain || !MapTimeline.fromRadar(it.time, now) }
            .sortedBy { it.time }

    /**
     * Выполняет [tasks] ([load] на каждый кадр) тремя потоками: дождь по порядку времени одним (кадры часа делят скачанный
     * файл), облака другим, температура и ветер третьим. [stop] остановит работу между кадрами (система прервала
     * задачу). Сбой кадра не останавливает остальные; [MAX_FAILURES] сбоев подряд останавливают поток вида.
     */
    fun run(tasks: List<PreloadTask>, stop: () -> Boolean, log: (String) -> Unit = {}, load: (PreloadTask) -> Unit): PreloadResult {
        val done = AtomicInteger()
        val failed = AtomicInteger()
        val groups = tasks.groupBy { if (it.kind == PreloadKind.Temperature || it.kind == PreloadKind.Wind) "fields" else it.kind.name }
        val workers = groups.map { (name, list) ->
            thread(name = "map-preload-$name") {
                var streak = 0
                try {
                    for (task in list) {
                        if (stop() || streak >= MAX_FAILURES) break
                        try {
                            load(task)
                            done.incrementAndGet()
                            streak = 0
                        } catch (e: Exception) {
                            failed.incrementAndGet()
                            streak++
                            log("${task.kind} ${task.time}: ${e.message}")
                        }
                    }
                } catch (e: OutOfMemoryError) {
                    log("$name: не хватило памяти")
                }
            }
        }
        workers.forEach { it.join() }
        return PreloadResult(done.get(), failed.get())
    }
}
