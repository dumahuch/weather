package io.github.dumahuch.pogodaapp.data

import io.github.dumahuch.pogodaapp.weather.Observation
import io.github.dumahuch.pogodaapp.weather.RadarFrame
import io.github.dumahuch.pogodaapp.weather.Reading
import io.github.dumahuch.pogodaapp.weather.StationNow
import io.github.dumahuch.pogodaapp.weather.StationWeather
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class ObservationJsonTest {
    private val at = Instant.parse("2026-12-26T09:20:00Z")
    private val station = StationNow(
        at, "Hannover", false, Reading(StationWeather.Rain, 5_433.0, 50.0), Reading(10.5, 11_088.0, 55.2), Reading(87.0, null, null),
        Reading(1021.6, 1.0, 2.0), Reading(100.0, 1.0, null), Reading(6_520.0, 1.0, 2.0), Reading(0.0, 1.0, 2.0), Reading(0.05, 1.0, 2.0),
    )
    private val full = Observation(52.37, 9.73, at, station, listOf(RadarFrame(at, 0.12), RadarFrame(at.plusSeconds(300), 0.0)))

    @Test
    fun recordSurvivesStorageWithGaps() {
        for (seen in listOf(full, full.copy(station = null), full.copy(radar = null), full.copy(radar = emptyList()), full.copy(station = StationNow(at)))) {
            assertEquals(seen, ObservationJson.decode(ObservationJson.encode(seen)))
        }
    }

    @Test
    fun brokenAndFormerRecordsGiveNothing() {
        assertNull(ObservationJson.decode(null))
        assertNull(ObservationJson.decode("{"))
        assertNull(ObservationJson.decode("{\"lat\":1}"))
        assertNull("запись версий до 0.9.3", ObservationJson.decode("52.37|9.73|1798276800|100.0|8000.0|0.0|0.0|1798276800,0.3"))
    }

    @Test
    fun whatDidNotAnswerIsKeptFromBefore() {
        val later = at.plusSeconds(600)
        val onlyStation = Observation(52.37, 9.73, later, StationNow(later), null)
        assertEquals(full.radar, onlyStation.orKeep(full).radar)
        assertEquals("время говорит о радаре", at, onlyStation.orKeep(full).at)
        assertEquals(station, Observation(52.37, 9.73, later, null, emptyList()).orKeep(full).station)
        assertNull("другое место", onlyStation.copy(latitude = 53.0).orKeep(full).radar)
    }
}
