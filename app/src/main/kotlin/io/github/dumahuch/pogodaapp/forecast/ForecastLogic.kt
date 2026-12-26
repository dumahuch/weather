package io.github.dumahuch.pogodaapp.forecast

import io.github.dumahuch.pogodaapp.home.roundTemperature
import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.DayForecast
import io.github.dumahuch.pogodaapp.weather.Forecast
import io.github.dumahuch.pogodaapp.weather.HourPoint
import io.github.dumahuch.pogodaapp.weather.RainRules
import java.time.Duration
import java.time.Instant
import java.util.Locale

/** Положение полоски температур дня внутри строки: доли ширины от 0 до 1. */
data class RangeSpan(val start: Float, val width: Float)

/**
 * Полоски температур строк «Прогноза». Шкала общая для всех показанных дней: от самого холодного утра до самого
 * тёплого дня, но не уже [MIN_SPAN] градусов (середина остаётся на месте), чтобы небольшой разброс не растягивался на
 * всю строку. Раньше шкала была не уже −2…13 °C, и зимой все полоски превращались в короткие штрихи слева (Дима
 * 26.11.2026: на 14 днях «не видно ничего»). Полоска не уже 6 % ширины, иначе день с одной и той же температурой
 * превратился бы в точку.
 */
object TemperatureRange {
    const val MIN_SPAN = 12
    private const val MIN_WIDTH = 0.06f

    fun layout(days: List<DayForecast>): List<RangeSpan> {
        if (days.isEmpty()) return emptyList()
        val lows = days.map { roundTemperature(it.min) }
        val highs = days.map { roundTemperature(it.max) }
        var low = lows.min().toFloat()
        var high = highs.max().toFloat()
        if (high - low < MIN_SPAN) {
            val middle = (low + high) / 2f
            low = middle - MIN_SPAN / 2f
            high = middle + MIN_SPAN / 2f
        }
        val span = high - low
        return days.indices.map { i ->
            val width = maxOf(MIN_WIDTH, (highs[i] - lows[i]) / span)
            val start = ((lows[i] - low) / span).coerceAtMost(1f - width)
            RangeSpan(start, width)
        }
    }
}

/**
 * Вид осадков для подписи: по виду погоды часа. «Морось» только по коду мороси ([HourPoint.drizzle], с 0.8.153; раньше
 * так назывались осадки при тумане). Ясно, облачность и туман с осадками называются просто «осадки».
 */
enum class PrecipitationKind {
    Generic, Rain, Storm, Snow, Drizzle;

    companion object {
        fun of(condition: Condition): PrecipitationKind = when (condition) {
            Condition.Rain -> Rain
            Condition.Storm -> Storm
            Condition.Snow -> Snow
            Condition.Clear, Condition.Partly, Condition.Cloudy, Condition.Fog -> Generic
        }

        fun of(hour: HourPoint): PrecipitationKind = if (hour.drizzle && hour.condition == Condition.Rain) Drizzle else of(hour.condition)
    }
}

/**
 * Мокрый ли час: заметные осадки или код мороси. Морось даёт десятые доли миллиметра и ниже любого порога по количеству,
 * но модель прямо говорит, что она идёт (решение Димы 08.12.2026: морось на улице не должна показываться как «сухо»).
 */
fun HourPoint.isWet(): Boolean = drizzle || precipitationMm >= MIN_NOTICEABLE_MM

/** Мокро ли сейчас по коду погоды на текущие 15 минут: дождь, морось, гроза или снег. */
fun Forecast.wetNow(): Boolean =
    current.drizzle || current.condition == Condition.Rain || current.condition == Condition.Storm || current.condition == Condition.Snow

/**
 * Вид осадков дня: по первому часу с заметными осадками, иначе по первому часу мороси, иначе по состоянию дня (часов для дня
 * нет). Меньше порога за сутки и ни одного часа мороси: нет осадков (null). Так число миллиметров и подпись под ним не расходятся,
 * а день слабой мороси не называется сухим.
 */
fun dayPrecipitationKind(totalMm: Double, points: List<HourPoint>, dayCondition: Condition): PrecipitationKind? {
    val drizzle = points.firstOrNull { it.drizzle }
    if (totalMm < MIN_NOTICEABLE_MM && drizzle == null) return null
    val hour = points.firstOrNull { it.precipitationMm >= MIN_NOTICEABLE_MM } ?: drizzle
    return if (hour != null) PrecipitationKind.of(hour) else PrecipitationKind.of(dayCondition)
}

/** Осадки меньше этого за остаток дня не в счёт: тот же порог, что у строки дня (ниже округляются до «0,0»). */
const val MIN_NOTICEABLE_MM = RainRules.WET_HOUR_MM

/** Часть суток для подписи осадков: границы по местному времени места, час начала входит, час конца нет. */
enum class DayPart(val from: Int, val until: Int) {
    Night(0, 6), Morning(6, 12), Day(12, 18), Evening(18, 24);

    companion object {
        fun of(hour: Int): DayPart = entries.first { hour >= it.from && hour < it.until }
    }
}

/** Часть суток считается дождливой, только если осадков в ней не меньше этого (мм); меньше игнорируется. */
const val DAY_PART_MIN_MM = 0.3

/** Если дождливых частей суток столько или больше, подпись говорит «весь день», а не перечисляет их. */
const val ALL_DAY_PARTS = 3

