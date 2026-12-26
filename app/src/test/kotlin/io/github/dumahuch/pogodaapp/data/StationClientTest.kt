package io.github.dumahuch.pogodaapp.data

import io.github.dumahuch.pogodaapp.weather.StationWeather
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

/**
 * Адрес запроса и разбор ответа Bright Sky `/current_weather`. Образец это живой ответ для Ганновера 26.12.2026,
 * изменены только дождь и видимость.
 */
class StationClientTest {

    private fun answer(
        cover: String = "100",
        condition: String = "\"rain\"",
        stamp: String = "\"2026-12-26T15:30:00+00:00\"",
        visibility: String = "6520",
        rain10: String = "0.0",
        rain60: String = "0.05",
    ) = """
        {"weather":{"source_id":9721,"timestamp":$stamp,"cloud_cover":$cover,"condition":$condition,"dew_point":281.59,
          "precipitation_10":$rain10,"precipitation_60":$rain60,"pressure_msl":102160,"relative_humidity":87,"visibility":$visibility,
          "wind_speed_10":5.4,"temperature":283.65,"icon":"cloudy",
          "fallback_source_ids":{"temperature":135804,"pressure_msl":135804,"visibility":135804,"cloud_cover":135804,"condition":135804,"relative_humidity":135804}},
         "sources":[{"id":9721,"station_name":"Hannover-Herrenhause","distance":5433.0,"height":50.0,"observation_type":"synop"},
                    {"id":135804,"station_name":"Hannover","distance":11088.0,"height":55.2,"observation_type":"synop"}]}
    """.trimIndent()

    @Test
    fun urlAsksForTheNearestStationInSiUnits() {
        assertEquals(
            "https://api.brightsky.dev/current_weather?lat=52.375&lon=9.739&max_dist=30000&units=si&tz=UTC",
            BrightSkyStationClient().buildUrl(52.3746, 9.7386),
        )
    }

    @Test
    fun everyReadingKeepsTheStationItCameFrom() {
        val now = checkNotNull(StationParser.parse(answer()))
        assertEquals(Instant.parse("2026-12-26T15:30:00Z"), now.at)
        assertEquals("Hannover", now.name)
        assertEquals("кельвины в градусы", 10.5, now.temperatureC!!.value, 1e-9)
        assertEquals("температура от второй станции", 11_088.0, now.temperatureC.distanceM!!, 0.0)
        assertEquals(55.2, now.temperatureC.heightM!!, 0.0)
        assertEquals("осадкомер от первой", 5_433.0, now.rain10Mm!!.distanceM!!, 0.0)
        assertEquals("паскали в гектопаскали", 1021.6, now.pressureHpa!!.value, 1e-9)
        assertEquals(87.0, now.humidity!!.value, 0.0)
        assertEquals(100.0, now.coverPercent!!.value, 0.0)
        assertEquals(6_520.0, now.visibilityM!!.value, 0.0)
        assertEquals(0.05, now.rain60Mm!!.value, 0.0)
        assertEquals(StationWeather.Rain, now.weather!!.value)
        assertFalse(now.airport)
    }

    @Test
    fun missingValuesStayEmptyAndBrokenAnswersGiveNull() {
        val empty = StationParser.parse(answer(cover = "null", condition = "null", visibility = "null", rain10 = "null", rain60 = "-1.0"))!!
        assertNull(empty.rain10Mm)
        assertNull("отрицательное значение это сбой", empty.rain60Mm)
        assertNull(empty.coverPercent)
        assertNull(empty.visibilityM)
        assertNull(empty.weather)
        assertNull("новое слово сервиса", StationParser.parse(answer(condition = "\"plague\""))!!.weather)
        assertNull(StationParser.parse(answer(stamp = "null")))
        assertNull(StationParser.parse("{\"weather\":"))
        assertNull(StationParser.parse("{}"))
        assertEquals(100.0, StationParser.parse(answer(cover = "130"))!!.coverPercent!!.value, 1e-9)
    }
}
