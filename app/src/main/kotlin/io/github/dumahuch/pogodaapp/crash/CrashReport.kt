package io.github.dumahuch.pogodaapp.crash

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Отчего закрылось приложение: ошибка в нашем коде, ошибка в машинном коде (видеочасть, карта) или зависание. */
enum class CrashKind(val label: String) {
    Java("crash"),
    Native("native crash"),
    Freeze("not responding"),
}

/** Одно падение: когда, какое, на виду ли было приложение (null: неизвестно), и что о нём известно (стек, место в машинном коде, главный поток). */
class Crash(val at: Instant, val kind: CrashKind, val onScreen: Boolean?, val details: String)

/** Приложение и телефон для отчёта. Ни места, ни названий городов, ни номеров телефона или аккаунта здесь нет. */
class ReportDevice(val app: String, val android: String, val phone: String, val language: String)

/**
 * Текст отчёта об ошибке: его человек может прочитать до отправки, а разработчик разобрать. Подписи английские при любом
 * языке приложения: отчёт читают разработчики.
 */
object CrashReport {
    /** Сколько знаков помещается в письмо без вложения. */
    const val MAX_CHARS = 20_000

    /** Предел на описание одного падения: у переполнения стека оно бывает в тысячи одинаковых строк. */
    private const val MAX_DETAILS = 14_000
    private const val MAX_EARLIER = 8

    private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm xxx")

    /** [crashes] от нового к старому: первое целиком, остальные одной строкой каждое. */
    fun text(device: ReportDevice, crashes: List<Crash>, zone: ZoneId): String {
        val last = crashes.first()
        val lines = mutableListOf(
            "PogodaApp ${device.app}",
            "Android ${device.android}",
            device.phone,
            device.language,
            "",
            describe(last, zone),
            "",
            scrub(last.details).take(MAX_DETAILS).ifBlank { "no details from the system" },
        )
        val earlier = crashes.drop(1).take(MAX_EARLIER)
        if (earlier.isNotEmpty()) {
            lines += ""
            lines += "Earlier:"
            earlier.forEach { lines += describe(it, zone) }
        }
        return lines.joinToString("\n").take(MAX_CHARS)
    }

    private fun describe(crash: Crash, zone: ZoneId): String =
        listOfNotNull(
            "${TIME.format(crash.at.atZone(zone))} ${crash.kind.label}",
            crash.onScreen?.let { if (it) "on screen" else "in background" },
        ).joinToString(", ")

    /**
     * Убирает то, по чему видно место человека: в сообщениях об ошибках бывает полный адрес запроса (в нём координаты).
     * От адреса остаётся имя сервера, дробные числа с тремя и более знаками заменяются решёткой, пути установки укорачиваются.
     */
    internal fun scrub(text: String): String = text
        .replace(URL) { "${it.groupValues[1]}/…" }
        .replace(PRECISE_NUMBER, "#")
        .replace(INSTALL_PATH, "…/")

    private val URL = Regex("""(https?://[^\s/?"')]+)[/?][^\s"')]*""")
    private val PRECISE_NUMBER = Regex("""(?<![\w.])-?\d{1,3}[.,]\d{3,}(?![\w.])""")
    private val INSTALL_PATH = Regex("""/data/(?:app|user|data)/\S*/""")

    /** Из снимка всех потоков при зависании нужен только главный: по нему видно, на чём приложение встало. */
    fun mainThreadOf(trace: String): String {
        val lines = trace.lines()
        val start = lines.indexOfFirst { it.startsWith("\"main\"") }
        if (start < 0) return ""
        val body = lines.drop(start + 1).takeWhile { it.isNotBlank() }
        // Строки «  | …» это счётчики планировщика, для разбора нужны только вызовы.
        return (listOf(lines[start]) + body.filterNot { it.trimStart().startsWith("|") }).joinToString("\n")
    }

    /** Падение машинного кода словами: сигнал, сообщение, поток и путь вызовов. */
    fun nativeText(crash: NativeCrash): String = buildList {
        add(crash.signal)
        if (crash.message.isNotEmpty()) add(crash.message)
        add("thread ${crash.thread}")
        crash.frames.forEachIndexed { index, frame -> add("#$index $frame") }
    }.joinToString("\n")
}
