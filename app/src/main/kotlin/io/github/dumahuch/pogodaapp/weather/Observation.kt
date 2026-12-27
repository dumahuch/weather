package io.github.dumahuch.pogodaapp.weather

import java.time.Duration
import java.time.Instant
import kotlin.math.abs

/** Что видит датчик погоды станции. Морось отдельно называют только аэропорты: у станций DWD она приходит как [Rain]. */
enum class StationWeather { Dry, Fog, Drizzle, Rain, Sleet, Snow, Hail, Storm }

/** Одно показание и как далеко его станция: у ответа о погоде сейчас разные поля приходят от разных станций. */
data class Reading<out T>(val value: T, val distanceM: Double?)

/** Ближайшие станции прямо сейчас: DWD в Германии, [airport] аэропорт за её пределами. Любого показания может не быть. */
data class StationNow(
    val at: Instant,
    val name: String? = null,
    val airport: Boolean = false,
    val weather: Reading<StationWeather>? = null,
    /** Только для сравнения с прогнозом на экране проверки ([NowForecast]: почему не для показа). */
    val temperatureC: Reading<Double>? = null,
    val coverPercent: Reading<Double>? = null,
    val visibilityM: Reading<Double>? = null,
    val rain10Mm: Reading<Double>? = null,
    val rain60Mm: Reading<Double>? = null,
) {
    /**
     * Станция «прямо сейчас»: не старше [MAX_AGE] (аэропорты вне Германии пишут раз в полчаса или час, им [AIRPORT_MAX_AGE])
     * и не из будущего.
     */
    fun isRecent(now: Instant): Boolean {
        val age = Duration.between(at, now)
        return age <= (if (airport) AIRPORT_MAX_AGE else MAX_AGE) && age >= AHEAD.negated()
    }

    private companion object {
        val MAX_AGE: Duration = Duration.ofMinutes(45)
        val AIRPORT_MAX_AGE: Duration = Duration.ofMinutes(70)

        /** Часы телефона могут отставать. */
        val AHEAD: Duration = Duration.ofMinutes(15)
    }
}

/** Один кадр радара над местом: [time] это конец пятиминутки, [mmPerHour] средняя интенсивность в пересчёте на час. */
data class RadarFrame(val time: Instant, val mmPerHour: Double)

/**
 * Что видно над местом прямо сейчас: станция и кадры радара (прошлые и на два часа вперёд; [radar] пусто вне Германии и если
 * не ответил), [at] когда пришёл радар. Одна запись на всех: «Главная», страницы, небо, виджет и уведомления ([NowForecast]).
 */
data class Observation(
    val latitude: Double,
    val longitude: Double,
    val at: Instant,
    val station: StationNow?,
    val radar: List<RadarFrame>?,
) {
    fun isAbout(otherLatitude: Double, otherLongitude: Double): Boolean =
        abs(latitude - otherLatitude) <= SAME_PLACE_DEGREES && abs(longitude - otherLongitude) <= SAME_PLACE_DEGREES

    val isEmpty: Boolean get() = station == null && radar == null

    /** Чего в новой записи нет (сеть), берётся из [before] о том же месте: старое само устареет по своему времени. */
    fun orKeep(before: Observation?): Observation =
        if (before == null || !before.isAbout(latitude, longitude)) this
        else copy(at = if (radar == null && before.radar != null) before.at else at, station = station ?: before.station, radar = radar ?: before.radar)

    private companion object {
        /** Дальше этого (по широте или долготе, около 1 км) это уже другое место. */
        const val SAME_PLACE_DEGREES = 0.01
    }
}
