package io.github.dumahuch.pogodaapp.sky

import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.RadarFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Небо «как сейчас»: облачность станции, дождь по радару, ярусы, свежесть наблюдений. */
class SkyNowTest {

    private val now = Instant.parse("2026-12-02T10:00:00Z")

    private fun frames(vararg mm: Double): List<RadarFrame> =
        mm.mapIndexed { i, v -> RadarFrame(now.minusSeconds(300L * (mm.size - 1 - i)), v) }

    @Test
    fun radarDecidesWetDryOrUnknown() {
        assertEquals(RadarNow.Wet, SkyNow.radarNow(frames(0.0, 0.8), now))
        assertEquals(RadarNow.Wet, SkyNow.radarNow(frames(0.2, 0.2), now))
        assertEquals("одиночный слабый кадр это шум", RadarNow.Unknown, SkyNow.radarNow(frames(0.0, 0.2), now))
        assertEquals(RadarNow.Dry, SkyNow.radarNow(frames(0.0, 0.0), now))
        assertEquals(RadarNow.Unknown, SkyNow.radarNow(null, now))
        assertEquals(RadarNow.Unknown, SkyNow.radarNow(emptyList(), now))
        val old = listOf(RadarFrame(now.minusSeconds(3600), 3.0))
        assertEquals("старый кадр не в счёт", RadarNow.Unknown, SkyNow.radarNow(old, now))
        val future = listOf(RadarFrame(now.plusSeconds(1200), 3.0))
        assertEquals("прогноз радара не «сейчас»", RadarNow.Unknown, SkyNow.radarNow(future, now))
        assertEquals(0.8, SkyNow.radarLatest(frames(0.0, 0.8), now)!!, 1e-9)
    }

    @Test
    fun stationCoverReplacesTheForecastAndKeepsLayerShares() {
        val layers = CloudLayers(low = 0.2, mid = 0.2, high = 0.0)
        val live = SkyNow.resolve(Condition.Partly, null, 40.0, layers, 10.0, 8.0, stationCoverPercent = 100.0, stationWindKmh = 30.0)
        assertEquals(100.0, live.coverPercent!!, 1e-9)
        assertEquals(30.0, live.windKmh!!, 1e-9)
        val shared = live.layers!!
        assertEquals(shared.low, shared.mid, 1e-9)
        assertTrue("ярусы подтянуты к станции: ${shared.total}", shared.total > 0.8)
        assertEquals(Condition.Partly, live.condition)
        assertFalse(live.byRadar)
        val clearForecast = SkyNow.resolve(Condition.Clear, null, 0.0, CloudLayers(0.0, 0.0, 0.0), null, 8.0, stationCoverPercent = 90.0)
        assertEquals("прогноз без облаков: станция видит низкие", 0.9, clearForecast.layers!!.low, 1e-9)
        val noStation = SkyNow.resolve(Condition.Partly, null, 40.0, layers, 10.0, 8.0)
        assertEquals(40.0, noStation.coverPercent!!, 1e-9)
        assertEquals(10.0, noStation.windKmh!!, 1e-9)
        assertEquals(layers, noStation.layers)
    }

    @Test
    fun radarTurnsDryForecastWetAndWetForecastDry() {
        val wet = SkyNow.resolve(Condition.Cloudy, null, 70.0, null, 10.0, 6.0, radar = RadarNow.Wet, radarMmPerHour = 1.2)
        assertEquals(Condition.Rain, wet.condition)
        assertEquals(1.2, wet.precipitationMm!!, 1e-9)
        assertTrue(wet.byRadar)
        assertTrue(wet.coverPercent!! >= 90.0)
        val frost = SkyNow.resolve(Condition.Cloudy, null, 100.0, null, 10.0, -2.0, radar = RadarNow.Wet, radarMmPerHour = 0.6)
        assertEquals(Condition.Snow, frost.condition)
        val dry = SkyNow.resolve(Condition.Rain, 0.4, 100.0, null, 10.0, 6.0, radar = RadarNow.Dry)
        assertEquals(Condition.Cloudy, dry.condition)
        assertEquals(null, dry.precipitationMm)
        assertTrue(dry.byRadar)
        val storm = SkyNow.resolve(Condition.Storm, 2.0, 100.0, null, 40.0, 15.0, radar = RadarNow.Dry)
        assertEquals("гроза остаётся грозой", Condition.Storm, storm.condition)
        val agree = SkyNow.resolve(Condition.Rain, 0.3, 100.0, null, 10.0, 6.0, radar = RadarNow.Wet, radarMmPerHour = 4.0)
        assertEquals(Condition.Rain, agree.condition)
        assertEquals("сила по радару", 4.0, agree.precipitationMm!!, 1e-9)
        assertFalse(agree.byRadar)
        val unknown = SkyNow.resolve(Condition.Rain, 0.3, 100.0, null, 10.0, 6.0)
        assertEquals(Condition.Rain, unknown.condition)
        assertEquals(0.3, unknown.precipitationMm!!, 1e-9)
    }

    @Test
    fun oldOrFarStationsAreNotTrusted() {
        assertTrue(SkyNow.fresh(now.minusSeconds(1800), 12_000.0, now))
        assertTrue(SkyNow.fresh(now.minusSeconds(1800), null, now))
        assertFalse(SkyNow.fresh(now.minusSeconds(3 * 3600), 5_000.0, now))
        assertFalse(SkyNow.fresh(now.minusSeconds(600), 45_000.0, now))
        assertFalse(SkyNow.fresh(now.plusSeconds(3600), 1_000.0, now))
    }

    @Test
    fun layersFromForecastPercent() {
        assertEquals(CloudLayers(0.1, 0.5, 1.0), CloudLayers.ofPercent(10, 50, 100))
        assertEquals(null, CloudLayers.ofPercent(10, null, 100))
        assertEquals(1.0, CloudLayers(1.0, 0.0, 0.0).thick, 1e-9)
        assertEquals(0.75, CloudLayers(0.5, 0.5, 0.0).thick, 1e-9)
    }
}
