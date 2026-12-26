package io.github.dumahuch.pogodaapp.data

import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.FeelsLike
import io.github.dumahuch.pogodaapp.weather.Forecast
import io.github.dumahuch.pogodaapp.weather.ForecastException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class OpenMeteoParserTest {

    private fun fixture(name: String): String {
        val url = checkNotNull(javaClass.classLoader?.getResource("open-meteo/$name")) { "нет файла $name" }
        return url.readText(Charsets.UTF_8)
    }

    /** Короткий ответ на четыре часа: 0:00, 1:00, 2:00, 3:00 по Гринвичу. */
    private fun small(
        precipitation: String = "[9.0,0.4,0.0,2.5]",
        times: String = "[0,3600,7200,10800]",
        zone: String = "UTC",
        extra: String = "",
    ) = """{"timezone":"$zone","current":{"time":3600,"temperature_2m":1.0,"apparent_temperature":0.5,"weather_code":3,"is_day":1},""" +
        """"hourly":{"time":$times,"temperature_2m":[1.0,2.0,3.0,4.0],"weather_code":[0,3,61,95],"is_day":[1,1,0,0],"precipitation":$precipitation},""" +
        """"daily":{"temperature_2m_max":[4.0],"temperature_2m_min":[1.0]}$extra}"""

    @Test
    fun hannoverCurrentWeather() {
        val forecast = OpenMeteoParser.parse(fixture("hannover.json"))
        assertEquals(ZoneId.of("Europe/Berlin"), forecast.zone)
        assertEquals(Instant.ofEpochSecond(1793186100), forecast.current.time)
        assertEquals(12.7, forecast.current.temperature, 0.0)
        assertEquals("ветра в старом ответе нет", 12.7, forecast.current.feelsLike, 0.0)
        assertEquals(Condition.Clear, forecast.current.condition)
        assertTrue(forecast.current.isDay)
    }

    @Test
    fun cloudCoverIsReadFromCurrentAndHourlyAndMissingStaysEmpty() {
        val json = small()
            .replace("\"is_day\":1},", "\"is_day\":1,\"cloud_cover\":72},")
            .replace("\"precipitation\":[9.0,0.4,0.0,2.5]", "\"precipitation\":[9.0,0.4,0.0,2.5],\"cloud_cover\":[100,55.4,null,0]")
        val with = OpenMeteoParser.parse(json)
        assertEquals(72, with.current.cloudCover)
        assertEquals(listOf<Int?>(100, 55, null), with.hours.map { it.cloudCover })
        val without = OpenMeteoParser.parse(small())
        assertEquals(null, without.current.cloudCover)
        assertTrue(without.hours.all { it.cloudCover == null })
    }

    @Test
    fun hannoverTodayRange() {
        val forecast = OpenMeteoParser.parse(fixture("hannover.json"))
        assertEquals(13.5, forecast.today.max, 0.0)
        assertEquals(8.3, forecast.today.min, 0.0)
    }

    @Test
    fun hannoverGivesFortyEightHours() {
        // В ответе 49 записей: последняя нужна только для осадков 48-го часа и в ленту не попадает.
        val forecast = OpenMeteoParser.parse(fixture("hannover.json"))
        assertEquals(48, forecast.hours.size)
        val first = forecast.hours.first()
        assertEquals(Instant.ofEpochSecond(1793185200), first.time)
        assertEquals(12.5, first.temperature, 0.0)
        assertEquals(Condition.Clear, first.condition)
        assertEquals(Condition.Partly, forecast.hours[2].condition)
        assertTrue(forecast.hours[4].isDay)
        assertFalse(forecast.hours[5].isDay)
        assertEquals(Instant.ofEpochSecond(1793185200L + 47 * 3600), forecast.hours.last().time)
    }

    @Test
    fun sydneyIsNightInSouthernZone() {
        val forecast = OpenMeteoParser.parse(fixture("sydney.json"))
        assertEquals(ZoneId.of("Australia/Sydney"), forecast.zone)
        assertFalse(forecast.current.isDay)
        assertEquals(Condition.Clear, forecast.current.condition)
        assertEquals(24.0, forecast.today.max, 0.0)
    }

    @Test
    fun precipitationOfAnHourComesFromTheNextRecord() {
        // В ответе осадки записаны за час, который закончился в указанное время.
        // Точка 0:00 описывает час 0:00–1:00, поэтому берёт значение записи 1:00.
        val forecast = OpenMeteoParser.parse(small())
        assertEquals(listOf(0.4, 0.0, 2.5), forecast.hours.map { it.precipitationMm })
    }

    @Test
    fun drizzleCodesAreMarkedOnHours() {
        val json = small().replace("\"weather_code\":[0,3,61,95]", "\"weather_code\":[51,57,61,3]")
        val hours = OpenMeteoParser.parse(json).hours
        // Код осадков в записи про прошедший час: дождь записи 2:00 (61) это час 1:00–2:00, а час 2:00–3:00 уже сухой.
        assertEquals(listOf(true, false, false), hours.map { it.drizzle })
        assertEquals(listOf(Condition.Rain, Condition.Rain, Condition.Cloudy), hours.map { it.condition })
    }

    @Test
    fun drizzleCodesAreMarkedOnDays() {
        val json = fixture("hannover-15d.json").replace(
            "\"weather_code\":[1,61,3,2,0,3,71,45,61,80,3,2,0,3,61]",
            "\"weather_code\":[53,61,3,2,0,3,71,45,61,80,3,2,0,56,61]",
        )
        val days = OpenMeteoParser.parse(json).days
        assertEquals(listOf(0, 13), days.indices.filter { days[it].drizzle })
        assertEquals(Condition.Rain, days[0].condition)
        assertTrue(days[0].isDrizzle)
        assertFalse(days[1].isDrizzle)
    }

    @Test
    fun snowfallOfAnHourComesFromTheNextRecordAndStaysZeroInOldAnswers() {
        // Снег, как и осадки, относится к прошедшему часу; покров берётся на начало часа без сдвига.
        val json = small().replace(
            "\"precipitation\":[9.0,0.4,0.0,2.5]",
            "\"precipitation\":[9.0,0.4,0.0,2.5],\"snowfall\":[5.0,0.7,null,1.75],\"snow_depth\":[0.1,0.02,null,0.0]",
        )
        val hours = OpenMeteoParser.parse(json).hours
        assertEquals(listOf(0.7, 0.0, 1.75), hours.map { it.snowfallCm })
        assertEquals(listOf<Double?>(0.1, 0.02, null), hours.map { it.snowDepthM })
        assertTrue(OpenMeteoParser.parse(small()).hours.all { it.snowfallCm == 0.0 && it.snowDepthM == null })
    }

    @Test
    fun precipitationProbabilityOfAnHourComesFromTheNextRecordAndStaysEmptyInOldAnswers() {
        // Вероятность, как и осадки, относится к прошедшему часу: точка 0:00 берёт запись 1:00.
        val json = small().replace(
            "\"precipitation\":[9.0,0.4,0.0,2.5]",
            "\"precipitation\":[9.0,0.4,0.0,2.5],\"precipitation_probability\":[90,35.4,null,100]",
        )
        assertEquals(listOf<Int?>(35, null, 100), OpenMeteoParser.parse(json).hours.map { it.precipitationProbability })
        assertTrue(OpenMeteoParser.parse(small()).hours.all { it.precipitationProbability == null })
    }

    @Test
    fun lastRecordIsOnlyUsedForPrecipitation() {
        val forecast = OpenMeteoParser.parse(small())
        assertEquals(3, forecast.hours.size)
        assertEquals(listOf(0L, 3600L, 7200L), forecast.hours.map { it.time.epochSecond })
        // Облака на начало часа, дождь и гроза из записи конца часа, как и их миллиметры.
        assertEquals(listOf(Condition.Clear, Condition.Rain, Condition.Storm), forecast.hours.map { it.condition })
    }

    @Test
    fun missingPrecipitationCountsAsZero() {
        val forecast = OpenMeteoParser.parse(small(precipitation = "[0.0,null,1.0,null]"))
        assertEquals(listOf(0.0, 1.0, 0.0), forecast.hours.map { it.precipitationMm })
    }

    @Test
    fun serviceErrorBecomesForecastExceptionWithReason() {
        val error = assertThrows(ForecastException::class.java) { OpenMeteoParser.parse(fixture("error-400.json")) }
        assertTrue(error.message.orEmpty(), error.message.orEmpty().contains("Latitude must be in range"))
    }

    @Test
    fun brokenJsonBecomesForecastException() {
        assertThrows(ForecastException::class.java) { OpenMeteoParser.parse("это не JSON") }
        assertThrows(ForecastException::class.java) { OpenMeteoParser.parse("") }
        assertThrows(ForecastException::class.java) { OpenMeteoParser.parse("{\"timezone\":\"UTC\"") }
    }

    @Test
    fun missingBlocksBecomeForecastException() {
        assertThrows(ForecastException::class.java) { OpenMeteoParser.parse("{}") }
        assertThrows(ForecastException::class.java) {
            OpenMeteoParser.parse(small().replace("\"current\"", "\"other\""))
        }
        assertThrows(ForecastException::class.java) {
            OpenMeteoParser.parse(small().replace("\"daily\"", "\"other\""))
        }
    }

    @Test
    fun unknownTimeZoneBecomesForecastException() {
        assertThrows(ForecastException::class.java) { OpenMeteoParser.parse(small(zone = "Mars/Olympus")) }
    }

    @Test
    fun tooFewHoursBecomeForecastException() {
        assertThrows(ForecastException::class.java) {
            OpenMeteoParser.parse(small(times = "[0]", precipitation = "[0.0]"))
        }
    }

    @Test
    fun arraysOfDifferentLengthBecomeForecastException() {
        assertThrows(ForecastException::class.java) { OpenMeteoParser.parse(small(precipitation = "[0.0,1.0]")) }
    }

    @Test
    fun oldFormatWithoutDailyFieldsGivesNoDays() {
        val forecast = OpenMeteoParser.parse(fixture("hannover.json"))
        assertTrue(forecast.days.isEmpty())
    }

    @Test
    fun fifteenDayFixtureGivesFourteenDays() {
        val forecast = OpenMeteoParser.parse(fixture("hannover-15d.json"))
        assertEquals(Forecast.DAYS_SHOWN, forecast.days.size)
        // Часы: 15 суток по 24 часа, последняя запись нужна только для осадков и в ленту не идёт.
        assertEquals(15 * 24 - 1, forecast.hours.size)
        val first = forecast.days.first()
        assertEquals(LocalDate.of(2026, 10, 28), first.date)
        assertEquals(Condition.Clear, first.condition)
        assertEquals(13.5, first.max, 0.0)
        assertEquals(8.3, first.min, 0.0)
        assertEquals(5, first.precipitationProbability)
        assertEquals(31.0, first.gustMaxKmh, 0.0)
        assertEquals(
            Instant.parse("2026-10-28T06:11:00Z"),
            first.sunrise,
        )
        assertEquals(Instant.parse("2026-10-28T15:49:00Z"), first.sunset)
    }

    @Test
    fun daysAreConsecutive() {
        val days = OpenMeteoParser.parse(fixture("hannover-15d.json")).days
        for (i in 1 until days.size) {
            assertEquals(days[i - 1].date.plusDays(1), days[i].date)
        }
    }

    @Test
    fun missingProbabilityStaysEmpty() {
        val days = OpenMeteoParser.parse(fixture("hannover-15d.json")).days
        assertEquals(null, days.last().precipitationProbability)
        assertEquals(85, days[1].precipitationProbability)
    }

    @Test
    fun dayPrecipitationMatchesHourlyOnes() {
        val forecast = OpenMeteoParser.parse(fixture("hannover-15d.json"))
        val day = forecast.days[1]
        assertEquals(day.precipitationMm, forecast.hoursOf(day.date).sumOf { it.precipitationMm }, 0.05)
    }

    @Test
    fun sunTimesInIsoFormAreReadInThePlaceZone() {
        val json = small(
            extra = "",
        ).replace(
            """"daily":{"temperature_2m_max":[4.0],"temperature_2m_min":[1.0]}""",
            """"daily":{"time":[0],"weather_code":[3],"temperature_2m_max":[4.0],"temperature_2m_min":[1.0],""" +
                """"sunrise":["1970-01-01T07:20"],"sunset":[null]}""",
        ).replace(""""timezone":"UTC"""", """"timezone":"Europe/Berlin"""")
        val day = OpenMeteoParser.parse(json).days.single()
        assertEquals(Instant.parse("1970-01-01T06:20:00Z"), day.sunrise)
        assertEquals(null, day.sunset)
        assertEquals(0.0, day.windMaxKmh, 0.0)
        assertEquals(0.0, day.precipitationMm, 0.0)
    }

    @Test
    fun daysStopAtTheFirstDayWithoutTemperature() {
        val json = small().replace(
            """"daily":{"temperature_2m_max":[4.0],"temperature_2m_min":[1.0]}""",
            """"daily":{"time":[0,86400,172800],"weather_code":[3,3,3],""" +
                """"temperature_2m_max":[4.0,null,5.0],"temperature_2m_min":[1.0,0.0,1.0]}""",
        )
        assertEquals(1, OpenMeteoParser.parse(json).days.size)
    }

    @Test
    fun hourDetailsAreReadFromTheFifteenDayAnswer() {
        val forecast = OpenMeteoParser.parse(fixture("hannover-15d.json"))
        assertEquals(360, forecast.hourDetails.size)
        val first = forecast.hourDetails.first()
        assertEquals(Instant.ofEpochSecond(1793142000), first.time)
        assertEquals(1016.0, first.pressureHpa!!, 0.0)
        assertTrue(first.humidity!! in 1..100)
        assertEquals(24140.0, first.visibilityM!!, 0.0)
        assertTrue(first.windKmh!! > 0.0 && first.gustKmh!! > first.windKmh)
        assertTrue(first.windDirection!! in 0..359)
        assertEquals(0.0, first.uvIndex!!, 0.0)
    }

    @Test
    fun detailsAtPicksTheHourThatContainsNow() {
        val forecast = OpenMeteoParser.parse(fixture("hannover-15d.json"))
        // 13:40 по Берлину 28 октября 2026 (UTC+1) = 12:40 по Гринвичу
        val details = forecast.detailsAt(Instant.parse("2026-10-28T12:40:00Z"))!!
        assertEquals(Instant.parse("2026-10-28T12:00:00Z"), details.time)
        // до начала данных берётся первый час
        assertEquals(Instant.parse("2026-10-27T23:00:00Z"), forecast.detailsAt(Instant.parse("2026-10-20T00:00:00Z"))!!.time)
    }

    @Test
    fun oldAnswerWithoutDetailsGivesAnEmptyList() {
        val forecast = OpenMeteoParser.parse(fixture("hannover.json"))
        assertTrue(forecast.hourDetails.isEmpty())
        assertEquals(null, forecast.detailsAt(Instant.parse("2026-10-28T12:40:00Z")))
    }

    @Test
    fun missingValuesInOneHourStayEmpty() {
        val json = small(extra = "").replace(
            """"precipitation":[9.0,0.4,0.0,2.5]""",
            """"precipitation":[9.0,0.4,0.0,2.5],"pressure_msl":[1010,null,1012,1013],"relative_humidity_2m":[50,60,70,80]""",
        )
        val details = OpenMeteoParser.parse(json).hourDetails
        assertEquals(4, details.size)
        assertEquals(null, details[1].pressureHpa)
        assertEquals(1012.0, details[2].pressureHpa!!, 0.0)
        assertEquals(60, details[1].humidity)
        assertEquals(null, details[1].windKmh)
    }
    @Test
    fun feelsLikeIsCountedFromWindAndDewPointIsRead() {
        val json = small(extra = "").replace(
            """"precipitation":[9.0,0.4,0.0,2.5]""",
            """"precipitation":[9.0,0.4,0.0,2.5],"relative_humidity_2m":[50,60,70,80],"wind_speed_10m":[20.0,null,0.0,5.0],""" +
                """"dew_point_2m":[4.0,5.0,null,6.5]""",
        )
        val details = OpenMeteoParser.parse(json).hourDetails
        assertEquals(FeelsLike.of(1.0, 20.0, 50.0), details[0].feelsLikeC!!, 0.0)
        assertTrue(details[0].feelsLikeC!! < -3.0)
        assertEquals("без ветра сама температура", 2.0, details[1].feelsLikeC!!, 0.0)
        assertEquals(5.0, details[1].dewPointC!!, 0.0)
        assertEquals(null, details[2].dewPointC)
    }

    @Test
    fun gustsAndUvOfAnHourComeFromTheNextRecord() {
        val json = small(extra = "").replace(
            """"precipitation":[9.0,0.4,0.0,2.5]""",
            """"precipitation":[9.0,0.4,0.0,2.5],"wind_gusts_10m":[10.0,20.0,30.0,40.0],"uv_index":[0.0,1.0,2.0,3.0],"wind_speed_10m":[1.0,2.0,3.0,4.0]""",
        )
        val details = OpenMeteoParser.parse(json).hourDetails
        assertEquals(listOf<Double?>(20.0, 30.0, 40.0, null), details.map { it.gustKmh })
        assertEquals(listOf<Double?>(1.0, 2.0, 3.0, null), details.map { it.uvIndex })
        assertEquals("ветер на начало часа", listOf<Double?>(1.0, 2.0, 3.0, 4.0), details.map { it.windKmh })
    }

    @Test
    fun currentRainIsPerHourAndElevationIsRead() {
        val json = small(extra = ",\"elevation\":56.0").replace(
            "\"is_day\":1}",
            "\"is_day\":1,\"interval\":900,\"precipitation\":0.3,\"relative_humidity_2m\":81,\"wind_speed_10m\":15.0}",
        )
        val forecast = OpenMeteoParser.parse(json)
        assertEquals("0,3 мм за 15 минут", 1.2, forecast.current.precipitationMm!!, 1e-9)
        assertEquals(FeelsLike.of(1.0, 15.0, 81.0), forecast.current.feelsLike, 0.0)
        assertEquals(56.0, forecast.elevationM!!, 0.0)
        assertEquals(null, OpenMeteoParser.parse(small()).elevationM)
        assertEquals(null, OpenMeteoParser.parse(small()).current.precipitationMm)
    }

    @Test
    fun cloudLayersAreReadAsPercentAndStayEmptyInOldAnswers() {
        val old = OpenMeteoParser.parse(fixture("hannover-15d.json")).hourDetails
        assertEquals(null, old.first().cloudLowPercent)

        val json = small(extra = "").replace(
            """"precipitation":[9.0,0.4,0.0,2.5]""",
            """"precipitation":[9.0,0.4,0.0,2.5],"relative_humidity_2m":[50,60,70,80],""" +
                """"cloud_cover_low":[80,null,0,104],"cloud_cover_mid":[10.4,20,30,40],"cloud_cover_high":[0,0,99.6,5]""",
        )
        val details = OpenMeteoParser.parse(json).hourDetails
        assertEquals(80, details[0].cloudLowPercent)
        assertEquals(null, details[1].cloudLowPercent)
        assertEquals(100, details[3].cloudLowPercent)
        assertEquals(10, details[0].cloudMidPercent)
        assertEquals(100, details[2].cloudHighPercent)
    }
}
