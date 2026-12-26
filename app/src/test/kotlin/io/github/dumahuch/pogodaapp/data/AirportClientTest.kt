package io.github.dumahuch.pogodaapp.data

import io.github.dumahuch.pogodaapp.weather.StationWeather
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Сводки аэропортов: образец по живым ответам 26.12.2026 (Ганновер, Стамбул). */
class AirportClientTest {
    private fun report(
        id: String = "LTFM",
        lat: Double = 41.26,
        lon: Double = 28.74,
        weather: String? = "-SHRA",
        cover: String? = "BKN",
        raw: String = "METAR LTFM 261520Z 03015KT 9999 -SHRA BKN012 07/05 Q1022 NOSIG",
        temp: String = "7",
    ) = """{"icaoId":"$id","receiptTime":"2026-12-26T15:24:06.896Z","obsTime":1798298400,"temp":$temp,"dewp":5,"wdir":30,"wspd":15,"visib":"6+",
        "altim":1022,${weather?.let { "\"wxString\":\"$it\"," }.orEmpty()}${cover?.let { "\"cover\":\"$it\"," }.orEmpty()}"rawOb":"$raw","lat":$lat,"lon":$lon,"elev":99}"""

    private fun weather(groups: String?, raw: String = "METAR X") = AirportParser.parse("[${report(weather = groups, raw = raw)}]", 41.2, 28.8)!!.weather?.value

    @Test
    fun urlAsksForARoundedBox() {
        assertEquals("https://aviationweather.gov/api/data/metar?bbox=40.7,28.6,41.3,29.4&format=json", AirportClient().buildUrl(41.0082, 28.9784))
        assertTrue("у полюса и линии перемены дат не выходит за карту", "bbox=77.7,178.5,78.3,180.0" in AirportClient().buildUrl(78.0, 179.99))
    }

    @Test
    fun nearestAirportWithItsDistanceAndHeight() {
        val list = "[${report(id = "LTFJ", lat = 40.9, lon = 29.31)},${report()}]"
        val now = AirportParser.parse(list, 41.2, 28.8)!!
        assertEquals("LTFM", now.name)
        assertTrue(now.airport)
        assertEquals(Instant.parse("2026-12-26T15:20:00Z"), now.at)
        assertEquals(7.0, now.temperatureC!!.value, 0.0)
        assertEquals(8_300.0, now.temperatureC.distanceM!!, 300.0)
        assertEquals(99.0, now.temperatureC.heightM!!, 0.0)
        assertEquals(87.0, now.humidity!!.value, 1.0)
        assertEquals(1022.0, now.pressureHpa!!.value, 0.0)
        assertEquals(75.0, now.coverPercent!!.value, 0.0)
        assertEquals(StationWeather.Rain, now.weather!!.value)
        assertNull("осадкомера в сводке нет", now.rain10Mm)
    }

    @Test
    fun weatherGroups() {
        assertEquals(StationWeather.Drizzle, weather("-DZ BR"))
        assertEquals("дождь с моросью это дождь", StationWeather.Rain, weather("-RA -DZ"))
        assertEquals(StationWeather.Snow, weather("-SHSN"))
        assertEquals(StationWeather.Sleet, weather("RASN"))
        assertEquals(StationWeather.Storm, weather("+TSRA"))
        assertEquals(StationWeather.Fog, weather("FG"))
        assertEquals("клочья тумана и дымка", StationWeather.Dry, weather("BCFG BR"))
        assertEquals("ливень рядом, не здесь", StationWeather.Dry, weather("VCSH"))
        assertEquals(StationWeather.Dry, weather(null))
        assertNull("автомат без датчика погоды", weather(null, raw = "METAR ETHC 261520Z AUTO 18005KT 9999 // ////// 10/09 Q1021"))
    }

    @Test
    fun unusableAnswersGiveNull() {
        assertNull("аэропортов рядом нет, ответ пуст", AirportParser.parse("", 41.0, 29.0))
        assertNull(AirportParser.parse("[]", 41.0, 29.0))
        assertNull(AirportParser.parse("{\"error\":1}", 41.0, 29.0))
        assertNull("«облаков ниже 1500 м нет» это не «ясно»", AirportParser.parse("[${report(cover = "CAVOK")}]", 41.2, 28.8)!!.coverPercent)
        assertEquals("без температуры берётся следующий", "LTFJ", AirportParser.parse("[${report(temp = "null")},${report(id = "LTFJ", lat = 40.9)}]", 41.2, 28.8)!!.name)
    }
}
