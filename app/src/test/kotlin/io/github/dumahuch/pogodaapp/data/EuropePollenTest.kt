package io.github.dumahuch.pogodaapp.data

import io.github.dumahuch.pogodaapp.weather.Coverage
import io.github.dumahuch.pogodaapp.weather.PollenKind
import io.github.dumahuch.pogodaapp.weather.PollenLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class EuropePollenTest {

    private val offset = ZoneOffset.ofHours(2)
    private val today = LocalDate.of(2027, 4, 20)
    private val now = today.atTime(9, 0).toInstant(offset)

    /** Ответ на три суток по часам с местной полуночи; значение вида даётся на сутки (null пустые часы). */
    private fun json(vararg kinds: Pair<String, List<Double?>>, hoursFirstDay: Int = 24): String {
        val start = LocalDateTime.of(today, java.time.LocalTime.MIDNIGHT).toEpochSecond(offset)
        val times = (0 until 72).joinToString(",") { (start + it * 3600L).toString() }
        val series = kinds.joinToString("") { (key, days) ->
            val values = (0 until 72).joinToString(",") { hour ->
                if (hour < 24 && hour >= hoursFirstDay) "null" else days[hour / 24]?.toString() ?: "null"
            }
            ",\"$key\":[$values]"
        }
        return """{"utc_offset_seconds":7200,"hourly":{"time":[$times]$series}}"""
    }

    @Test
    fun dailyMeanBecomesAWholeStepOfTheDwdScale() {
        val forecast = EuropePollenParser.parse(
            json("birch_pollen" to listOf(0.4, 11.0, 51.0), "grass_pollen" to listOf(5.0, 30.0, 31.0), "olive_pollen" to listOf(50.0, 200.0, 201.0)),
            now,
        )!!
        assertNull(forecast.regionKey)
        assertEquals(today, forecast.issued)
        fun levels(kind: PollenKind) = (0L..2L).map { forecast.on(today.plusDays(it))!![kind]!!.halves }
        assertEquals(listOf(0, 4, 6), levels(PollenKind.Birch))
        assertEquals(listOf(2, 4, 6), levels(PollenKind.Grass))
        assertEquals(listOf(2, 4, 6), levels(PollenKind.Olive))
    }

    @Test
    fun stepBoundariesOfEveryKind() {
        fun halves(kind: PollenKind, grains: Double) = EuropePollenParser.level(kind, grains)
        assertEquals(PollenLevel(2), halves(PollenKind.Alder, 10.0))
        assertEquals(PollenLevel(4), halves(PollenKind.Alder, 100.0))
        assertEquals(PollenLevel(6), halves(PollenKind.Alder, 101.0))
        for (kind in listOf(PollenKind.Mugwort, PollenKind.Ragweed)) {
            assertEquals(PollenLevel(2), halves(kind, 5.0))
            assertEquals(PollenLevel(4), halves(kind, 10.0))
            assertEquals(PollenLevel(6), halves(kind, 11.0))
        }
    }

    @Test
    fun kindsWithoutValuesAreNotListed() {
        val forecast = EuropePollenParser.parse(json("birch_pollen" to listOf(null, null, null), "grass_pollen" to listOf(0.0, 0.0, 0.0)), now)!!
        assertEquals(listOf(PollenKind.Grass), forecast.kinds)
        assertEquals(emptyList<Any>(), forecast.loaded(today))
    }

    @Test
    fun allEmptyMeansNothingIsKnown() {
        val forecast = EuropePollenParser.parse(json("birch_pollen" to listOf(null, null, null)), now)!!
        assertTrue(forecast.kinds.isEmpty())
        assertNull(forecast.on(today))
    }

    @Test
    fun aScrapOfADayIsNotAveraged() {
        val forecast = EuropePollenParser.parse(json("birch_pollen" to listOf(20.0, 20.0, 20.0), hoursFirstDay = 6), now)!!
        assertNull(forecast.on(today))
        assertEquals(PollenLevel(4), forecast.on(today.plusDays(1))!![PollenKind.Birch])
    }

    @Test
    fun brokenAnswerGivesNothing() {
        assertNull(EuropePollenParser.parse("не json", now))
        assertNull(EuropePollenParser.parse("""{"utc_offset_seconds":999999,"hourly":{"time":[]}}""", Instant.EPOCH))
    }

    @Test
    fun addressAsksForEveryKindTheModelHas() {
        val url = OpenMeteoPollenClient().buildUrl(48.8566, 2.3522)
        assertTrue(url.startsWith(OpenMeteoAirQualityClient.DEFAULT_BASE_URL))
        assertTrue(url.contains("hourly=alder_pollen,birch_pollen,grass_pollen,mugwort_pollen,ragweed_pollen,olive_pollen&"))
        assertTrue(url.endsWith("forecast_days=3"))
    }

    @Test
    fun europeBoxOfTheModel() {
        assertTrue(Coverage.inCamsEurope(48.85, 2.35))
        assertTrue(Coverage.inCamsEurope(64.1, -21.9))
        assertFalse(Coverage.inCamsEurope(40.7, -74.0))
        assertFalse(Coverage.inCamsEurope(25.2, 55.3))
    }

    @Test
    fun airWithoutAnyIndexIsNotCovered() {
        assertTrue(AirQualityParser.notCovered("""{"hourly":{"time":[1,2],"european_aqi":[null,null]}}"""))
        assertFalse(AirQualityParser.notCovered("""{"hourly":{"time":[1,2],"european_aqi":[null,20]}}"""))
        assertFalse(AirQualityParser.notCovered("""{"hourly":{"time":[],"european_aqi":[]}}"""))
        assertFalse(AirQualityParser.notCovered("не json"))
    }
}
