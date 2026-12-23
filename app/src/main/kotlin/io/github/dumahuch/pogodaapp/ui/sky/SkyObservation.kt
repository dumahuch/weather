package io.github.dumahuch.pogodaapp.ui.sky

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.dumahuch.pogodaapp.AppVersion
import io.github.dumahuch.pogodaapp.data.BrightSkyRadarClient
import io.github.dumahuch.pogodaapp.data.BrightSkyStationClient
import io.github.dumahuch.pogodaapp.data.RadarParser
import io.github.dumahuch.pogodaapp.data.StationNow
import io.github.dumahuch.pogodaapp.data.StationParser
import io.github.dumahuch.pogodaapp.location.AssetPollenRegionLocator
import io.github.dumahuch.pogodaapp.sky.SkyNow
import io.github.dumahuch.pogodaapp.weather.ForecastException
import io.github.dumahuch.pogodaapp.weather.RadarFrame
import io.github.dumahuch.pogodaapp.widget.WidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Duration
import java.time.Instant
import kotlin.math.roundToInt

/** Что сейчас видят станция DWD и радар над местом (что-то может быть пусто), и когда спросили. */
internal class SkyObservation(val station: StationNow?, val radar: List<RadarFrame>?, val at: Instant)

/**
 * Наблюдения для неба, пока приложение на виду: станция и радар раз в [REFRESH] (после неудачи через [RETRY]); при смене места
 * (больше чем на ~1 км) старое забывается. Радар только в Германии (как у карточки радара). Ошибки сети молча дают пустое:
 * небо тогда остаётся по прогнозу.
 */
@Composable
internal fun rememberSkyObservation(latitude: Double?, longitude: Double?): State<SkyObservation?> {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state = remember { mutableStateOf<SkyObservation?>(null) }
    val place by rememberUpdatedState(if (latitude != null && longitude != null) latitude to longitude else null)
    val key = place?.let { (it.first * PLACE_GRID).roundToInt() to (it.second * PLACE_GRID).roundToInt() }
    LaunchedEffect(key, lifecycle) {
        state.value = null
        if (key == null) return@LaunchedEffect
        var next = Instant.MIN
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = Instant.now()
                if (!now.isBefore(next)) {
                    val (lat, lon) = place ?: break
                    val got = fetch(context, lat, lon, now)
                    if (got.station != null || got.radar != null) {
                        state.value = got
                        got.station?.let { station ->
                            withContext(Dispatchers.IO) { WidgetUpdater(context).keepObservation(lat, lon, station) }
                        }
                        next = now.plus(REFRESH)
                    } else {
                        next = now.plus(RETRY)
                    }
                }
                delay(Duration.between(Instant.now(), next).toMillis().coerceAtLeast(MIN_WAIT_MS))
            }
        }
    }
    return state
}

private suspend fun fetch(context: Context, latitude: Double, longitude: Double, now: Instant): SkyObservation = coroutineScope {
    val agent = "PogodaApp/${AppVersion.read(context).name}"
    val station = async {
        quietly { StationParser.parse(BrightSkyStationClient(userAgent = agent).fetchRaw(latitude, longitude)) }
    }
    val radar = async {
        quietly {
            if (AssetPollenRegionLocator(context).keyOf(latitude, longitude) == null) {
                null
            } else {
                RadarParser.parse(BrightSkyRadarClient(userAgent = agent, ahead = RADAR_AHEAD).fetchRaw(latitude, longitude, now))
            }
        }
    }
    SkyObservation(station.await(), radar.await(), now)
}

/** Наблюдение не обязательно: любая ошибка (сеть, ответ, файл районов) даёт пустое, небо остаётся по прогнозу. */
private suspend fun <T> quietly(block: suspend () -> T?): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: ForecastException) {
    Log.w(TAG, "Наблюдение для неба недоступно: ${e.message}")
    null
} catch (e: IOException) {
    Log.w(TAG, "Наблюдение для неба недоступно", e)
    null
}

/**
 * Небо по прогнозу [this], поправленное наблюдениями [observation] на момент [now] ([SkyNow.resolve]): облачность и ветер
 * станции, дождь по радару и осадкомеру станции. Без наблюдений возвращается как есть.
 */
internal fun SkyInput.live(observation: SkyObservation?, now: Instant): SkyInput {
    if (observation == null) return this
    val station = observation.station?.takeIf { SkyNow.fresh(it.at, it.distanceM, now) }
    val live = SkyNow.resolve(
        condition = condition,
        precipitationMm = precipitationMm,
        forecastCoverPercent = cloudCoverPercent,
        layers = layers,
        windKmh = windKmh,
        temperatureC = temperatureC,
        stationCoverPercent = station?.coverPercent,
        stationWindKmh = station?.windKmh,
        radar = SkyNow.radarNow(observation.radar, now),
        radarMmPerHour = SkyNow.radarLatest(observation.radar, now),
        drizzle = drizzle,
        gauge = SkyNow.gaugeNow(station?.rain10Mm, station?.rain60Mm),
        gaugeMmPerHour = station?.rain60Mm,
    )
    return copy(
        condition = live.condition,
        precipitationMm = live.precipitationMm,
        cloudCoverPercent = live.coverPercent,
        layers = live.layers,
        windKmh = live.windKmh,
        observed = live.observed,
        drizzle = live.drizzle,
        // Видимость станции точнее прогноза: от неё густота тумана на небе и на стекле.
        visibilityM = station?.visibilityM ?: visibilityM,
    )
}

private val REFRESH: Duration = Duration.ofMinutes(10)
private val RETRY: Duration = Duration.ofMinutes(2)
private val RADAR_AHEAD: Duration = Duration.ofMinutes(5)
private const val MIN_WAIT_MS = 1_000L
private const val TAG = "PogodaSky"

/** Место округляется до сотых градуса (около 1 км): дрожание GPS не перезапрашивает. */
private const val PLACE_GRID = 100.0
