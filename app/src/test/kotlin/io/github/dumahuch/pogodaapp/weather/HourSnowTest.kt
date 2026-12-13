package io.github.dumahuch.pogodaapp.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class HourSnowTest {

    @Test
    fun waterOfSnowFollowsSevenCentimetresPerTenMillimetres() {
        assertEquals(10.0, HourSnow.waterMm(7.0), 1e-9)
        assertEquals(0.0, HourSnow.waterMm(0.0), 0.0)
        assertEquals(0.0, HourSnow.waterMm(-1.0), 0.0)
    }

    @Test
    fun shareIsClampedAndZeroWithoutSnowOrPrecipitation() {
        assertEquals(1.0, HourSnow.share(1.0, 0.7), 1e-9)
        assertEquals(1.0, HourSnow.share(0.5, 0.7), 1e-9)
        assertEquals(0.5, HourSnow.share(2.0, 0.7), 1e-9)
        assertEquals(0.0, HourSnow.share(0.0, 0.7), 0.0)
        assertEquals(0.0, HourSnow.share(1.0, 0.0), 0.0)
    }

    @Test
    fun rainIsWhatIsLeftAfterSnow() {
        assertEquals(1.0, HourSnow.rainMm(2.0, 0.7), 1e-9)
        assertEquals(0.0, HourSnow.rainMm(1.0, 0.7), 1e-9)
        assertEquals(1.5, HourSnow.rainMm(1.5, 0.0), 1e-9)
    }

    @Test
    fun hourIsLabelledWithSnowOnlyWhenSnowIsNoticeableAndMostOfThePrecipitation() {
        assertTrue(HourSnow.showsSnow(1.0, 0.7))
        assertTrue("ровно половина", HourSnow.showsSnow(2.0, 0.7))
        assertFalse("мокрый снег с дождём, воды больше", HourSnow.showsSnow(3.0, 0.7))
        assertFalse("следы снега", HourSnow.showsSnow(0.1, 0.05))
        assertFalse(HourSnow.showsSnow(1.0, 0.0))
    }

    @Test
    fun recentSnowCountsTheLastThreeHoursAndTheCurrentOne() {
        val now = Instant.parse("2026-12-13T18:32:00Z")
        fun hour(h: Int, cm: Double) = HourPoint(Instant.parse("2026-12-13T%02d:00:00Z".format(h)), 0.0, Condition.Snow, false, cm / 0.7, snowfallCm = cm)
        val hours = listOf(hour(14, 9.0), hour(15, 1.0), hour(16, 2.0), hour(17, 0.5), hour(18, 0.25), hour(19, 8.0))
        assertEquals(2.75, HourSnow.recentCm(hours, now), 1e-9)
        assertEquals(0.0, HourSnow.recentCm(emptyList(), now), 0.0)
    }
}
