package io.github.dumahuch.pogodaapp.weather

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Погода в данный момент (модель Open-Meteo, шаг 15 минут).
 * [cloudCover] закрытая облаками часть неба в процентах; пусто у сохранённого прогноза версий до 0.6.4.
 */
data class CurrentWeather(
    val time: Instant,
    val temperature: Double,
    val feelsLike: Double,
    val condition: Condition,
    val isDay: Boolean,
    val cloudCover: Int? = null,
    /** Код погоды «сейчас» это морось (в [condition] она остаётся дождём): на главной подпись «Морось», значок прежний. */
    val drizzle: Boolean = false,
)

/**
 * Один час ленты. Температура и вид погоды относятся к началу часа,
 * осадки (мм) к часу, который начинается в это время. [cloudCover] облачность в процентах (пусто, если модель её не дала).
 * [precipitationProbability] вероятность осадков за этот час в процентах (пусто у прогноза, сохранённого до 0.8.70).
 * [drizzle] код погоды часа это морось (51–57): в [condition] она дождь, а осадков у неё часто десятые доли миллиметра.
 * [snowfallCm] выпавший за час снег в сантиметрах (0 без снега и у прогноза, сохранённого до 0.8.159); [precipitationMm]
 * при этом общий и включает воду снега ([HourSnow]). [snowDepthM] снежный покров на начало часа в метрах, пусто, если модель
 * его не дала.
 */
data class HourPoint(
    val time: Instant,
    val temperature: Double,
    val condition: Condition,
    val isDay: Boolean,
    val precipitationMm: Double,
    val cloudCover: Int? = null,
    val precipitationProbability: Int? = null,
    val drizzle: Boolean = false,
    val snowfallCm: Double = 0.0,
    val snowDepthM: Double? = null,
)

/** Наибольшая и наименьшая температура сегодняшних суток по местному времени. */
data class DayRange(val max: Double, val min: Double)

/**
 * Прогноз на одни сутки по местному времени (вкладка «Прогноз» и подробности дня).
 * [precipitationProbability] в процентах, пусто, если модель на этот день вероятность не даёт.
 * Ветер в км/ч, УФ-индекс безразмерный. Время восхода и заката пусто в полярный день и полярную ночь.
 */
data class DayForecast(
    val date: LocalDate,
    val condition: Condition,
    val max: Double,
    val min: Double,
    val precipitationMm: Double,
    val precipitationProbability: Int?,
    val windMaxKmh: Double,
    val gustMaxKmh: Double,
    val uvMax: Double,
    val sunrise: Instant?,
    val sunset: Instant?,
    /** Код дня (самая сильная погода суток) это морось, WMO 51–57: значок с точками (0.8.153). */
    val drizzle: Boolean = false,
) {
    /** Значок дня с точками мороси: морось и вид дня «дождь» (при грозе или снеге значок их). */
    val isDrizzle: Boolean get() = drizzle && condition == Condition.Rain
}

/**
 * Значения часа для вкладки «Подробно» (мгновенные, на начало часа). Любое поле пусто, если модель его не дала.
 * Ветер в км/ч, давление приведено к уровню моря (гПа), видимость в метрах.
 */
data class HourDetails(
    val time: Instant,
    val humidity: Int?,
    val pressureHpa: Double?,
    val visibilityM: Double?,
    val windKmh: Double?,
    val windDirection: Int?,
    val gustKmh: Double?,
    val uvIndex: Double?,
    /** Температура «ощущается как» и точка росы, °C. У прогноза в сохранённом старом формате (до 0.8.43) пусты. */
    val feelsLikeC: Double? = null,
    val dewPointC: Double? = null,
    /**
     * Облачность по слоям в процентах (Open-Meteo: низкие облака и туман до 3 км, средние 3–8 км, высокие выше 8 км);
     * нужна странице «Солнце и Луна» для золотого и синего часа. У прогноза, сохранённого до 0.8.77, пусто.
     */
    val cloudLowPercent: Int? = null,
    val cloudMidPercent: Int? = null,
    val cloudHighPercent: Int? = null,
)

data class Forecast(
    /** Часовой пояс места: по нему считаются подписи часов и смена суток. */
    val zone: ZoneId,
    val current: CurrentWeather,
    val today: DayRange,
    val hours: List<HourPoint>,
    /**
     * Сутки по порядку, первые сегодняшние. Пусто у прогноза в старом формате (сохранённого версией до 0.3.0),
     * пока он не обновится.
     */
    val days: List<DayForecast> = emptyList(),
    /** Часовые значения для «Подробно». Пусто у прогноза в старом формате (до 0.4.0), пока он не обновится. */
    val hourDetails: List<HourDetails> = emptyList(),
) {
    /** Значения часа, в который попадает [now]; если [now] раньше всех данных, первого часа. */
    fun detailsAt(now: Instant): HourDetails? {
        val index = hourDetails.indexOfLast { !it.time.isAfter(now) }
        return hourDetails.getOrNull(index.coerceAtLeast(0))
    }

    /**
     * Лента «По часам»: до [count] часов, первый из них «сейчас».
     * Если данные свежие (час первой точки совпадает с часом «сейчас» из блока current),
     * первая точка берёт температуру и вид погоды оттуда же, откуда и число на экране,
     * чтобы они не расходились. У устаревших данных (из памяти) лента начинается
     * с часа, в который попадает [now], и показывает прогноз на этот час.
     */
    fun strip(now: Instant, count: Int = STRIP_HOURS): List<HourPoint> {
        val start = hours.indexOfLast { !it.time.isAfter(now) }.coerceAtLeast(0)
        val slice = hours.drop(start).take(count)
        val first = slice.firstOrNull() ?: return slice
        val currentHour = current.time.atZone(zone).truncatedTo(ChronoUnit.HOURS).toInstant()
        if (first.time != currentHour) return slice
        val head = first.copy(
            temperature = current.temperature,
            condition = current.condition,
            isDay = current.isDay,
            cloudCover = current.cloudCover ?: first.cloudCover,
        )
        return listOf(head) + slice.drop(1)
    }

    /** Часы указанных суток по местному времени (в день перехода на зимнее или летнее время их 25 или 23). */
    fun hoursOf(date: LocalDate): List<HourPoint> = hours.filter { it.time.atZone(zone).toLocalDate() == date }

    companion object {
        const val STRIP_HOURS = 48

        /** Сколько суток показывает вкладка «Прогноз» (переключатель «7 дней» и «14 дней»). */
        const val DAYS_SHOWN = 14
    }
}

/** Место, для которого получен прогноз. [name] пуст, пока название не определилось. */
data class Place(val latitude: Double, val longitude: Double, val name: String?)

/** Ошибка получения или разбора прогноза; текст для журнала, пользователю не показывается. */
class ForecastException(message: String, cause: Throwable? = null) : Exception(message, cause)
