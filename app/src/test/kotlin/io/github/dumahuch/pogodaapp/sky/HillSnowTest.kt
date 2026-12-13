package io.github.dumahuch.pogodaapp.sky

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HillSnowTest {

    @Test
    fun hillsAreBareWithoutSnowPatchyAtFirstAndWhiteFromTenCentimetres() {
        assertEquals(0.0, HillSnow.cover(0.0), 0.0)
        assertEquals(0.0, HillSnow.cover(0.1), 0.0)
        val thin = HillSnow.cover(0.5)
        assertTrue("$thin", thin in 0.15..0.35)
        assertTrue(HillSnow.cover(3.0) in 0.5..0.7)
        assertEquals(1.0, HillSnow.cover(10.0), 0.0)
        assertEquals(1.0, HillSnow.cover(80.0), 0.0)
        val steps = listOf(0.2, 0.5, 1.0, 2.0, 3.0, 5.0, 8.0, 10.0).map { HillSnow.cover(it) }
        assertTrue(steps.zipWithNext().all { (a, b) -> a <= b })
        // Ступени по 0,05: гряды не перерисовываются от каждой десятой сантиметра.
        assertTrue(steps.all { Math.abs(it * 20 - Math.round(it * 20)) < 1e-9 })
    }

    @Test
    fun skyKeepsSnowCoverIntoTheLook() {
        val sky = SkyState.of(SunPosition.Sun(10.0, 12.0), io.github.dumahuch.pogodaapp.weather.Condition.Snow)
        assertEquals(0.0, sky.look(0.3).snowCover, 0.0)
        assertSame(sky, sky.withSnow(0.0))
        val snowy = sky.withSnow(0.6)
        assertEquals(0.6, snowy.look(0.3, 0.1).snowCover, 0.0)
        assertSame(sky.weather, snowy.weather)
    }
}
