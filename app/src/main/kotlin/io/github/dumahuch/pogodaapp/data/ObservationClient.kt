package io.github.dumahuch.pogodaapp.data

import android.util.Log
import io.github.dumahuch.pogodaapp.location.PollenRegionLocator
import io.github.dumahuch.pogodaapp.weather.ForecastException
import io.github.dumahuch.pogodaapp.weather.Observation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.io.IOException
import java.time.Instant

/** Что сейчас над местом: источник один на приложение, виджет и уведомления; в тестах подменяется. */
interface ObservationSource {
    suspend fun observe(latitude: Double, longitude: Double, now: Instant): Observation
}

/**
 * В Германии станция DWD и радар (с прогнозом на два часа) одним заходом, в других странах ближайший аэропорт. Наблюдение не
 * обязательно: что не ответило, остаётся пустым, и погода тогда показывается по прогнозу.
 */
class ObservationClient(
    userAgent: String,
    private val germany: PollenRegionLocator,
    private val stations: BrightSkyStationClient = BrightSkyStationClient(userAgent = userAgent),
    private val airports: AirportClient = AirportClient(userAgent = userAgent),
    private val radar: RadarSource = BrightSkyRadarClient(userAgent = userAgent),
) : ObservationSource {

    override suspend fun observe(latitude: Double, longitude: Double, now: Instant): Observation = coroutineScope {
        if (quietly { germany.keyOf(latitude, longitude) } == null) {
            val airport = quietly { AirportParser.parse(airports.fetchRaw(latitude, longitude), latitude, longitude) }
            return@coroutineScope Observation(latitude, longitude, now, airport, null)
        }
        val station = async { quietly { StationParser.parse(stations.fetchRaw(latitude, longitude)) } }
        val frames = async { quietly { RadarParser.parse(radar.fetchRaw(latitude, longitude, now)) } }
        Observation(latitude, longitude, now, station.await(), frames.await())
    }

    private suspend fun <T> quietly(block: suspend () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: ForecastException) {
        Log.w(TAG, "Наблюдение недоступно: ${e.message}")
        null
    } catch (e: IOException) {
        Log.w(TAG, "Наблюдение недоступно", e)
        null
    }

    private companion object {
        const val TAG = "PogodaNow"
    }
}
