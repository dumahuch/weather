package io.github.dumahuch.pogodaapp.map

import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Деление шкалы: большое (час, с подписью) или малое (15 минут). */
data class RulerTick(val time: Instant, val major: Boolean)

/**
 * Время на карте. С 0.8.151 шкала короткая и одна: от [Back] назад до «сейчас» и дальше на [Ahead] вперёд, всего около
 * четырёх с половиной часов (решение Димы 05.12.2026: на дни вперёд карту никто не смотрит, завтрашний день есть на
 * вкладке «По часам»). Суток, кнопок «Завтра» и «Послезавтра» больше нет.
 *
 * Шаг выбора: пока есть радар (до [RadarAhead] вперёд) 5 минут, дальше 15 минут, как дождь ICON-D2 ([ModelStep]).
 * Температура, ветер и облака у ICON-D2 по часам: для них берётся ближайший час ([cloudHour]). Малые деления через
 * 15 минут по всей шкале.
 */
object MapTimeline {
    val RadarStep: Duration = Duration.ofMinutes(5)

    /** Насколько вперёд радар DWD даёт прогноз. */
    val RadarAhead: Duration = Duration.ofHours(2)

    /** Сколько назад от «сейчас» идёт шкала (радар хранит в сети больше, но смотрят последние полтора часа). */
    val Back: Duration = Duration.ofMinutes(90)

    /** Сколько вперёд от «сейчас» идёт шкала: столько часов ICON-D2 всегда успевает за один прогон. */
    val Ahead: Duration = Duration.ofHours(3)

    val MinorTick: Duration = Duration.ofMinutes(15)

    /** Шаг шкалы на прогнозе после радара: так часто ICON-D2 выкладывает осадки ([IconD2Rain.Step]). */
    val ModelStep: Duration = IconD2Rain.Step

    /** Кадры в этих пределах от выбранного времени подгружаются раньше всех остальных. */
    val FingerZone: Duration = Duration.ofMinutes(90)

    private val Hour: Duration = Duration.ofHours(1)

    fun floorTo(time: Instant, step: Duration): Instant {
        val seconds = step.seconds
        return Instant.ofEpochSecond(Math.floorDiv(time.epochSecond, seconds) * seconds)
    }

    fun roundTo(time: Instant, step: Duration): Instant = floorTo(time.plus(step.dividedBy(2)), step)

    /** «Сейчас» на шкале: последний кадр радара, не позже настоящего времени. */
    fun anchor(now: Instant): Instant = floorTo(now, RadarStep)

    /** Начало и конец шкалы; конец кратен [ModelStep], чтобы последний кадр дождя модели лежал на своей четверти часа. */
    fun range(now: Instant): Pair<Instant, Instant> =
        anchor(now).minus(Back) to floorTo(anchor(now).plus(Ahead), ModelStep)

    /** Последний момент, на который радар даёт прогноз. */
    fun radarEnd(now: Instant): Instant = anchor(now).plus(RadarAhead)

    /** Ближайшее допустимое время к [time] на шкале. */
    fun snap(time: Instant, now: Instant): Instant {
        val (start, end) = range(now)
        val clamped = time.coerceIn(start, end)
        val radarEnd = radarEnd(now)
        if (!clamped.isAfter(radarEnd)) return roundTo(clamped, RadarStep)
        // После радара шаг 15 минут; ближайшая к пальцу четверть часа может оказаться ещё на радаре.
        val quarter = roundTo(clamped, ModelStep)
        return (if (quarter.isAfter(radarEnd)) quarter else radarEnd).coerceIn(start, end)
    }

    /** Все времена от [from] до [to], на которые шкала может остановиться (см. [snap]). */
    fun frames(from: Instant, to: Instant, now: Instant): List<Instant> {
        val frames = sortedSetOf<Instant>()
        var time = floorTo(from, RadarStep)
        while (!time.isAfter(to)) {
            snap(time, now).let { if (!it.isBefore(from) && !it.isAfter(to)) frames += it }
            time = time.plus(RadarStep)
        }
        return frames.toList()
    }

    /**
     * Что нужно загрузить, чтобы слой с данными видов [kinds] показал любое время шкалы: кадры радара (шаг 5 минут) и
     * дождя модели (шаг 15 минут) для [PreloadKind.Rain], целые часы для остальных видов. Каждый кадр один раз.
     */
    fun pieces(kinds: Set<PreloadKind>, now: Instant): Set<PreloadTask> {
        val result = LinkedHashSet<PreloadTask>()
        val (start, end) = range(now)
        for (time in frames(start, end, now)) result += piecesAt(kinds, time, now)
        return result
    }

