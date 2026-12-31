package io.github.dumahuch.pogodaapp.home

import io.github.dumahuch.pogodaapp.data.EuropePollenParser
import io.github.dumahuch.pogodaapp.data.EuropePollenSource
import io.github.dumahuch.pogodaapp.data.PollenParser
import io.github.dumahuch.pogodaapp.data.PollenSource
import io.github.dumahuch.pogodaapp.location.GeoPoint
import io.github.dumahuch.pogodaapp.location.PollenRegionLocator
import io.github.dumahuch.pogodaapp.location.distanceKm
import io.github.dumahuch.pogodaapp.places.PlacesLogic
import io.github.dumahuch.pogodaapp.weather.Coverage
import io.github.dumahuch.pogodaapp.weather.PollenForecast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * Пыльца для места на экране. В Германии по месту определяется район ([PollenRegionLocator]) и берётся его строка из файла
 * DWD для всей страны; в остальной Европе берётся модель CAMS для самой точки. Последний ответ хранится в памяти
 * [VALID_FOR]; чем кончилась последняя попытка, видно в [PollenStatus] (по нему экран прячет плитку, а экран проверки
 * объясняет пустую).
 */
internal class PollenFeed(
    private val source: PollenSource?,
    private val europe: EuropePollenSource?,
    private val regions: PollenRegionLocator?,
    private val clock: Clock,
    private val worker: CoroutineDispatcher,
) {
    private class Entry(val point: GeoPoint, val at: Instant, val forecast: PollenForecast)

    private class Outcome(val point: GeoPoint, val status: PollenStatus)

    private var entry: Entry? = null
    private var outcome: Outcome? = null

    fun forecastFor(point: GeoPoint): PollenForecast? {
        val last = entry ?: return null
        val fresh = Duration.between(last.at, clock.instant()) < VALID_FOR
        return if (fresh && nearby(point, last.point)) last.forecast else null
    }

    fun statusFor(point: GeoPoint): PollenStatus {
        if (forecastFor(point) != null) return PollenStatus.Loaded
        val last = outcome ?: return PollenStatus.Pending
        return if (last.status != PollenStatus.Loaded && nearby(point, last.point)) last.status else PollenStatus.Pending
    }

    /**
     * Запрашивает пыльцу для [point]. Истина, если попытка была и её итог надо показать; ложь, если источника нет или
     * данные для этого места ещё свежие.
     */
    suspend fun fetch(point: GeoPoint): Boolean {
        val file = source ?: return false
        val locator = regions ?: return false
        if (forecastFor(point) != null) return false
        outcome = Outcome(point, attempt(point, file, locator))
        return true
    }

    private suspend fun attempt(point: GeoPoint, file: PollenSource, locator: PollenRegionLocator): PollenStatus {
        return try {
            val key = withContext(worker) { locator.keyOf(point.latitude, point.longitude) }
            val now = clock.instant()
            val forecast = if (key != null) {
                val raw = file.fetchRaw()
                withContext(worker) { PollenParser.parse(raw, key, now.atZone(ZONE).toLocalDate()) }
            } else {
                val model = europe?.takeIf { Coverage.inCamsEurope(point.latitude, point.longitude) } ?: return PollenStatus.NotCovered
                val raw = model.fetchRaw(point.latitude, point.longitude)
                withContext(worker) { EuropePollenParser.parse(raw, now) }
            }
            when {
                forecast == null -> PollenStatus.Unavailable
                forecast.kinds.isEmpty() -> PollenStatus.NotCovered
                else -> {
                    entry = Entry(point, now, forecast)
                    PollenStatus.Loaded
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PollenStatus.Unavailable
        }
    }

    private fun nearby(a: GeoPoint, b: GeoPoint): Boolean = distanceKm(a, b) < PlacesLogic.SAME_PLACE_KM

    private companion object {
        /** Файл DWD выходит раз в сутки, модель CAMS тоже, поэтому пыльцу перезапрашиваем не чаще чем раз в шесть часов. */
        val VALID_FOR: Duration = Duration.ofHours(6)

        /** День выпуска файла DWD считается по немецкому времени. */
        val ZONE: ZoneId = ZoneId.of("Europe/Berlin")
    }
}
