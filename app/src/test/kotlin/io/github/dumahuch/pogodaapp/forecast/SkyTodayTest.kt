package io.github.dumahuch.pogodaapp.forecast

import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.CurrentWeather
import io.github.dumahuch.pogodaapp.weather.DayRange
import io.github.dumahuch.pogodaapp.weather.Forecast
import io.github.dumahuch.pogodaapp.weather.HourPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Значок и подпись под температурой: приоритет погоды, части суток и ночь после 18:00. */
class SkyTodayTest {

    private val zone = ZoneId.of("Europe/Berlin")
    private val midnight = Instant.parse("2026-10-27T23:00:00Z")

    /** 48 часов с начала суток; ключи это часы от их начала (24 это полночь следующих суток). */
    private fun forecast(weather: Map<Int, Condition> = emptyMap(), mm: Map<Int, Double> = emptyMap()) = Forecast(
        zone = zone,
        current = CurrentWeather(midnight, 8.0, 6.0, Condition.Clear, true),
        today = DayRange(10.0, 5.0),
        hours = (0 until 48).map { hour ->
            HourPoint(
                time = midnight.plus(Duration.ofHours(hour.toLong())),
                temperature = 8.0,
                condition = weather[hour] ?: Condition.Clear,
                isDay = hour % 24 in 8..17,
                precipitationMm = mm[hour] ?: 0.0,
            )
        },
    )

    private fun sky(forecast: Forecast, hour: Int, now: Condition = Condition.Clear) =
        skyToday(forecast, midnight.plus(Duration.ofHours(hour.toLong())), now, false)

    private fun hours(range: IntRange, condition: Condition) = range.associateWith { condition }

    private fun rain(range: IntRange) = forecast(hours(range, Condition.Rain), range.associateWith { 0.5 })

    private fun parts(vararg labels: DayPartLabel) = SkyTime.Parts(labels.toList())

    @Test
    fun clearDayIsClearAllDayWithTheSun() {
        assertEquals(SkyToday(SkyKind.Clear, SkyTime.AllDay, isDay = true), sky(forecast(), 8))
    }

    @Test
    fun cloudsBeatClearSkyAndNameTheirPartOfTheDay() {
        val result = sky(forecast(hours(19..23, Condition.Cloudy)), 8)!!
        assertEquals(SkyKind.Cloudy, result.kind)
        assertEquals(parts(DayPartLabel.Evening), result.time)
    }

    @Test
    fun oneCloudyHourInAPartIsNotEnough() {
        assertEquals(SkyKind.Clear, sky(forecast(mapOf(14 to Condition.Partly)), 8)!!.kind)
    }

    @Test
    fun worseWeatherWins() {
        val weather = hours(8..23, Condition.Cloudy) + mapOf(9 to Condition.Rain, 15 to Condition.Snow, 20 to Condition.Storm)
        val result = sky(forecast(weather, mapOf(9 to 2.0)), 8)!!
        assertEquals(SkyKind.Storm, result.kind)
        assertEquals(parts(DayPartLabel.Evening), result.time)
    }

    @Test
    fun rainOnThreePartsIsAllDay() {
        assertEquals(SkyTime.AllDay, sky(rain(7..20), 7)!!.time)
    }

    @Test
    fun rainTonightIsNotShownBeforeTheEvening() {
        assertEquals(SkyKind.Clear, sky(rain(25..29), 15)!!.kind)
    }

    @Test
    fun rainAfterMidnightSaysWhenItStarts() {
        val result = sky(rain(25..29), 19)!!
        assertEquals(SkyKind.Rain, result.kind)
        assertEquals(SkyTime.From(1), result.time)
    }

    @Test
    fun rainThroughTheNightIsAllNight() {
        assertEquals(SkyTime.AllNight, sky(rain(24..29), 19)!!.time)
        assertEquals(SkyTime.AllNight, sky(rain(22..29), 22)!!.time)
    }

    @Test
    fun rainNowAndAtNightEarlyInTheEveningNamesBoth() {
        assertEquals(parts(DayPartLabel.Evening, DayPartLabel.Night), sky(rain(19..29), 19)!!.time)
    }

    @Test
    fun rainSeenNowButMissingInHoursSaysNow() {
        val result = sky(forecast(), 14, now = Condition.Rain)!!
        assertEquals(SkyKind.Rain, result.kind)
        assertEquals(SkyTime.Now, result.time)
    }

    @Test
    fun rainSeenNowJoinsTheLaterRain() {
        assertEquals(parts(DayPartLabel.SecondHalf), sky(rain(20..21), 14, now = Condition.Rain)!!.time)
    }

    @Test
    fun cloudsNowJoinTheCloudsOfTheNight() {
        assertEquals(parts(DayPartLabel.Evening, DayPartLabel.Night), sky(forecast(hours(26..29, Condition.Cloudy)), 19, now = Condition.Partly)!!.time)
    }

    @Test
    fun cloudsNowBeforeAClearRestSayNow() {
        val result = sky(forecast(), 14, now = Condition.Partly)!!
        assertEquals(SkyKind.Cloudy, result.kind)
        assertEquals(SkyTime.Now, result.time)
        assertTrue(result.partly)
    }

    @Test
    fun rainLaterStaysAboveCloudsNow() {
        assertEquals(SkyTime.From(1), sky(rain(25..29), 19, now = Condition.Cloudy)!!.time)
    }

    @Test
    fun snowLaterStaysAboveRainNow() {
        assertEquals(SkyKind.Snow, sky(forecast(hours(20..21, Condition.Snow)), 14, now = Condition.Rain)!!.kind)
    }

    @Test
    fun oneHourOfFogIsIgnoredAndTwoAreNot() {
        assertEquals(SkyKind.Clear, sky(forecast(mapOf(7 to Condition.Fog)), 6)!!.kind)
        assertEquals(SkyKind.Fog, sky(forecast(hours(7..8, Condition.Fog)), 6)!!.kind)
    }

    @Test
    fun noHoursAheadGivesNothing() {
        assertNull(sky(forecast(), 72))
    }
}