    /** Кадры видов [kinds], из которых слой собирает время [time] шкалы (см. [pieces]). */
    fun piecesAt(kinds: Set<PreloadKind>, time: Instant, now: Instant): List<PreloadTask> {
        val result = ArrayList<PreloadTask>(3)
        if (PreloadKind.Rain in kinds) result += PreloadTask(PreloadKind.Rain, if (fromRadar(time, now)) radarFrame(time) else time)
        val hour = cloudHour(time)
        for (kind in HourlyKinds) if (kind in kinds) result += PreloadTask(kind, hour)
        return result
    }

    private val HourlyKinds = listOf(PreloadKind.Clouds, PreloadKind.Temperature, PreloadKind.Wind)

    /**
     * Какой кадр из [pending] подгружать следующим. Сначала по [rank] вида (у выбранного слоя меньше, он идёт раньше
     * остальных слоёв), внутри него кадры рядом со шкалой (в пределах [FingerZone] от [focus]: их человек увидит
     * первыми), потом будущее (от «сейчас» вперёд), потом прошлое; дальше ближайший к [focus] первым. Очередь
     * пересчитывается при каждом выборе, поэтому она идёт за шкалой.
     */
    fun nextToWarm(pending: Collection<PreloadTask>, rank: (PreloadKind) -> Int, focus: Instant, now: Instant): PreloadTask? {
        val anchor = anchor(now)
        fun group(time: Instant): Int = when {
            Duration.between(time, focus).abs() <= FingerZone -> 0
            !time.isBefore(anchor) -> 1
            else -> 2
        }
        return pending.minWithOrNull(
            compareBy<PreloadTask> { rank(it.kind) }
                .thenBy { group(it.time) }
                .thenBy { Duration.between(it.time, focus).abs() }
                .thenBy { it.time }
                .thenBy { it.kind },
        )
    }

    /** Деления шкалы: каждый час большое (с подписью), малые через 15 минут. */
    fun ticks(now: Instant, zone: ZoneId): List<RulerTick> {
        val (start, end) = range(now)
        val result = mutableListOf<RulerTick>()
        var time = floorTo(start, MinorTick).let { if (it.isBefore(start)) it.plus(MinorTick) else it }
        while (!time.isAfter(end)) {
            result += RulerTick(time, major = time.atZone(zone).minute == 0)
            time = time.plus(MinorTick)
        }
        return result
    }

    /**
     * Кадры кнопки «играть»: вся шкала через 15 минут. С [hourly] (слои температуры и ветра: у ICON-D2 они по часам)
     * только целые часы, иначе каждый час стоял бы четыре кадра.
     */
    fun playFrames(now: Instant, hourly: Boolean = false): List<Instant> {
        val (start, end) = range(now)
        val frames = mutableListOf<Instant>()
        var time = floorTo(start, MinorTick).let { if (it.isBefore(start)) it.plus(MinorTick) else it }
        while (!time.isAfter(end)) {
            if (!hourly || time == floorTo(time, Hour)) frames += time
            time = time.plus(MinorTick)
        }
        return frames
    }

    /** Время позже «сейчас»: на шкале это прогноз (голубым и с пометкой «Прогноз»). */
    fun isForecast(time: Instant, now: Instant): Boolean = time.isAfter(anchor(now))

    /** Дождь на [time] берётся из радара (иначе из модели: ICON-D2 по 15 минут, где её нет, ICON-EU по часам). */
    fun fromRadar(time: Instant, now: Instant): Boolean = !time.isAfter(radarEnd(now))

    /** Кадр радара для [time]: шаг 5 минут. */
    fun radarFrame(time: Instant): Instant = floorTo(time, RadarStep)

    /**
     * Кадр ICON-EU для [time]: слой DWD показывает сумму за час, который кончается в своё время, поэтому
     * для 15:00 берётся кадр 16:00 (дождь с 15 до 16).
     */
    fun modelRainFrame(time: Instant): Instant = floorTo(time, Hour).plus(Hour)

    /** Час облаков для [time]: облачность модели мгновенная, берётся ближайший час. */
    fun cloudHour(time: Instant): Instant = roundTo(time, Hour)

    private fun Instant.coerceIn(start: Instant, end: Instant): Instant = when {
        isBefore(start) -> start
        isAfter(end) -> end
        else -> this
    }
}
