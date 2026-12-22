package io.github.dumahuch.pogodaapp.forecast

import io.github.dumahuch.pogodaapp.home.isStormWet
import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.Forecast
import io.github.dumahuch.pogodaapp.weather.HourPoint
import java.time.Duration
import java.time.Instant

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

/** [isDay], [drizzle] и [stormWet] выбирают вид значка: солнце или луна, морось, гроза с дождём. */
data class SkyToday(
    val kind: SkyKind,
    val time: SkyTime,
    val isDay: Boolean,
    val drizzle: Boolean = false,
    val stormWet: Boolean = false,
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
 * сейчас с поправкой радара: идущий дождь, гроза или снег не может пропасть из подписи. Нет часов впереди: null.
 */
fun skyToday(forecast: Forecast, now: Instant, nowCondition: Condition, nowDrizzle: Boolean): SkyToday? {
    val local = now.atZone(forecast.zone)
    val evening = local.hour >= EVENING_FROM
    val today = local.toLocalDate()
    fun hourOf(point: HourPoint) = point.time.atZone(forecast.zone).hour
    var hours = forecast.hoursOf(today).filter { it.time.plus(Duration.ofHours(1)).isAfter(now) }
    if (evening) hours = hours + forecast.hoursOf(today.plusDays(1)).filter { hourOf(it) < DayPart.Night.until }
    if (hours.isEmpty()) return null
    val byPart = hours.groupBy { DayPart.of(hourOf(it)) }

    fun matched(kind: SkyKind): Map<DayPart, List<HourPoint>> =
        byPart.mapValues { (_, points) -> points.of(kind) }.filterValues { it.isNotEmpty() }

    var kind = SkyKind.entries.first { matched(it).isNotEmpty() }
    var found = matched(kind)
    val current = when (nowCondition) {
        Condition.Storm -> SkyKind.Storm
        Condition.Snow -> SkyKind.Snow
        Condition.Rain -> SkyKind.Rain
        Condition.Clear, Condition.Partly, Condition.Cloudy, Condition.Fog -> null
    }
    if (current != null && current <= kind) {
        val ahead = matched(current)
        if (ahead.isEmpty()) {
            return SkyToday(current, SkyTime.Now, forecast.current.isDay, nowDrizzle, isStormWet(hours.first().precipitationMm))
        }
        // Идущее сейчас входит в текущую часть суток, даже если по часам там мало.
        val part = DayPart.of(hourOf(hours.first()))
        kind = current
        found = ahead + (part to (listOf(hours.first()) + ahead[part].orEmpty()).distinct())
    }

    val all = found.values.flatten()
    val time = if (evening) {
        val night = found[DayPart.Night].orEmpty()
        eveningTime(found.containsKey(DayPart.Evening), night.map(::hourOf), local.hour)
    } else {
        val parts = DayPart.entries.filter(found::containsKey)
        if (kind == SkyKind.Clear || parts.size >= ALL_DAY_PARTS) {
            SkyTime.AllDay
        } else {
            SkyTime.Parts(PrecipitationCaption.Today(parts).labels)
        }
    }
    return SkyToday(
        kind,
        time,
        isDay = all.any { it.isDay },
        drizzle = kind == SkyKind.Rain && all.all { it.drizzle },
        stormWet = kind == SkyKind.Storm && all.any { isStormWet(it.precipitationMm) },
    )
}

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
