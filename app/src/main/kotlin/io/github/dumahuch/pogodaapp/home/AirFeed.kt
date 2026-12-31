package io.github.dumahuch.pogodaapp.home

import io.github.dumahuch.pogodaapp.data.AirQualityParser
import io.github.dumahuch.pogodaapp.data.AirQualitySource
import io.github.dumahuch.pogodaapp.location.GeoPoint
import io.github.dumahuch.pogodaapp.location.distanceKm
import io.github.dumahuch.pogodaapp.places.PlacesLogic
import io.github.dumahuch.pogodaapp.weather.AirQuality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * Качество воздуха для места на экране. Последний ответ живёт [VALID_FOR], дальше не показывается. Если ответ пришёл, а
 * индекса в нём нет совсем, для этой точки воздух не считают ([coveredFor]): плитка тогда не показывается.
 */
internal class AirFeed(
    private val source: AirQualitySource?,
    private val clock: Clock,
    private val worker: CoroutineDispatcher,
) {
    private class Entry(val point: GeoPoint, val at: Instant, val quality: AirQuality)

    private var entry: Entry? = null
    private var without: GeoPoint? = null

    fun qualityFor(point: GeoPoint): AirQuality? {
        val last = entry ?: return null
        val fresh = Duration.between(last.at, clock.instant()) < VALID_FOR
        return if (fresh && nearby(point, last.point)) last.quality else null
    }

    fun coveredFor(point: GeoPoint): Boolean = without?.let { nearby(point, it) } != true

    /** Запрашивает воздух для [point]; истина, если на экране есть что поменять. */
    suspend fun fetch(point: GeoPoint): Boolean {
        val api = source ?: return false
        return try {
            val raw = api.fetchRaw(point.latitude, point.longitude)
            val now = clock.instant()
            val (quality, empty) = withContext(worker) {
                val parsed = AirQualityParser.parse(raw, now)
                parsed to (parsed == null && AirQualityParser.notCovered(raw))
            }
            if (quality != null) entry = Entry(point, now, quality)
            if (empty) without = point else if (quality != null && !coveredFor(point)) without = null
            quality != null || empty
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    private fun nearby(a: GeoPoint, b: GeoPoint): Boolean = distanceKm(a, b) < PlacesLogic.SAME_PLACE_KM

    private companion object {
        /** Качество воздуха старше этого срока не показывается: индекс меняется по часам. */
        val VALID_FOR: Duration = Duration.ofHours(3)
    }
}
