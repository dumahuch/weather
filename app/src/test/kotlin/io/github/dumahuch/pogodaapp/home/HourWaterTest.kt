package io.github.dumahuch.pogodaapp.home

import io.github.dumahuch.pogodaapp.forecast.PrecipitationKind
import io.github.dumahuch.pogodaapp.forecast.RainIntensity
import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.HourPoint
import java.time.Instant
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HourWaterTest {
    private val start = Instant.parse("2026-12-27T11:00:00Z")

    private fun hour(
        index: Int,
        mm: Double = 0.0,
        condition: Condition = if (mm > 0) Condition.Rain else Condition.Cloudy,
        drizzle: Boolean = false,
        snowCm: Double = 0.0,
    ) = HourPoint(start.plusSeconds(index * 3600L), 5.0, condition, isDay = true, precipitationMm = mm, drizzle = drizzle, snowfallCm = snowCm)

    private fun strip(vararg mm: Double) = mm.mapIndexed { index, value -> hour(index, value) }

    @Test
    fun weakRainIsWellVisibleAndADownpourStaysBelowTheTemperature() {
        assertEquals(0f, HourWater.height(0.0), 0f)
        assertEquals(HourWater.MIN, HourWater.height(0.1), 0f)
        assertEquals(24f, HourWater.height(1.0), 0.001f)
        assertTrue(HourWater.height(2.4) > HourWater.height(1.6))
        assertEquals(HourWater.MAX, HourWater.height(20.0), 0f)
    }

    @Test
    fun anHourThatRainsWithoutMillimetresGetsAThinStripAndALessThanLabel() {
        for (weak in listOf(hour(0, condition = Condition.Rain), hour(0, drizzle = true), hour(0, mm = 0.03))) {
            assertTrue(HourWater.isWet(weak))
            assertEquals(HourWater.TRACE, HourWater.height(weak), 0f)
            assertEquals("<0,1", HourWater.amount(weak, Locale.GERMANY))
        }
        assertEquals("гроза без дождя сухая", 0f, HourWater.height(hour(0, condition = Condition.Storm)), 0f)
    }

    @Test
    fun spellsAreRunsOfWetHours() {
        assertEquals(emptyList<IntRange>(), HourWater.spells(strip(0.0, 0.0)))
        assertEquals(listOf(1..3, 6..6), HourWater.spells(strip(0.0, 0.2, 0.6, 0.1, 0.0, 0.0, 0.4)))
        assertEquals(listOf(0..1), HourWater.spells(strip(0.3, 0.3)))
    }

    @Test
    fun theTourShowsTheBiggestRainInSight() {
        assertNull(HourWater.telling(strip(0.0, 0.0)))
        assertEquals("слабый сейчас, сильный следом", 2..4, HourWater.telling(strip(0.05, 0.0, 0.4, 1.6, 2.4, 0.0)))
        assertEquals("всё далеко: ближайший", 7..7, HourWater.telling(strip(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.1, 0.0, 5.0)))
    }

    @Test
    fun theUnitStandsAtTheFirstHourOfEachRainAndWhereSnowBegins() {
        val hours = strip(0.2, 0.1, 0.0, 0.4) + hour(4, mm = 2.0, condition = Condition.Snow, snowCm = 1.4) + hour(5, mm = 1.0, condition = Condition.Snow, snowCm = 0.7)
        assertEquals(listOf(true, false, true, true, false), listOf(0, 1, 3, 4, 5).map { HourWater.showsUnit(hours, it) })
        assertEquals("1,4", HourWater.amount(hours[4], Locale.GERMANY))
    }

    @Test
    fun inALongRainTheUnitComesBackSoOneIsAlwaysOnTheScreen() {
        val hours = List(24) { hour(it, 1.0) }
        assertEquals(listOf(0, 5, 10, 15, 20), hours.indices.filter { HourWater.showsUnit(hours, it) })
    }

    @Test
    fun theHeadingSaysWhenRainBegins() {
        val ahead = RainAhead.of(strip(0.0, 0.0, 0.3, 3.1, 0.6, 0.0))
        assertEquals(RainAhead(PrecipitationKind.Rain, start.plusSeconds(2 * 3600), singleHour = false, intensity = RainIntensity.Moderate), ahead)
        assertEquals(true, RainAhead.of(strip(0.0, 0.3, 0.0))?.singleHour)
    }

    @Test
    fun theHeadingIsSilentWhenItRainsNowOrStaysDryForADay() {
        assertNull(RainAhead.of(strip(0.3, 0.0, 0.5)))
        assertNull(RainAhead.of(strip(0.0, 0.0)))
        assertNull("дождь через сутки: «с 11:00» читалось бы как сегодня", RainAhead.of(List(24) { hour(it) } + hour(24, 1.0)))
    }
}
