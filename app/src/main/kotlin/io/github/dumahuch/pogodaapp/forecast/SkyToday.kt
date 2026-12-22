package io.github.dumahuch.pogodaapp.forecast

import io.github.dumahuch.pogodaapp.home.isStormWet
import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.Forecast
import io.github.dumahuch.pogodaapp.weather.HourPoint
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Значок и подпись под температурой на «Главной»: самое важное из того, что ещё впереди сегодня (Дима 22.12.2026: «чем
 * лучше погода, тем ниже у неё приоритет»). Порядок перечисления и есть приоритет. Туман добавил Claude, переменная
 * облачность считается за облачность. Уведомление и виджет по-прежнему говорят только про осадки ([precipitationCaption]).
 */
enum class SkyKind { Storm, Snow, Rain, Fog, Cloudy, Clear }

/** Когда это ожидается. */
sealed interface SkyTime {
    data object AllDay : SkyTime
    data object AllNight : SkyTime

    /** Идёт прямо сейчас, а дальше по часам такого нет. */
    data object Now : SkyTime

    /** Начнётся после полуночи в [hour] часов. */
    data class From(val hour: Int) : SkyTime

    /** Части суток, те же слова, что у осадков. */
    data class Parts(val labels: List<DayPartLabel>) : SkyTime
}

/**
 * [isDay], [drizzle], [stormWet] и [partly] выбирают вид значка: солнце или луна, морось, гроза с дождём, облако с
 * просветом (большая часть облачных часов это переменная облачность).
 */
data class SkyToday(
    val kind: SkyKind,
    val time: SkyTime,
    val isDay: Boolean,
    val drizzle: Boolean = false,
    val stormWet: Boolean = false,
    val partly: Boolean = false,
)

/** С этого часа «сегодня» продолжается до утра: ночной дождь иначе не виден до полуночи (Дима 22.12.2026). */
private const val EVENING_FROM = 18

/** С этого часа вечер с ночью называются одним «всю ночь». */
private const val LATE_FROM = 22

/** «Всю ночь»: начинается с полуночи и держится не меньше стольких из шести часов. */
private const val WHOLE_NIGHT_HOURS = 4

/** Туман заметен, когда держится столько часов части суток (или все оставшиеся). */
private const val FOG_HOURS = 2

/**
 * Что ожидается от часа «сейчас» (он входит целиком) до конца суток, а с 18:00 до 6 утра. [nowCondition] погода прямо
 * сейчас с поправкой радара: она не может пропасть из подписи, иначе под заголовком «Переменная облачность» стояло бы
 * «С 02:00» (стенд 22.12.2026). Нет часов впереди: null.
 */
fun skyToday(forecast: Forecast, now: Instant, nowCondition: Condition, nowDrizzle: Boolean): SkyToday? {
    val local = now.atZone(forecast.zone)
    val evening = local.hour >= EVENING_FROM
    val today = local.toLocalDate()
    fun hourOf(point: HourPoint) = point.time.atZone(forecast.zone).hour
    var hours = forecast.hoursOf(today).filter { it.time.plus(Duration.ofHours(1)).isAfter(now) }
    if (evening) hours = hours + forecast.hoursOf(today.plusDays(1)).filter { hourOf(it) < DayPart.Night.until }
    if (hours.isEmpty()) return null
    fun matched(kind: SkyKind) = hours.partsWith(kind, forecast.zone)

    var kind = SkyKind.entries.first { matched(it).isNotEmpty() }
    var found = matched(kind)
    val current = when (nowCondition) {
        Condition.Storm -> SkyKind.Storm
        Condition.Snow -> SkyKind.Snow
        Condition.Rain -> SkyKind.Rain
        Condition.Fog -> SkyKind.Fog
        Condition.Partly, Condition.Cloudy -> SkyKind.Cloudy
        Condition.Clear -> null
    }
    if (current != null && current <= kind) {
        val ahead = matched(current)
        if (ahead.isEmpty()) {
            return SkyToday(
                current,
                SkyTime.Now,
                forecast.current.isDay,
                nowDrizzle,
                stormWet = isStormWet(hours.first().precipitationMm),
                partly = nowCondition == Condition.Partly,
            )
        }
        // Идущее сейчас входит в текущую часть суток, даже если по часам там мало.
        val part = DayPart.of(hourOf(hours.first()))
        kind = current
        found = ahead + (part to (listOf(hours.first()) + ahead[part].orEmpty()).distinct())
    }

    val time = if (evening) {
        val night = found[DayPart.Night].orEmpty()
        eveningTime(found.containsKey(DayPart.Evening), night.map(::hourOf), local.hour)
    } else {
        dayTime(kind, found.keys)
    }
    return summary(kind, time, found.values.flatten())
}

