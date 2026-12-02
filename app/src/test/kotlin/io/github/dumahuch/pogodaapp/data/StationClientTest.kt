package io.github.dumahuch.pogodaapp.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

/**
 * Адрес запроса и разбор ответа Bright Sky `/current_weather`. Образец составлен по описанию сервиса
 * (https://api.brightsky.dev/openapi.json): поля и их виды как там, числа придуманы (сеть к сервису из среды разработки закрыта).
 */
class StationClientTest {

    private fun answer(cover: String = "88", wind: String = "5.0", stamp: String = "\"2026-12-02T09:30:00+00:00\"", visibility: String = "350") = """
        {"weather":{"source_id":1234,"timestamp":$stamp,"cloud_cover":$cover,"condition":"dry","wind_speed_10":$wind,"visibility":$visibility,
          "precipitation_10":0.0,"temperature":5.1,"icon":"cloudy"},
         "sources":[{"id":99,"distance":40000.0,"observation_type":"synop"},
                    {"id":1234,"dwd_station_id":"02014","station_name":"Hannover","distance":6300.5,"observation_type":"synop"}]}
    """.trimIndent()

    @Test
    fun urlAsksForTheNearestStationInSiUnits() {
        assertEquals(
            "https://api.brightsky.dev/current_weather?lat=52.375&lon=9.739&max_dist=30000&units=si&tz=UTC",
            BrightSkyStationClient().buildUrl(52.3746, 9.7386),
        )
    }

    @Test
    fun readsCoverWindTimeAndTheDistanceOfTheMainStation() {
        val now = StationParser.parse(answer())
        assertNotNull(now)
        now!!
        assertEquals(88.0, now.coverPercent!!, 1e-9)
        assertEquals("м/с в км/ч", 18.0, now.windKmh!!, 1e-9)
        assertEquals(Instant.parse("2026-12-02T09:30:00Z"), now.at)
        assertEquals(6300.5, now.distanceM!!, 1e-9)
        assertEquals("видимость в метрах", 350.0, now.visibilityM!!, 1e-9)
    }

    @Test
    fun missingValuesStayEmptyAndBrokenAnswersGiveNull() {
        val empty = StationParser.parse(answer(cover = "null", wind = "null", visibility = "null"))!!
        assertNull(empty.coverPercent)
        assertNull(empty.visibilityM)
        assertNull(empty.windKmh)
        assertNull(StationParser.parse(answer(stamp = "null")))
        assertNull(StationParser.parse("{\"weather\":"))
        assertNull(StationParser.parse("{}"))
        assertEquals(100.0, StationParser.parse(answer(cover = "130"))!!.coverPercent!!, 1e-9)
    }
}
