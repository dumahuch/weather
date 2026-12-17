package io.github.dumahuch.pogodaapp.layout

import io.github.dumahuch.pogodaapp.home.HomeUiState
import io.github.dumahuch.pogodaapp.weather.AirQuality
import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.CurrentWeather
import io.github.dumahuch.pogodaapp.weather.DayForecast
import io.github.dumahuch.pogodaapp.weather.DayRange
import io.github.dumahuch.pogodaapp.weather.Forecast
import io.github.dumahuch.pogodaapp.weather.HourDetails
import io.github.dumahuch.pogodaapp.weather.HourPoint
import io.github.dumahuch.pogodaapp.weather.Place
import io.github.dumahuch.pogodaapp.weather.PollenForecast
import io.github.dumahuch.pogodaapp.weather.PollenKind
import io.github.dumahuch.pogodaapp.weather.PollenLevel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Готовые данные для проверки вёрстки: полный прогноз, воздух и пыльца сразу трёх видов (самая высокая плитка). */
object LayoutFixtures {
    private val zone: ZoneId = ZoneId.of("Europe/Berlin")

    fun content(): HomeUiState.Content {
        val now = Instant.now()
        val start = now.truncatedTo(ChronoUnit.HOURS)
        val today = LocalDate.now(zone)
        val hours = (0 until 48).map { i ->
            HourPoint(start.plus(i.toLong(), ChronoUnit.HOURS), 8.0 + i % 5, Condition.Partly, true, 0.0)
        }
        val details = (0 until 48).map { i ->
            HourDetails(
                time = start.plus(i.toLong(), ChronoUnit.HOURS),
                humidity = 70,
                pressureHpa = 1013.0 - i * 0.2,
                visibilityM = 18000.0,
                windKmh = 14.0,
                windDirection = 250,
                gustKmh = 28.0,
                uvIndex = 3.0,
                feelsLikeC = 6.0,
                dewPointC = 3.0,
            )
        }
        val days = (0 until 7).map { d ->
            val date = today.plusDays(d.toLong())
            DayForecast(
                date, Condition.Partly, 10.0, 3.0, 0.0, 10, 20.0, 40.0, 3.0,
                date.atTime(8, 0).atZone(zone).toInstant(), date.atTime(16, 30).atZone(zone).toInstant(),
            )
        }
        val forecast = Forecast(zone, CurrentWeather(start, 8.0, 6.0, Condition.Partly, true), DayRange(10.0, 3.0), hours, days, details)
        val levels = listOf(PollenLevel(4), PollenLevel(3), PollenLevel(2))
        val pollen = PollenForecast(
            regionKey = 20,
            issued = today,
            levels = mapOf(PollenKind.Hazel to levels, PollenKind.Birch to levels, PollenKind.Grass to levels),
        )
        return HomeUiState.Content(
            place = Place(52.37, 9.73, "Hannover"),
            forecast = forecast,
            strip = forecast.strip(now),
            offline = false,
            staleHours = 0,
            airQuality = AirQuality(2),
            pollen = pollen,
        )
    }
}
