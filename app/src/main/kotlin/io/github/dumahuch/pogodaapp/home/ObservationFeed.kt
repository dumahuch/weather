package io.github.dumahuch.pogodaapp.home

import io.github.dumahuch.pogodaapp.data.ObservationSource
import io.github.dumahuch.pogodaapp.location.GeoPoint
import io.github.dumahuch.pogodaapp.location.PollenRegionLocator
import io.github.dumahuch.pogodaapp.location.distanceKm
import io.github.dumahuch.pogodaapp.places.PlacesLogic
import io.github.dumahuch.pogodaapp.weather.Observation
import io.github.dumahuch.pogodaapp.weather.RadarFrame
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Duration
import java.time.Instant

/** Что показать на карточке радара: он ещё грузится, не ответил, место вне Германии (карточки нет) или кадры. */
sealed interface RadarView {
    data object Loading : RadarView
    data object Failed : RadarView
    data object Outside : RadarView
    data class Ready(val frames: List<RadarFrame>) : RadarView
}

/**
 * Наблюдение для места на экране: одно на «Главную», страницы, небо и карточку радара (до 0.9.3 небо и карточка спрашивали радар
 * порознь). Кадр радара выходит раз в пять минут, так же часто спрашивается и он, но только пока приложение на виду. [saved]
 * последнее наблюдение с прошлого раза, чтобы первый показ не менялся через секунду; [keep] отдаёт новое виджету.
 */
internal class ObservationFeed(
    private val source: ObservationSource?,
    private val germany: PollenRegionLocator?,
    private val clock: Clock,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
    private val saved: () -> Observation? = { null },
    private val keep: (Observation) -> Unit = {},
) {
    private var seen: Observation? = null
    private var asked: Pair<GeoPoint, Instant>? = null
    private var outside: Boolean = false

    private fun near(latitude: Double, longitude: Double, point: GeoPoint) =
        distanceKm(GeoPoint(latitude, longitude), point) < PlacesLogic.SAME_PLACE_KM

    fun seenFor(point: GeoPoint): Observation? = seen?.takeIf { near(it.latitude, it.longitude, point) }

    fun radarFor(point: GeoPoint): RadarView {
        val now = clock.instant()
        val last = asked?.takeIf { near(it.first.latitude, it.first.longitude, point) }
        val frames = seenFor(point)?.radar?.takeIf { list -> list.any { !it.time.isBefore(now) } }
        return when {
            last != null && outside -> RadarView.Outside
            frames != null -> RadarView.Ready(frames)
            last == null || source == null -> RadarView.Loading
            else -> RadarView.Failed
        }
    }

    /** Пора ли спросить снова: другое место или прошло [REFRESH_AFTER]. */
    fun isDue(point: GeoPoint): Boolean {
        val (place, at) = asked ?: return true
        return !near(place.latitude, place.longitude, point) || Duration.between(at, clock.instant()) >= REFRESH_AFTER
    }

    /** Наблюдение с прошлого раза, если оно об этом месте и своего ещё нет. Читает файл: не с главного потока вызывающего. */
    suspend fun restore(point: GeoPoint) {
        if (seenFor(point) != null) return
        withContext(worker) { saved() }?.takeIf { near(it.latitude, it.longitude, point) }?.let { seen = it }
    }

    /** Спрашивает заново; истина, если есть что показать нового (в том числе «карточки радара здесь нет»). */
    suspend fun fetch(point: GeoPoint): Boolean {
        val observer = source ?: return false
        val now = clock.instant()
        val got = try {
            withContext(worker) {
                val abroad = germany?.keyOf(point.latitude, point.longitude) == null
                observer.observe(point.latitude, point.longitude, now) to abroad
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        asked = point to now
        if (got == null) return true
        val (observation, abroad) = got
        outside = abroad
        val merged = observation.orKeep(seenFor(point))
        seen = merged
        if (!observation.isEmpty) withContext(worker) { keep(merged) }
        return true
    }

    private companion object {
        val REFRESH_AFTER: Duration = Duration.ofMinutes(5)
    }
}
