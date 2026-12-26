package io.github.dumahuch.pogodaapp.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Правила «идёт ли дождь»: радар, осадкомер, датчик погоды станции и прогноз. */
class RainRulesTest {
    private val now = Instant.parse("2026-12-26T10:00:00Z")

    private fun frames(vararg mm: Double) = mm.mapIndexed { i, v -> RadarFrame(now.minusSeconds(300L * (mm.size - 1 - i)), v) }

    private fun <T> near(value: T, km: Double = 5.0) = Reading(value, km * 1000, 50.0)

    private fun station(
        weather: StationWeather? = StationWeather.Dry,
        rain10: Double? = 0.0,
        rain60: Double? = 0.0,
        visibility: Double? = 8_000.0,
        km: Double = 5.0,
        minutes: Long = 15,
        airport: Boolean = false,
    ) = StationNow(
        at = now.minusSeconds(minutes * 60),
        airport = airport,
        weather = weather?.let { near(it, km) },
        rain10Mm = rain10?.let { near(it, km) },
        rain60Mm = rain60?.let { near(it, km) },
        visibilityM = visibility?.let { near(it, km) },
    )

    private fun says(model: Condition, radar: List<RadarFrame>? = null, station: StationNow? = null, wetBulb: Double? = 6.0, drizzle: Boolean = false, mm: Double? = null) =
        RainRules.now(model, drizzle, mm, radar, station, wetBulb, now)

    @Test
    fun weakestRadarSignalInTwoFramesIsRain() {
        // Наименьшее, что отдаёт радар: 0,01 мм за пять минут, то есть 0,12 мм/ч. До 0.9.3 это было «Пасмурно».
        assertEquals(Wet.Yes, RainRules.radar(frames(0.12, 0.12)))
        assertEquals("одиночный слабый кадр это шум", Wet.Unknown, RainRules.radar(frames(0.0, 0.2)))
        assertEquals(Wet.Yes, RainRules.radar(frames(0.0, 0.8)))
        assertEquals(Wet.No, RainRules.radar(frames(0.0, 0.0)))
        assertEquals(Wet.Unknown, RainRules.radar(emptyList()))
    }

    @Test
    fun onlyFreshFramesAreNow() {
        assertTrue(RainRules.recentFrames(listOf(RadarFrame(now.minusSeconds(3600), 3.0), RadarFrame(now.plusSeconds(1200), 3.0)), now).isEmpty())
        assertTrue(RainRules.recentFrames(null, now).isEmpty())
        assertEquals(listOf(0.1, 0.2), RainRules.recentFrames(frames(0.1, 0.2).reversed(), now).map { it.mmPerHour })
    }

    @Test
    fun stationSeesDrizzleThatTheGaugeMisses() {
        assertEquals(Wet.Yes, RainRules.station(station(StationWeather.Rain), now))
        assertEquals(Wet.Yes, RainRules.station(station(weather = null, rain10 = 0.03), now))
        assertEquals("видно на 46 км: ошибка датчика", Wet.Unknown, RainRules.station(station(StationWeather.Rain, visibility = 46_000.0), now))
        assertEquals(Wet.No, RainRules.station(station(), now))
        assertEquals(Wet.No, RainRules.station(station(StationWeather.Fog), now))
        assertEquals("дождь был, но час назад", Wet.No, RainRules.station(station(StationWeather.Dry, rain60 = 0.4), now))
        assertEquals("без датчика и осадкомера неизвестно", Wet.Unknown, RainRules.station(station(weather = null, rain10 = null, rain60 = null), now))
    }

    @Test
    fun oldAndDistantStationsSayNothing() {
        assertEquals(Wet.Unknown, RainRules.station(station(StationWeather.Rain, minutes = 46), now))
        assertEquals(Wet.Unknown, RainRules.station(station(StationWeather.Rain, km = 21.0), now))
        assertEquals("аэропорты пишут реже", Wet.Yes, RainRules.station(station(StationWeather.Rain, minutes = 60, airport = true, rain10 = null, rain60 = null, visibility = null), now))
        assertEquals(Wet.Unknown, RainRules.station(null, now))
    }

    @Test
    fun drizzleOutsideIsNotCalledDry() {
        val seen = says(Condition.Cloudy, frames(0.0, 0.0), station(StationWeather.Rain))
        assertEquals(Condition.Rain, seen.condition)
        assertTrue(seen.drizzle)
        assertTrue(seen.mmPerHour!! > 0)
        assertFalse(seen.confirmedDry)
    }

    @Test
    fun showerAtTheStationIsNotDrizzleHere() {
        val seen = says(Condition.Partly, frames(0.0, 0.0), station(StationWeather.Rain, rain10 = 1.5, rain60 = 1.5))
        assertEquals(Condition.Partly, seen.condition)
    }

    @Test
    fun forecastRainIsCancelledOnlyByRadarTogetherWithTheStation() {
        assertEquals("нули пропавшего радара", Condition.Rain, says(Condition.Rain, frames(0.0, 0.0), mm = 0.8).condition)
        assertEquals("станция не видит соседнюю тучу", Condition.Rain, says(Condition.Rain, null, station(), mm = 0.8).condition)
        val both = says(Condition.Rain, frames(0.0, 0.0), station(), mm = 0.8)
        assertEquals(Condition.Cloudy, both.condition)
        assertTrue(both.confirmedDry)
        assertEquals("гроза остаётся грозой", Condition.Storm, says(Condition.Storm, frames(0.0, 0.0), station()).condition)
    }

    @Test
    fun radarRainHasItsStrengthAndIsNotDrizzle() {
        val seen = says(Condition.Cloudy, frames(1.0, 1.2), station(StationWeather.Rain))
        assertEquals(Condition.Rain, seen.condition)
        assertFalse(seen.drizzle)
        assertEquals(1.2, seen.mmPerHour!!, 1e-9)
        assertTrue("морось прогноза и радара", says(Condition.Rain, frames(0.12, 0.12), drizzle = true).drizzle)
    }

    @Test
    fun airportNamesDrizzleItself() {
        fun airport(weather: StationWeather) = station(weather, rain10 = null, rain60 = null, visibility = null, airport = true)
        assertTrue(says(Condition.Cloudy, null, airport(StationWeather.Drizzle)).drizzle)
        val rain = says(Condition.Cloudy, null, airport(StationWeather.Rain))
        assertEquals(Condition.Rain, rain.condition)
        assertFalse(rain.drizzle)
    }

    @Test
    fun wetBulbTellsSnowFromRainAndTheStationDecidesAtTheBorder() {
        assertEquals(Condition.Snow, RainRules.phase(-0.5))
        assertEquals(Condition.Rain, RainRules.phase(0.6))
        assertEquals(Condition.Snow, RainRules.phase(0.6, StationWeather.Snow))
        assertEquals(Condition.Rain, RainRules.phase(-0.5, StationWeather.Rain))
        assertEquals("в долине дождь, на горе мороз", Condition.Snow, RainRules.phase(-3.0, StationWeather.Rain))
        assertEquals(Condition.Rain, RainRules.phase(3.0, StationWeather.Snow))
        assertEquals("ничего не известно", Condition.Rain, RainRules.phase(null))
        assertEquals(Condition.Snow, says(Condition.Cloudy, frames(0.6, 0.6), wetBulb = -2.0).condition)
    }
}
