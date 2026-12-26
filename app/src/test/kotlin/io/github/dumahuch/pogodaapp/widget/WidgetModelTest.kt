package io.github.dumahuch.pogodaapp.widget

import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.CurrentWeather
import io.github.dumahuch.pogodaapp.weather.DayForecast
import io.github.dumahuch.pogodaapp.weather.DayRange
import io.github.dumahuch.pogodaapp.weather.Forecast
import io.github.dumahuch.pogodaapp.weather.HourDetails
import io.github.dumahuch.pogodaapp.weather.HourPoint
import io.github.dumahuch.pogodaapp.weather.Observation
import io.github.dumahuch.pogodaapp.weather.Place
import io.github.dumahuch.pogodaapp.weather.Reading
import io.github.dumahuch.pogodaapp.weather.StationNow
import io.github.dumahuch.pogodaapp.weather.StationWeather
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class WidgetModelTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private val now = Instant.parse("2026-11-12T15:20:00Z")
    private val start = Instant.parse("2026-11-12T00:00:00Z")

    private fun day(offset: Long, max: Double, min: Double, mm: Double = 0.0) = DayForecast(
        date = LocalDate.of(2026, 11, 12).plusDays(offset),
        condition = Condition.Cloudy,
        max = max,
        min = min,
        precipitationMm = mm,
        precipitationProbability = null,
        windMaxKmh = 10.0,
        gustMaxKmh = 20.0,
        uvMax = 1.0,
        sunrise = Instant.parse("2026-11-12T06:41:00Z"),
        sunset = Instant.parse("2026-11-12T15:36:00Z"),
    )

    private fun forecast(days: List<DayForecast>, windKmh: Double? = 12.0): Forecast {
        val hours = (0 until 48).map {
            HourPoint(start.plusSeconds(it * 3600L), 6.0, Condition.Cloudy, isDay = it % 24 in 7..16, precipitationMm = 0.0)
        }
        val details = hours.map {
            HourDetails(it.time, humidity = 78, pressureHpa = 1012.0, visibilityM = null, windKmh = windKmh, windDirection = null, gustKmh = null, uvIndex = null)
        }
        return Forecast(
            zone = zone,
            current = CurrentWeather(Instant.parse("2026-11-12T15:15:00Z"), 7.0, 4.0, Condition.Partly, isDay = true),
            today = DayRange(9.0, 3.0),
            hours = hours,
            days = days,
            hourDetails = details,
        )
    }

    private val place = Place(52.37, 9.73, "Ганновер")

    @Test
    fun takesCurrentValuesAndTodayRange() {
        val model = WidgetModels.of(place, forecast(listOf(day(0, 9.0, 3.0))), now)
        assertEquals("Ганновер", model.placeName)
        assertEquals(7.0, model.temperature, 0.0)
        assertEquals(4.0, model.feelsLike, 0.0)
        assertEquals(Condition.Partly, model.condition)
        assertEquals(9.0, model.high, 0.0)
        assertEquals(3.0, model.low, 0.0)
    }

    @Test
    fun skyInputsComeFromThePlaceAndTheCurrentHour() {
        val model = WidgetModels.of(place, forecast(listOf(day(0, 9.0, 3.0))), now)
        assertEquals(52.37, model.latitude, 0.0)
        assertEquals(9.73, model.longitude, 0.0)
        assertEquals(now, model.now)
        assertEquals(0.0, model.hourPrecipitationMm!!, 0.0)
        assertNull(model.cloudCoverPercent)
    }

    @Test
    fun daysAreTheFollowingOnesWithoutToday() {
        val days = (0L..7L).map { day(it, 9.0 - it, 3.0 - it) }
        val model = WidgetModels.of(place, forecast(days), now)
        assertEquals(WidgetModels.DAYS, model.days.size)
        assertEquals(LocalDate.of(2026, 11, 13), model.days.first().date)
        assertEquals(model.days.size, model.ranges.size)
    }

    @Test
    fun metricsComeFromTheCurrentHourAndToday() {
        val model = WidgetModels.of(place, forecast(listOf(day(0, 9.0, 3.0, mm = 0.4))), now)
        assertEquals(12.0, model.windKmh!!, 0.0)
        assertEquals(78, model.humidity)
        assertEquals(0.4, model.precipitationMm!!, 0.0)
    }

    @Test
    fun forecastWithoutDaysStillGivesAModel() {
        val model = WidgetModels.of(place, forecast(emptyList(), windKmh = null), now)
        assertTrue(model.days.isEmpty())
        assertNull(model.precipitationMm)
        assertNull(model.windKmh)
    }

    @Test
    fun strongWindMakesTheIconWindy() {
        assertTrue(WidgetModels.of(place, forecast(emptyList(), windKmh = 60.0), now).windy)
        assertTrue(!WidgetModels.of(place, forecast(emptyList(), windKmh = 12.0), now).windy)
    }

    @Test
    fun storedForecastFromYesterdayEveningShowsNowAndTodaysRange() {
        val old = forecast(listOf(day(0, 9.0, 3.0), day(1, 12.0, 5.0)))
            .copy(current = CurrentWeather(Instant.parse("2026-11-11T21:15:00Z"), 1.0, -1.0, Condition.Clear, isDay = false), today = DayRange(2.0, 0.0))
        val model = WidgetModels.ofStored(place, old, now)!!
        assertEquals(6.0, model.temperature, 0.0)
        assertEquals(9.0, model.high, 0.0)
        assertEquals(3.0, model.low, 0.0)
        assertEquals(Condition.Cloudy, model.condition)
        assertEquals(java.time.Duration.ofHours(18).plusMinutes(5), model.dataAge)
    }

    @Test
    fun storedForecastOlderThanADayHasNoModel() {
        val old = forecast(listOf(day(0, 9.0, 3.0)))
            .copy(current = CurrentWeather(Instant.parse("2026-11-11T15:00:00Z"), 1.0, -1.0, Condition.Clear, isDay = true))
        assertNull(WidgetModels.ofStored(place, old, now))
    }

    @Test
    fun freshStoredForecastKeepsCurrentBlockAndHasSmallAge() {
        val model = WidgetModels.ofStored(place, forecast(listOf(day(0, 9.0, 3.0))), now)!!
        assertEquals(7.0, model.temperature, 0.0)
        assertEquals(java.time.Duration.ofMinutes(5), model.dataAge)
    }

    @Test
    fun nextSunEventIsTheFirstAfterNow() {
        val today = day(0, 9.0, 2.0)
        val tomorrow = day(1, 8.0, 1.0).copy(sunrise = Instant.parse("2026-11-13T06:43:00Z"))
        // 15:20: сегодняшний восход прошёл, ближайший закат в 15:36.
        assertEquals(SunEvent(false, Instant.parse("2026-11-12T15:36:00Z")), WidgetModels.nextSunEvent(today, tomorrow, now))
        // После заката ближайший восход завтра.
        assertEquals(SunEvent(true, Instant.parse("2026-11-13T06:43:00Z")), WidgetModels.nextSunEvent(today, tomorrow, Instant.parse("2026-11-12T18:00:00Z")))
        // Утром до восхода ближайший сегодняшний восход.
        assertEquals(SunEvent(true, Instant.parse("2026-11-12T06:41:00Z")), WidgetModels.nextSunEvent(today, tomorrow, Instant.parse("2026-11-12T05:00:00Z")))
        // Полярная ночь: времён нет.
        assertNull(WidgetModels.nextSunEvent(today.copy(sunrise = null, sunset = null), null, now))
    }

    @Test
    fun drizzleDayIsMarkedOnlyForARainDayWithTheDrizzleFlag() {
        val plain = WidgetModels.of(place, forecast(listOf(day(0, 9.0, 3.0))), now)
        val drizzly = day(0, 9.0, 3.0).copy(condition = Condition.Rain, drizzle = true)
        val withDrizzle = WidgetModels.of(place, forecast(listOf(drizzly)), now)
        val cloudyFlag = WidgetModels.of(place, forecast(listOf(day(0, 9.0, 3.0).copy(drizzle = true))), now)
        assertEquals(false, plain.dayDrizzle)
        assertEquals(true, withDrizzle.dayDrizzle)
        assertEquals(false, cloudyFlag.dayDrizzle)
    }

    @Test
    fun rainChanceTakenFromToday() {
        val days = listOf(day(0, 9.0, 2.0).copy(precipitationProbability = 60), day(1, 8.0, 1.0))
        assertEquals(60, WidgetModels.of(place, forecast(days), now).precipitationChance)
    }

    @Test
    fun widgetShowsWhatTheStationSeesOnlyForItsOwnPlace() {
        val dry = forecast(listOf(day(0, 9.0, 3.0)))
        val rain = StationNow(now.minusSeconds(600), weather = Reading(StationWeather.Rain, 5_000.0, null))
        val seen = Observation(place.latitude, place.longitude, now, rain, null)
        assertTrue(WidgetModels.ofStored(place, dry, now, seen)!!.drizzle)
        assertFalse(WidgetModels.ofStored(place, dry, now, seen.copy(latitude = place.latitude + 0.2))!!.drizzle)
    }
}
