package io.github.dumahuch.pogodaapp.sky

import io.github.dumahuch.pogodaapp.data.StationNow
import io.github.dumahuch.pogodaapp.weather.Forecast
import io.github.dumahuch.pogodaapp.weather.RadarFrame
import java.time.Instant
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Последнее, что видели станция и радар DWD над местом «там, где вы», для виджета и уведомления о погоде (Дима 23.12.2026):
 * слово «сейчас» у них по тем же правилам, что у «Главной» ([SkyNow.resolve]). Они показываются и без сети, поэтому наблюдение
 * лежит в памяти короткой записью. Устаревает оно так же, как на «Главной»: станция через [SkyNow.MAX_AGE], кадры радара за
 * минуты. Чистая логика: [NowObservationTest].
 */
internal data class NowObservation(
    val latitude: Double,
    val longitude: Double,
    val station: StationNow?,
    val radar: List<RadarFrame>,
) {
    fun isAbout(otherLatitude: Double, otherLongitude: Double): Boolean =
        abs(latitude - otherLatitude) <= SAME_PLACE_DEGREES && abs(longitude - otherLongitude) <= SAME_PLACE_DEGREES

    /** «Сейчас» прогноза [forecast] для места, поправленное наблюдением на момент [now]; null, если запись о другом месте. */
    fun live(forecast: Forecast, placeLatitude: Double, placeLongitude: Double, now: Instant): LiveSky? {
        if (!isAbout(placeLatitude, placeLongitude)) return null
        val current = forecast.current
        val hour = forecast.strip(now, 1).firstOrNull()
        val seen = station?.takeIf { SkyNow.fresh(it.at, it.distanceM, now) }
        return SkyNow.resolve(
            condition = current.condition,
            precipitationMm = hour?.precipitationMm,
            forecastCoverPercent = (current.cloudCover ?: hour?.cloudCover)?.toDouble(),
            layers = null,
            windKmh = null,
            temperatureC = current.temperature,
            stationCoverPercent = seen?.coverPercent,
            radar = SkyNow.radarNow(radar, now),
            radarMmPerHour = SkyNow.radarLatest(radar, now),
            drizzle = current.drizzle,
            gauge = SkyNow.gaugeNow(seen?.rain10Mm, seen?.rain60Mm),
            gaugeMmPerHour = seen?.rain60Mm,
        )
    }

    /** «широта|долгота|время станции|облачность|расстояние|за 10 минут|за час|кадры радара»; неизвестное пусто. */
    fun encode(): String = listOf(
        latitude, longitude, station?.at?.epochSecond, station?.coverPercent, station?.distanceM, station?.rain10Mm, station?.rain60Mm,
        radar.joinToString(";") { "${it.time.epochSecond},${it.mmPerHour}" },
    ).joinToString("|") { it?.toString().orEmpty() }

    companion object {
        /** Дальше этого (по широте или долготе, около 1 км) это уже другое место. */
        private const val SAME_PLACE_DEGREES = 0.01

        private const val PARTS = 8

        /** Запись [encode]; null, если её нет или она испорчена. */
        fun decode(text: String?): NowObservation? {
            val parts = text?.split('|') ?: return null
            if (parts.size != PARTS) return null
            val latitude = parts[0].toDoubleOrNull() ?: return null
            val longitude = parts[1].toDoubleOrNull() ?: return null
            val station = parts[2].toLongOrNull()?.let {
                StationNow(
                    coverPercent = parts[3].toDoubleOrNull(),
                    windKmh = null,
                    at = Instant.ofEpochSecond(it),
                    distanceM = parts[4].toDoubleOrNull(),
                    rain10Mm = parts[5].toDoubleOrNull(),
                    rain60Mm = parts[6].toDoubleOrNull(),
                )
            }
            val radar = parts[7].split(';').mapNotNull { frame ->
                val time = frame.substringBefore(',').toLongOrNull() ?: return@mapNotNull null
                val mm = frame.substringAfter(',', "").toDoubleOrNull() ?: return@mapNotNull null
                RadarFrame(Instant.ofEpochSecond(time), mm)
            }
            return NowObservation(latitude, longitude, station, radar)
        }
    }
}

/** Прогноз с «сейчас» по наблюдению [live]: от него слово, значок и строка осадков (рядом с «Дождь» нет «Без осадков»). */
internal fun Forecast.seenAs(live: LiveSky): Forecast = copy(
    current = current.copy(
        condition = live.condition,
        drizzle = live.drizzle,
        cloudCover = live.coverPercent?.roundToInt() ?: current.cloudCover,
    ),
)