/**
 * То же для суток [date], только часы с местным временем начала из [span] (по умолчанию все): страница «Завтра» и
 * сравнение с сегодня. Нет часов: null.
 */
fun skyOfDay(forecast: Forecast, date: LocalDate, span: IntRange = 0..23): SkyToday? {
    val hours = forecast.hoursOf(date).filter { it.time.atZone(forecast.zone).hour in span }
    if (hours.isEmpty()) return null
    val (kind, found) = SkyKind.entries.firstNotNullOf { candidate ->
        hours.partsWith(candidate, forecast.zone).takeIf { it.isNotEmpty() }?.let { candidate to it }
    }
    return summary(kind, dayTime(kind, found.keys), found.values.flatten())
}

/** Часы с [kind] по частям суток; частей, где его нет, в ответе нет. */
private fun List<HourPoint>.partsWith(kind: SkyKind, zone: ZoneId): Map<DayPart, List<HourPoint>> =
    groupBy { DayPart.of(it.time.atZone(zone).hour) }.mapValues { (_, points) -> points.of(kind) }.filterValues { it.isNotEmpty() }

private fun dayTime(kind: SkyKind, found: Set<DayPart>): SkyTime {
    val parts = DayPart.entries.filter(found::contains)
    return if (kind == SkyKind.Clear || parts.size >= ALL_DAY_PARTS) {
        SkyTime.AllDay
    } else {
        SkyTime.Parts(PrecipitationCaption.Today(parts).labels)
    }
}

private fun summary(kind: SkyKind, time: SkyTime, hours: List<HourPoint>) = SkyToday(
    kind,
    time,
    isDay = hours.any { it.isDay },
    drizzle = kind == SkyKind.Rain && hours.all { it.drizzle },
    stormWet = kind == SkyKind.Storm && hours.any { isStormWet(it.precipitationMm) },
    partly = kind == SkyKind.Cloudy && hours.count { it.condition == Condition.Partly } * 2 > hours.size,
)

/** Подпись с 18:00: вечер сегодня и ночь после полуночи ([night] часы ночи, где это есть). */
private fun eveningTime(evening: Boolean, night: List<Int>, nowHour: Int): SkyTime {
    val first = night.minOrNull()
    val whole = first == 0 && night.size >= WHOLE_NIGHT_HOURS
    return when {
        evening && first != null ->
            if (whole && nowHour >= LATE_FROM) SkyTime.AllNight else SkyTime.Parts(listOf(DayPartLabel.Evening, DayPartLabel.Night))
        evening -> SkyTime.Parts(listOf(DayPartLabel.Evening))
        whole -> SkyTime.AllNight
        first != null && first > 0 -> SkyTime.From(first)
        else -> SkyTime.Parts(listOf(DayPartLabel.Night))
    }
}

/** Часы части суток, где есть [kind]. Дождь считается по порогу части суток, как у осадков. */
private fun List<HourPoint>.of(kind: SkyKind): List<HourPoint> = when (kind) {
    SkyKind.Storm -> filter { it.condition == Condition.Storm }
    SkyKind.Snow -> filter { it.condition == Condition.Snow }
    SkyKind.Rain -> if (any { it.drizzle } || sumOf { it.precipitationMm } >= DAY_PART_MIN_MM - 1e-9) {
        filter { it.drizzle || it.precipitationMm > 0.0 }
    } else {
        emptyList()
    }
    SkyKind.Fog -> filter { it.condition == Condition.Fog }.takeIf { it.size >= minOf(FOG_HOURS, size) }.orEmpty()
    SkyKind.Cloudy -> filter { it.condition != Condition.Clear }.takeIf { it.size * 2 >= size }.orEmpty()
    SkyKind.Clear -> this
}
