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
        assertEquals("слово про то же небо, что и фон", Condition.Cloudy, live.condition)
        assertTrue(live.observed)
        val clearForecast = SkyNow.resolve(Condition.Clear, null, 0.0, CloudLayers(0.0, 0.0, 0.0), null, 8.0, stationCoverPercent = 90.0)
        assertEquals("прогноз без облаков: станция видит низкие", 0.9, clearForecast.layers!!.low, 1e-9)
        val noStation = SkyNow.resolve(Condition.Partly, null, 40.0, layers, 10.0, 8.0)
        assertEquals(40.0, noStation.coverPercent!!, 1e-9)
        assertEquals(10.0, noStation.windKmh!!, 1e-9)
        assertEquals(layers, noStation.layers)
    }

    @Test
    fun wordFollowsTheStationCoverButDoesNotJumpAtTheBorder() {
        fun word(forecast: Condition, station: Double?) =
            SkyNow.resolve(forecast, null, null, null, null, 8.0, stationCoverPercent = station).condition
        assertEquals("ясно при затянутом небе", Condition.Cloudy, word(Condition.Clear, 100.0))
        assertEquals(Condition.Partly, word(Condition.Clear, 63.0))
        assertEquals(Condition.Clear, word(Condition.Cloudy, 12.0))
        assertEquals("на границе остаётся слово прогноза", Condition.Clear, word(Condition.Clear, 58.0))
        assertEquals(Condition.Cloudy, word(Condition.Cloudy, 72.0))
        assertEquals("туман облачность не отменяет", Condition.Fog, word(Condition.Fog, 10.0))
        assertEquals("без станции как в прогнозе", Condition.Clear, word(Condition.Clear, null))
    }

    @Test
    fun radarTurnsDryForecastWetAndWetForecastDry() {
        val wet = SkyNow.resolve(Condition.Cloudy, null, 70.0, null, 10.0, 6.0, radar = RadarNow.Wet, radarMmPerHour = 1.2)
        assertEquals(Condition.Rain, wet.condition)
        assertEquals(1.2, wet.precipitationMm!!, 1e-9)
        assertTrue(wet.observed)
        assertTrue(wet.coverPercent!! >= 90.0)
        val frost = SkyNow.resolve(Condition.Cloudy, null, 100.0, null, 10.0, -2.0, radar = RadarNow.Wet, radarMmPerHour = 0.6)
        assertEquals(Condition.Snow, frost.condition)
        val dry = SkyNow.resolve(Condition.Rain, 0.4, 100.0, null, 10.0, 6.0, radar = RadarNow.Dry)
        assertEquals(Condition.Cloudy, dry.condition)
        assertEquals(null, dry.precipitationMm)
        assertTrue(dry.observed)
        val storm = SkyNow.resolve(Condition.Storm, 2.0, 100.0, null, 40.0, 15.0, radar = RadarNow.Dry)
        assertEquals("гроза остаётся грозой", Condition.Storm, storm.condition)
        val agree = SkyNow.resolve(Condition.Rain, 0.3, 100.0, null, 10.0, 6.0, radar = RadarNow.Wet, radarMmPerHour = 4.0)
        assertEquals(Condition.Rain, agree.condition)
        assertEquals("сила по радару", 4.0, agree.precipitationMm!!, 1e-9)
        assertFalse(agree.observed)
        val unknown = SkyNow.resolve(Condition.Rain, 0.3, 100.0, null, 10.0, 6.0)
        assertEquals(Condition.Rain, unknown.condition)
        assertEquals(0.3, unknown.precipitationMm!!, 1e-9)
    }

    @Test
    fun gaugeDecidesWetDryOrUnknown() {
        assertEquals(GaugeNow.Wet, SkyNow.gaugeNow(0.02, null))
        assertEquals("слабая морось за час", GaugeNow.Wet, SkyNow.gaugeNow(0.0, 0.05))
        assertEquals(GaugeNow.Dry, SkyNow.gaugeNow(0.0, 0.0))
        assertEquals(GaugeNow.Dry, SkyNow.gaugeNow(null, 0.0))
        assertEquals("без часовой суммы сухость не доказана", GaugeNow.Unknown, SkyNow.gaugeNow(0.0, null))
        assertEquals(GaugeNow.Unknown, SkyNow.gaugeNow(null, null))
        assertEquals("ниже порога, но не ноль: роса или шум", GaugeNow.Unknown, SkyNow.gaugeNow(0.01, 0.03))
    }

    @Test
    fun dryRadarDoesNotCancelDrizzleUnlessTheGaugeIsDryToo() {
        val blind = SkyNow.resolve(Condition.Rain, 0.1, 100.0, null, 10.0, 6.0, radar = RadarNow.Dry, drizzle = true)
        assertEquals("радар морось не видит", Condition.Rain, blind.condition)
        assertTrue(blind.drizzle)
        assertFalse(blind.observed)
        val bothDry = SkyNow.resolve(Condition.Rain, 0.1, 100.0, null, 10.0, 6.0, radar = RadarNow.Dry, drizzle = true, gauge = GaugeNow.Dry)
        assertEquals(Condition.Cloudy, bothDry.condition)
        assertFalse(bothDry.drizzle)
        assertTrue(bothDry.observed)
        val gaugeWet = SkyNow.resolve(Condition.Rain, 0.4, 100.0, null, 10.0, 6.0, radar = RadarNow.Dry, gauge = GaugeNow.Wet)
        assertEquals("осадкомер мокрый: дождь не отменяется", Condition.Rain, gaugeWet.condition)
    }

    @Test
    fun wetGaugeUnseenByRadarIsDrizzle() {
        val live = SkyNow.resolve(Condition.Cloudy, 0.0, 60.0, null, 10.0, 6.0, radar = RadarNow.Dry, gauge = GaugeNow.Wet, gaugeMmPerHour = 0.1)
        assertEquals(Condition.Rain, live.condition)
        assertTrue(live.drizzle)
        assertTrue(live.observed)
        assertEquals(0.1, live.precipitationMm!!, 1e-9)
        assertTrue(live.coverPercent!! >= 90.0)
        val frost = SkyNow.resolve(Condition.Cloudy, 0.0, 60.0, null, 10.0, -1.0, gauge = GaugeNow.Wet)
        assertEquals(Condition.Snow, frost.condition)
        assertFalse(frost.drizzle)
        val radarWet = SkyNow.resolve(Condition.Cloudy, 0.0, 60.0, null, 10.0, 6.0, radar = RadarNow.Wet, radarMmPerHour = 1.0, gauge = GaugeNow.Wet)
        assertFalse("радар видит дождь: это не морось", radarWet.drizzle)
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
