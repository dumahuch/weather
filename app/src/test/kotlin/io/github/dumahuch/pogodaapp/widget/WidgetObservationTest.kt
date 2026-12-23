package io.github.dumahuch.pogodaapp.widget

import io.github.dumahuch.pogodaapp.data.StationNow
import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.CurrentWeather
import io.github.dumahuch.pogodaapp.weather.DayForecast
import io.github.dumahuch.pogodaapp.weather.DayRange
import io.github.dumahuch.pogodaapp.weather.Forecast
import io.github.dumahuch.pogodaapp.weather.HourPoint
import io.github.dumahuch.pogodaapp.weather.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class WidgetObservationTest {
    private val now = Instant.parse("2026-12-23T09:20:00Z")
    private val place = Place(52.37, 9.73, "Ганновер")

    private fun model(condition: Condition, drizzle: Boolean = false): WidgetModel {
        val start = Instant.parse("2026-12-23T00:00:00Z")
        val forecast = Forecast(
            zone = ZoneOffset.UTC,
            current = CurrentWeather(now.minusSeconds(300), 4.0, 1.0, condition, isDay = true, drizzle = drizzle),
            today = DayRange(5.0, 1.0),
            hours = (0 until 48).map { HourPoint(start.plusSeconds(it * 3600L), 4.0, condition, isDay = true, precipitationMm = 0.0) },
            days = listOf(
                DayForecast(
                    date = LocalDate.of(2026, 12, 23),
                    condition = condition,
                    max = 5.0,
                    min = 1.0,
                    precipitationMm = 0.0,
                    precipitationProbability = null,
                    windMaxKmh = 10.0,
                    gustMaxKmh = 20.0,
                    uvMax = 1.0,
                    sunrise = null,
                    sunset = null,
                ),
            ),
        )
        return WidgetModels.of(place, forecast, now)
    }

    private fun record(
        cover: Double? = 100.0,
        at: Instant = now.minusSeconds(1_200),
        distanceM: Double? = 8_000.0,
        rain10: Double? = 0.0,
        rain60: Double? = 0.0,
        latitude: Double = place.latitude,
    ) = WidgetObservation.encode(
        StationNow(coverPercent = cover, windKmh = null, at = at, distanceM = distanceM, rain10Mm = rain10, rain60Mm = rain60),
        latitude,
        place.longitude,
    )

    @Test
    fun stationCloudsChangeTheDryWordAsOnHome() {
        val overcast = WidgetObservation.apply(model(Condition.Clear), record(cover = 100.0))
        assertEquals(Condition.Cloudy, overcast.condition)
        assertEquals(100.0, overcast.cloudCoverPercent!!, 0.0)
        assertEquals(Condition.Clear, WidgetObservation.apply(model(Condition.Cloudy), record(cover = 10.0)).condition)
        // Без осадкомера и без расстояния (пустые поля записи) облачность всё равно работает.
        val bare = record(cover = 100.0, distanceM = null, rain10 = null, rain60 = null)
        assertEquals(Condition.Cloudy, WidgetObservation.apply(model(Condition.Clear), bare).condition)
    }

    @Test
    fun wetGaugeMakesDrizzleAndForecastRainStays() {
        val wet = WidgetObservation.apply(model(Condition.Cloudy), record(rain10 = 0.03, rain60 = 0.1))
        assertEquals(Condition.Rain, wet.condition)
        assertTrue(wet.drizzle)
        assertEquals(Condition.Rain, WidgetObservation.apply(model(Condition.Rain), record(cover = 10.0)).condition)
    }

    @Test
    fun oldDistantForeignOrBrokenRecordIsIgnored() {
        val forecast = model(Condition.Clear)
        assertEquals(forecast, WidgetObservation.apply(forecast, record(at = now.minusSeconds(101 * 60L))))
        assertEquals(forecast, WidgetObservation.apply(forecast, record(distanceM = 31_000.0)))
        assertEquals(forecast, WidgetObservation.apply(forecast, record(latitude = place.latitude + 0.2)))
        assertEquals(forecast, WidgetObservation.apply(forecast, null))
        assertEquals(forecast, WidgetObservation.apply(forecast, "1|2"))
    }
}
