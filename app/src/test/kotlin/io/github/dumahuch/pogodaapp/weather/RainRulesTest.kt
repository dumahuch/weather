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

    private fun <T> near(value: T, km: Double = 5.0) = Reading(value, km * 1000)

    private fun station(
        weather: StationWeather? = StationWeather.Dry,
        rain10: Double? = 0.0,
        rain60: Double? = 0.0,
        km: Double = 5.0,
        minutes: Long = 15,
        airport: Boolean = false,
    ) = StationNow(
        at = now.minusSeconds(minutes * 60),
        airport = airport,
        weather = weather?.let { near(it, km) },
        rain10Mm = rain10?.let { near(it, km) },
        rain60Mm = rain60?.let { near(it, km) },
    )

    private fun says(model: Condition, radar: List<RadarFrame>? = null, station: StationNow? = null, wetBulb: Double? = 6.0, drizzle: Boolean = false, mm: Double? = null, near: Boolean = false) =
        RainRules.now(model, drizzle, mm, near, radar, station, wetBulb, now)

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
    fun stationIsWetOnlyWhenItsGaugeMeasuredSomething() {
        assertEquals(Wet.Yes, RainRules.station(station(StationWeather.Rain, rain10 = 0.03), now))
        assertEquals("один датчик: у места мокро лишь в 23 % случаев", Wet.Unknown, RainRules.station(station(StationWeather.Rain), now))
        assertEquals(Wet.No, RainRules.station(station(), now))
        assertEquals(Wet.No, RainRules.station(station(StationWeather.Fog), now))
        assertEquals("дождь был, но час назад", Wet.No, RainRules.station(station(StationWeather.Dry, rain60 = 0.4), now))
        assertEquals("без датчика решает осадкомер", Wet.No, RainRules.station(station(weather = null), now))
        assertEquals("нет ни датчика, ни осадкомера", Wet.Unknown, RainRules.station(station(weather = null, rain10 = null, rain60 = null), now))
    }

    @Test
    fun oldAndDistantStationsSayNothing() {
        assertEquals(Wet.Unknown, RainRules.station(station(minutes = 46), now))
        assertEquals(Wet.Unknown, RainRules.station(station(km = 21.0), now))
        assertEquals("аэропорты пишут реже", Wet.No, RainRules.station(station(minutes = 60, airport = true, rain10 = null, rain60 = null), now))
        assertEquals(Wet.Unknown, RainRules.station(null, now))
    }

    @Test
    fun measuredRainCountsWhenTheForecastExpectsRainAroundNow() {
        val gauge = station(StationWeather.Rain, rain10 = 0.05, rain60 = 0.1)
        val seen = says(Condition.Cloudy, frames(0.0, 0.0), gauge, near = true)
        assertEquals(Condition.Rain, seen.condition)
        assertTrue("радар не видит: морось", seen.drizzle)
        assertEquals(0.3, seen.mmPerHour!!, 1e-9)
        assertEquals("прогноз сух, мокро лишь в половине случаев", Condition.Cloudy, says(Condition.Cloudy, frames(0.0, 0.0), gauge).condition)
        assertEquals("ливень прошёл у станции", Condition.Partly, says(Condition.Partly, frames(0.0, 0.0), station(StationWeather.Rain, rain10 = 1.5), near = true).condition)
    }

    @Test
    fun stationSensorAloneKeepsTheForecastEitherWay() {
        val sensor = station(StationWeather.Rain)
        assertEquals(Condition.Cloudy, says(Condition.Cloudy, frames(0.0, 0.0), sensor, near = true).condition)
        val rain = says(Condition.Rain, frames(0.0, 0.0), sensor, drizzle = true, mm = 0.1)
        assertEquals("морось прогноза не отменяется", Condition.Rain, rain.condition)
        assertTrue(rain.drizzle)
    }

    @Test
    fun dryStationCancelsForecastRainUnlessRadarSeesIt() {
        val radarLess = says(Condition.Rain, null, station(), mm = 0.8)
        assertEquals("так и было в 73 % случаев", Condition.Cloudy, radarLess.condition)
        assertFalse(radarLess.confirmedDry)
        val both = says(Condition.Rain, frames(0.0, 0.0), station(), mm = 0.8)
        assertEquals(Condition.Cloudy, both.condition)
        assertTrue(both.confirmedDry)
        assertEquals("радар видит дождь", Condition.Rain, says(Condition.Rain, frames(0.4, 0.4), station(), mm = 0.8).condition)
        assertEquals("нули пропавшего радара без станции", Condition.Rain, says(Condition.Rain, frames(0.0, 0.0), mm = 0.8).condition)
        assertEquals("гроза остаётся грозой", Condition.Storm, says(Condition.Storm, frames(0.0, 0.0), station()).condition)
        assertEquals("аэропорт за границей", Condition.Cloudy, says(Condition.Rain, null, station(airport = true, rain10 = null, rain60 = null)).condition)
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
