package io.github.dumahuch.pogodaapp.widget

import io.github.dumahuch.pogodaapp.data.StationNow
import io.github.dumahuch.pogodaapp.sky.SkyNow
import java.time.Instant
import kotlin.math.abs

/**
 * Слово, значок и небо виджета по наблюдению ближайшей станции DWD, по тем же правилам, что у «Главной» ([SkyNow.resolve];
 * Дима 23.12.2026). Радар виджет не спрашивает. Виджет перерисовывается и без сети, поэтому наблюдение лежит в памяти короткой
 * записью: место, время, расстояние до станции, облачность и осадкомер. Чистая логика: [WidgetObservationTest].
 */
internal object WidgetObservation {
    /** Дальше этого от места виджета (по широте или долготе, около 1 км) запись считается записью о другом месте. */
    private const val SAME_PLACE_DEGREES = 0.01

    private const val PARTS = 7

    fun samePlace(latitude: Double, longitude: Double, otherLatitude: Double, otherLongitude: Double): Boolean =
        abs(latitude - otherLatitude) <= SAME_PLACE_DEGREES && abs(longitude - otherLongitude) <= SAME_PLACE_DEGREES

    /** «широта|долгота|время в секундах|облачность|расстояние|за 10 минут|за час»; неизвестное пусто. */
    fun encode(station: StationNow, latitude: Double, longitude: Double): String = listOf(
        latitude, longitude, station.at.epochSecond, station.coverPercent, station.distanceM, station.rain10Mm, station.rain60Mm,
    ).joinToString("|") { it?.toString().orEmpty() }

    /** [model] с поправкой по записи [text]; нет записи, она испорчена, о другом месте или устарела: модель как есть. */
    fun apply(model: WidgetModel, text: String?): WidgetModel {
        val parts = text?.split('|') ?: return model
        if (parts.size != PARTS) return model
        val latitude = parts[0].toDoubleOrNull() ?: return model
        val longitude = parts[1].toDoubleOrNull() ?: return model
        val at = parts[2].toLongOrNull()?.let(Instant::ofEpochSecond) ?: return model
        if (!samePlace(latitude, longitude, model.latitude, model.longitude)) return model
        if (!SkyNow.fresh(at, parts[4].toDoubleOrNull(), model.now)) return model
        val rain60 = parts[6].toDoubleOrNull()
        val live = SkyNow.resolve(
            condition = model.condition,
            precipitationMm = model.hourPrecipitationMm,
            forecastCoverPercent = model.cloudCoverPercent,
            layers = null,
            windKmh = model.windKmh,
            temperatureC = model.temperature,
            stationCoverPercent = parts[3].toDoubleOrNull(),
            drizzle = model.drizzle,
            gauge = SkyNow.gaugeNow(parts[5].toDoubleOrNull(), rain60),
            gaugeMmPerHour = rain60,
        )
        return model.copy(
            condition = live.condition,
            drizzle = live.drizzle,
            hourPrecipitationMm = live.precipitationMm,
            cloudCoverPercent = live.coverPercent,
        )
    }
}
