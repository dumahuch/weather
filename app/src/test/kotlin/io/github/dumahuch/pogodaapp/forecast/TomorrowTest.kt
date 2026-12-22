package io.github.dumahuch.pogodaapp.forecast

import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.CurrentWeather
import io.github.dumahuch.pogodaapp.weather.DayForecast
import io.github.dumahuch.pogodaapp.weather.DayRange
import io.github.dumahuch.pogodaapp.weather.Forecast
import io.github.dumahuch.pogodaapp.weather.HourDetails
import io.github.dumahuch.pogodaapp.weather.HourPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Страница «Завтра»: какие сутки берутся и что говорится в сравнении с сегодня. */
class TomorrowTest {

    private val zone = ZoneId.of("Europe/Berlin")
    private val midnight = Instant.parse("2026-10-27T23:00:00Z")
    private val date = LocalDate.of(2026, 10, 28)

    private fun at(hour: Int): Instant = midnight.plus(Duration.ofHours(hour.toLong()))

    /** Часы от начала сегодняшних суток: 0–23 сегодня, 24–47 завтра. */
    private fun forecast(max: Double, weather: Map<Int, Condition> = emptyMap(), sky: Condition = Condition.Clear) = Forecast(
        zone = zone,
        current = CurrentWeather(midnight, 8.0, 6.0, sky, true),
        today = DayRange(10.0, 5.0),
        hours = (0 until 48).map { hour ->
            val condition = weather[hour] ?: sky
            HourPoint(at(hour), 8.0, condition, hour % 24 in 8..17, if (condition == Condition.Rain) 0.5 else 0.0)
        },
        days = listOf(10.0, max).mapIndexed { i, top ->
            DayForecast(date.plusDays(i.toLong()), sky, top, 3.0, 0.0, null, 20.0, 30.0, 1.0, null, null)
        },
        hourDetails = (0 until 48).map { hour ->
            HourDetails(at(hour), if (hour in 30..41) 60 else 90, null, null, null, null, null, null)
        },
    )

    private fun hours(range: IntRange, condition: Condition) = range.associateWith { condition }

    private fun compare(forecast: Forecast) = tomorrowOf(forecast, at(15))!!.comparison

    @Test
    fun sameDryWeatherAddsNothing() {
        assertEquals(DayComparison(0, SkyNote.Same), compare(forecast(max = 12.0)))
    }

    @Test
    fun threeDegreesAreNamedInBothDirections() {
        assertEquals(3, compare(forecast(max = 13.0)).degrees)
        assertEquals(-4, compare(forecast(max = 6.0)).degrees)
    }

    @Test
    fun newRainIsNamedWithItsTime() {
        val note = compare(forecast(14.0, hours(36..41, Condition.Rain))).note as SkyNote.Expect
        assertEquals(SkyKind.Rain, note.sky.kind)
        assertEquals(SkyTime.Parts(listOf(DayPartLabel.Day)), note.sky.time)
        assertEquals(false, note.also)
    }

    @Test
    fun rainOnBothDaysIsAlso() {
        val note = compare(forecast(10.0, hours(8..10, Condition.Rain) + hours(24..47, Condition.Rain))).note as SkyNote.Expect
        assertTrue(note.also)
        assertEquals(SkyTime.AllDay, note.sky.time)
    }

    @Test
    fun rainThatEndsTodayMeansDryTomorrow() {
        assertEquals(SkyNote.Dry, compare(forecast(10.0, hours(8..12, Condition.Rain))).note)
    }

    @Test
    fun cloudsAfterAClearDayAreNamed() {
        val note = compare(forecast(10.0, hours(24..47, Condition.Partly))).note as SkyNote.Expect
        assertEquals(SkyKind.Cloudy, note.sky.kind)
        assertTrue(note.sky.partly)
    }

    private fun of(forecast: Forecast) = tomorrowOf(forecast, at(15))!!

    @Test
    fun snowOnlyAtNightDoesNotNameTheDay() {
        val tomorrow = of(forecast(10.0, hours(24..28, Condition.Snow) + hours(30..47, Condition.Cloudy)))
        assertEquals(SkyKind.Cloudy, tomorrow.sky.kind)
        assertEquals(SkyKind.Snow, tomorrow.worst.kind)
        assertEquals(SkyTime.Parts(listOf(DayPartLabel.Night)), tomorrow.worst.time)
        val note = tomorrow.comparison.note as SkyNote.Night
        assertEquals(SkyKind.Snow, note.night.kind)
        assertNull("днём сухо", note.day)
    }

    @Test
    fun dayRainAndNightSnowAreBothNamed() {
        val tomorrow = of(forecast(10.0, hours(25..28, Condition.Snow) + hours(36..41, Condition.Rain)))
        assertEquals(SkyKind.Rain, tomorrow.sky.kind)
        assertEquals(SkyKind.Snow, tomorrow.worst.kind)
        val note = tomorrow.comparison.note as SkyNote.Night
        assertEquals(SkyKind.Rain, note.day?.kind)
    }

    @Test
    fun nightRainAfterADryDayTodayIsNotCalledDry() {
        val tomorrow = of(forecast(10.0, hours(8..12, Condition.Rain) + hours(25..28, Condition.Rain)))
        assertEquals(SkyKind.Clear, tomorrow.sky.kind)
        assertEquals(SkyKind.Rain, (tomorrow.comparison.note as SkyNote.Night).night.kind)
    }

    @Test
    fun sameRainAtNightAndByDayIsNamedOnce() {
        val tomorrow = of(forecast(10.0, hours(25..28, Condition.Rain) + hours(36..41, Condition.Rain)))
        val note = tomorrow.comparison.note as SkyNote.Expect
        assertEquals(SkyTime.Parts(listOf(DayPartLabel.Night, DayPartLabel.Day)), note.sky.time)
    }

    @Test
    fun humidityIsTheDaytimeAverage() {
        assertEquals(60, tomorrowOf(forecast(10.0), at(15))!!.humidity)
    }

    @Test
    fun afterMidnightTomorrowIsTheNextDate() {
        assertNull("за последними сутками прогноза завтра нет", tomorrowOf(forecast(10.0), at(24)))
    }
}
