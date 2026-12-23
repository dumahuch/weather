package io.github.dumahuch.pogodaapp.sky

import io.github.dumahuch.pogodaapp.data.StationNow
import io.github.dumahuch.pogodaapp.forecast.PrecipitationCaption
import io.github.dumahuch.pogodaapp.forecast.precipitationCaption
import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.CurrentWeather
import io.github.dumahuch.pogodaapp.weather.DayRange
import io.github.dumahuch.pogodaapp.weather.Forecast
import io.github.dumahuch.pogodaapp.weather.HourPoint
import io.github.dumahuch.pogodaapp.weather.RadarFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class NowObservationTest {
    private val now = Instant.parse("2026-12-23T09:20:00Z")
    private val latitude = 52.37
    private val longitude = 9.73

    private fun forecast(condition: Condition, drizzle: Boolean = false): Forecast {
        val start = Instant.parse("2026-12-23T00:00:00Z")
        return Forecast(
            zone = ZoneOffset.UTC,
            current = CurrentWeather(now.minusSeconds(300), 4.0, 1.0, condition, isDay = true, drizzle = drizzle),
            today = DayRange(5.0, 1.0),
            hours = (0 until 48).map { HourPoint(start.plusSeconds(it * 3600L), 4.0, condition, isDay = true, precipitationMm = 0.0) },
        )
    }

    private fun station(
        cover: Double? = 100.0,
        at: Instant = now.minusSeconds(1_200),
        distanceM: Double? = 8_000.0,
        rain10: Double? = 0.0,
        rain60: Double? = 0.0,
    ) = StationNow(coverPercent = cover, windKmh = null, at = at, distanceM = distanceM, rain10Mm = rain10, rain60Mm = rain60)

    private fun radar(vararg mm: Double) =
        mm.mapIndexed { index, value -> RadarFrame(now.minusSeconds(300L * (mm.size - 1 - index)), value) }

    private fun seen(station: StationNow? = null, radar: List<RadarFrame> = emptyList()) =
        NowObservation(latitude, longitude, station, radar)

    private fun word(observation: NowObservation, forecast: Forecast) =
        observation.live(forecast, latitude, longitude, now)!!.condition

    @Test
    fun stationCloudsChangeTheDryWordAsOnHome() {
        assertEquals(Condition.Cloudy, word(seen(station(cover = 100.0)), forecast(Condition.Clear)))
        assertEquals(Condition.Clear, word(seen(station(cover = 10.0)), forecast(Condition.Cloudy)))
    }

    @Test
    fun radarDecidesWhetherItRains() {
        assertEquals(Condition.Rain, word(seen(station(), radar(1.0, 1.2)), forecast(Condition.Clear)))
        assertEquals(Condition.Cloudy, word(seen(station(), radar(0.0, 0.0)), forecast(Condition.Rain)))
        // Кадры старше 12 минут уже не «сейчас»: остаётся прогноз.
        val old = listOf(RadarFrame(now.minusSeconds(1_200), 2.0))
        assertEquals(Condition.Cloudy, word(seen(null, old), forecast(Condition.Cloudy)))
    }

    @Test
    fun wetGaugeMakesDrizzleAndTheCaptionAgreesWithTheWord() {
        val before = forecast(Condition.Cloudy)
        val live = seen(station(rain10 = 0.03, rain60 = 0.1)).live(before, latitude, longitude, now)!!
        assertTrue(live.drizzle)
        val after = before.seenAs(live)
        assertEquals(Condition.Rain, after.current.condition)
        assertEquals(PrecipitationCaption.None, precipitationCaption(before, now))
        assertNotEquals(PrecipitationCaption.None, precipitationCaption(after, now))
    }

    @Test
    fun oldDistantOrForeignObservationChangesNothing() {
        val clear = forecast(Condition.Clear)
        assertEquals(Condition.Clear, word(seen(station(at = now.minusSeconds(101 * 60L))), clear))
        assertEquals(Condition.Clear, word(seen(station(distanceM = 31_000.0)), clear))
        assertNull(seen(station()).live(clear, latitude + 0.2, longitude, now))
    }

    @Test
    fun recordSurvivesStorageWithGapsAndBrokenTextGivesNothing() {
        val full = seen(station(), radar(0.3, 0.6))
        assertEquals(full, NowObservation.decode(full.encode()))
        val bare = seen(station(cover = null, distanceM = null, rain10 = null, rain60 = null))
        assertEquals(bare, NowObservation.decode(bare.encode()))
        val radarOnly = seen(null, radar(0.6))
        assertEquals(radarOnly, NowObservation.decode(radarOnly.encode()))
        assertNull(NowObservation.decode(null))
        assertNull(NowObservation.decode("1|2"))
        assertNull(NowObservation.decode("x|y|||||||"))
    }
}
