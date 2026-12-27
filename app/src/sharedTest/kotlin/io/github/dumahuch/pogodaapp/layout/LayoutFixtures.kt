package io.github.dumahuch.pogodaapp.layout

import io.github.dumahuch.pogodaapp.home.HomeUiState
import io.github.dumahuch.pogodaapp.weather.AirHour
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

    /** Время проверки вёрстки: задано, чтобы итог не зависел от часа запуска; два знака в часах самые широкие. */
    val NOON: Instant = Instant.parse("2026-12-23T11:40:00Z")
    val EVENING: Instant = Instant.parse("2026-12-23T21:40:00Z")

    /**
     * Две недели для «Прогноза» и страницы дня с самыми длинными текстами: осадки отрезком и отдельным днём с
     * сегодняшнего, заметно мокрый день, морозные ночи и сильные порывы.
     */
    fun twoWeeks(): HomeUiState.Content {
        val content = content()
        val first = content.forecast.days.first()
        val wet = setOf(0, 1, 2, 4, 8, 9, 10, 11, 12)
        val days = (0 until 14).map { d ->
            first.copy(
                date = first.date.plusDays(d.toLong()),
                condition = if (d in wet) Condition.Snow else Condition.Cloudy,
                max = 11.0 - d * 2,
                min = -18.0 + d % 3,
                precipitationMm = if (d == 1) 28.6 else if (d in wet) 2.4 else 0.0,
                precipitationProbability = if (d in wet) 90 else 10,
                windMaxKmh = 112.0,
                gustMaxKmh = 148.0,
            )
        }
        return content.copy(forecast = content.forecast.copy(days = days))
    }

    /** Лента, где через час начинается дождь и кончается снегом; у всех часов самые широкие значения панели. */
    fun rainyHours(): HomeUiState.Content {
        val content = content()
        val amounts = listOf(0.0, 0.0, 0.03, 0.3, 12.4, 10.6, 2.0)
        val strip = content.strip.mapIndexed { i, hour ->
            val mm = amounts.getOrElse(i) { 0.0 }
            hour.copy(
                temperature = -12.0 - i % 3,
                condition = if (i == 6) Condition.Snow else if (mm > 0) Condition.Rain else Condition.Partly,
                precipitationMm = mm,
                precipitationProbability = 100,
                snowfallCm = if (i == 6) 1.4 else 0.0,
            )
        }
        val details = content.forecast.hourDetails.map {
            it.copy(humidity = 100, windKmh = 88.0, gustKmh = 118.0, windDirection = 315, feelsLikeC = -21.0, dewPointC = -14.0)
        }
        return content.copy(strip = strip, forecast = content.forecast.copy(hourDetails = details))
    }

    /**
     * Неделя для страниц подробностей: у давления дни с быстрым падением, ровный и с ростом (самые длинные слова),
     * воздух по часам на пять дней со всеми веществами, УФ с защитой, дожди с суммой и вероятностью. Место вне
     * Германии: карточка радара не ходит в сеть.
     */
    fun pages(now: Instant = NOON): HomeUiState.Content {
        val content = content(now)
        val today = LocalDate.ofInstant(now, zone)
        val start = today.atStartOfDay(zone).toInstant()
        val hours = (0 until 168).map { i ->
            val wet = i % 24 in 9..14
            HourPoint(
                start.plus(i.toLong(), ChronoUnit.HOURS), 8.0 + i % 5, if (wet) Condition.Rain else Condition.Partly, true,
                if (wet) 2.4 else 0.0, precipitationProbability = 100,
            )
        }
        val details = (0 until 168).map { i ->
            // Перемена за сутки: −12, 0, +6, −4 гПа по кругу.
            val perHour = listOf(-12.0, 0.0, 6.0, -4.0)[(i / 24) % 4] / 23.0
            HourDetails(
                time = start.plus(i.toLong(), ChronoUnit.HOURS),
                humidity = 100,
                pressureHpa = 1013.0 + perHour * (i % 24),
                visibilityM = 24000.0,
                windKmh = 88.0,
                windDirection = 250,
                gustKmh = 118.0,
                uvIndex = if (i % 24 in 9..16) 11.0 else 0.0,
                feelsLikeC = -12.0,
                dewPointC = 18.0,
            )
        }
        val air = (0 until 120).map { i ->
            AirHour(start.plus(i.toLong(), ChronoUnit.HOURS), 112, 88.0, 188.0, 188.0, 188.0, 188.0)
        }
        return content.copy(
            place = Place(48.85, 2.35, "Paris"),
            forecast = content.forecast.copy(hours = hours, hourDetails = details, days = twoWeeks().forecast.days),
            airQuality = AirQuality(112, air),
        )
    }

    fun content(now: Instant = NOON): HomeUiState.Content {
        val start = now.truncatedTo(ChronoUnit.HOURS)
        val today = LocalDate.ofInstant(now, zone)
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