/**
 * Слово подписи осадков. Первые четыре совпадают с [DayPart] по порядку; соседние части сливаются в одно слово
 * («в первой половине дня» вместо «ночью и утром», Дима 15.12.2026). Порядок важен: по нему берутся строки `precip_day_parts`.
 */
enum class DayPartLabel { Night, Morning, Day, Evening, FirstHalf, SecondHalf, MorningDay }

/** Что написать про осадки в уведомлении и виджете (на главном экране с 0.9.0 [skyToday]). */
sealed interface PrecipitationCaption {
    /** Осадков до конца суток нет и завтра утром тоже. */
    data object None : PrecipitationCaption

    /** Дождливые части оставшегося дня по порядку; не пусто. */
    data class Today(val parts: List<DayPart>) : PrecipitationCaption {
        val allDay: Boolean get() = parts.size >= ALL_DAY_PARTS

        /** Слова подписи по порядку: две соседние части сливаются в одно, остальные идут по одной. */
        val labels: List<DayPartLabel>
            get() = when (parts.toSet()) {
                setOf(DayPart.Night, DayPart.Morning) -> listOf(DayPartLabel.FirstHalf)
                setOf(DayPart.Day, DayPart.Evening) -> listOf(DayPartLabel.SecondHalf)
                setOf(DayPart.Morning, DayPart.Day) -> listOf(DayPartLabel.MorningDay)
                else -> parts.map { DayPartLabel.entries[it.ordinal] }
            }
    }

    /** Сегодня сухо до конца суток, но завтра утром ожидаются осадки. */
    data object TomorrowMorning : PrecipitationCaption
}

/**
 * Подпись осадков: какие части суток от часа «сейчас» до конца календарных суток места дождливы. Час «сейчас» входит
 * целиком: осадки часа лежат в записи его начала, а какая часть уже выпала, неизвестно. Часть суток дождлива, если
 * сумма осадков её оставшихся часов не меньше [DAY_PART_MIN_MM] или в ней есть час мороси. Текущая часть дождлива и тогда,
 * когда код погоды на сейчас мокрый ([wetNow]): заголовок «Морось» или «Дождь» не стоит рядом с «Без осадков».
 * Если сегодня сухо, а завтра утром (6–12) дождливо, это [PrecipitationCaption.TomorrowMorning].
 */
fun precipitationCaption(forecast: Forecast, now: Instant): PrecipitationCaption {
    val today = now.atZone(forecast.zone).toLocalDate()
    val nowPart = if (forecast.wetNow()) DayPart.of(now.atZone(forecast.zone).hour) else null
    val rainyToday = rainyParts(forecast, today, nowPart) { it.time.plus(Duration.ofHours(1)).isAfter(now) }
    if (rainyToday.isNotEmpty()) return PrecipitationCaption.Today(rainyToday)
    val tomorrow = rainyParts(forecast, today.plusDays(1), null) { true }
    return if (DayPart.Morning in tomorrow) PrecipitationCaption.TomorrowMorning else PrecipitationCaption.None
}

private fun rainyParts(forecast: Forecast, date: java.time.LocalDate, wetPart: DayPart?, counts: (HourPoint) -> Boolean): List<DayPart> {
    val sums = DoubleArray(DayPart.entries.size)
    val drizzle = BooleanArray(DayPart.entries.size)
    wetPart?.let { drizzle[it.ordinal] = true }
    for (hour in forecast.hoursOf(date)) {
        if (!counts(hour)) continue
        val part = DayPart.of(hour.time.atZone(forecast.zone).hour).ordinal
        sums[part] += hour.precipitationMm
        if (hour.drizzle) drizzle[part] = true
    }
    return DayPart.entries.filter { drizzle[it.ordinal] || sums[it.ordinal] >= DAY_PART_MIN_MM - 1e-9 }
}

/** Сколько миллиметров показывать в строке дня: пусто при нуле и при значениях, которые округлятся до «0,0». */
fun dayPrecipitationText(mm: Double, locale: Locale): String =
    if (mm < MIN_NOTICEABLE_MM) "" else String.format(locale, "%.1f", mm)

/** Количество мороси меньше 0,05 мм (меньше, чем округляется до «0,1»): «<0,1», а не ноль рядом со словом «Морось». */
fun traceText(locale: Locale): String = "<" + String.format(locale, "%.1f", 0.1)

/** Сумма суток в строке дня: пусто при сухом дне; день только с моросью без заметных миллиметров даёт «<0,1», а не прочерк. */
fun dayAmountText(mm: Double, drizzle: Boolean, locale: Locale): String =
    dayPrecipitationText(mm, locale).ifEmpty { if (drizzle) traceText(locale) else "" }

/** Ступени УФ-индекса по шкале ВОЗ: 0–2, 3–5, 6–7, 8–10, 11 и выше. */
enum class UvLevel {
    Low, Moderate, High, VeryHigh, Extreme;

    companion object {
        /** Индекс показывается целым числом, ступень берётся от него, чтобы цифра и подпись не расходились. */
        fun of(roundedIndex: Int): UvLevel = when {
            roundedIndex < 3 -> Low
            roundedIndex < 6 -> Moderate
            roundedIndex < 8 -> High
            roundedIndex < 11 -> VeryHigh
            else -> Extreme
        }
    }
}

/** Длина светового дня по восходу и закату; пусто, если одного из них нет (полярный день или ночь) или закат раньше восхода. */
fun daylight(day: DayForecast): Duration? {
    val rise = day.sunrise ?: return null
    val set = day.sunset ?: return null
    return if (set.isAfter(rise)) Duration.between(rise, set) else null
}
