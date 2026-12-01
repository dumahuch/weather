package io.github.dumahuch.pogodaapp.sky

import io.github.dumahuch.pogodaapp.weather.Condition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Слой осадков на небе (снег; дождь виден только каплями на стекле): условия по погоде, число частиц, глубина, ветер и то, что частицы не выходят за поле. */
class PrecipFieldTest {

    private val width = 390.0
    private val height = 844.0

    private fun spec(condition: Condition, mm: Double? = null, wind: Double = 10.0, from: Int? = 270) =
        PrecipSpec.of(condition, mm, wind, from)

    @Test
    fun onlyRainStormAndSnowGetALayer() {
        assertNull(spec(Condition.Clear))
        assertNull(spec(Condition.Partly))
        assertNull(spec(Condition.Cloudy))
        assertNull(spec(Condition.Fog))
        assertEquals(PrecipKind.Rain, spec(Condition.Rain)?.kind)
        assertEquals(PrecipKind.Rain, spec(Condition.Storm)?.kind)
        assertEquals(PrecipKind.Snow, spec(Condition.Snow)?.kind)
    }

    @Test
    fun strengthFollowsPrecipitationAndStormIsNeverWeak() {
        val drizzle = spec(Condition.Rain, 0.1)!!.strength
        val shower = spec(Condition.Rain, 2.0)!!.strength
        val downpour = spec(Condition.Rain, 6.0)!!.strength
        assertTrue(drizzle < shower && shower < downpour)
        assertEquals(1.0, downpour, 1e-9)
        assertEquals(0.5, spec(Condition.Rain)!!.strength, 1e-9)
        assertTrue(spec(Condition.Storm, 0.1)!!.strength >= 0.75)
    }

    @Test
    fun windFromTheWestCarriesSnowRightAndFromTheEastLeft() {
        assertTrue(spec(Condition.Snow, wind = 14.0, from = 270)!!.snowDrift > 0.0)
        assertTrue(spec(Condition.Snow, wind = 14.0, from = 90)!!.snowDrift < 0.0)
        assertEquals(0.0, spec(Condition.Snow, wind = 14.0, from = 0)!!.snowDrift, 1e-9)
        assertTrue(spec(Condition.Snow, wind = 20.0, from = null)!!.snowDrift > 0.0)
        assertEquals(0.0, spec(Condition.Snow, wind = 0.0)!!.snowDrift, 1e-9)
    }

    @Test
    fun moreStrengthMoreFlakesUpToTheCap() {
        val weak = SnowField.create(0.0, width, height).flakes.size
        val strong = SnowField.create(1.0, width, height).flakes.size
        assertTrue("$weak < $strong", weak < strong)
        assertTrue(strong <= SnowField.MAX_FLAKES)
        assertTrue(SnowField.create(0.5, 2 * width, height).flakes.size > SnowField.create(0.5, width, height).flakes.size)
        assertTrue(SnowField.create(0.5, 1.0, 1.0).flakes.isNotEmpty())
    }

    @Test
    fun snowGustShiftGrowsWithTime() {
        assertEquals(0.0, Gusts.snowShift(0.0), 1e-9)
        assertTrue(Gusts.snowShift(30.0) > Gusts.snowShift(10.0))
    }

    @Test
    fun farSnowIsSmallerAndSlowerThanNearSnow() {
        val flakes = SnowField.create(1.0, width, height).flakes
        val far = flakes.filter { it.depth <= 0.15 }
        val near = flakes.filter { it.depth >= 1.0 }
        assertTrue(far.maxOf { it.radius } < near.minOf { it.radius })
        assertTrue(far.maxOf { it.fall } < near.minOf { it.fall })
    }

    @Test
    fun crystalsAreOnlyOnTheBiggestFlakes() {
        val flakes = SnowField.create(1.0, width, height).flakes
        assertTrue(flakes.any { it.crystal })
        assertTrue(flakes.filter { it.crystal }.all { it.radius > 5.0 })
    }

    @Test
    fun snowSwaysSideToSideAndStaysInsideTheField() {
        val field = SnowField.create(1.0, width, height)
        val pose = Pose()
        for (drift in listOf(-40.0, 0.0, 40.0)) for (t in listOf(0.0, 2.0, 90.0, 5000.0)) for (flake in field.flakes) {
            field.centre(flake, t, drift, pose)
            assertTrue("x=${pose.x}", pose.x >= -100 && pose.x <= width + 100)
            assertTrue("y=${pose.y}", pose.y >= -3 * flake.radius - 30 && pose.y <= height + 3 * flake.radius + 30)
        }
        val flake = field.flakes.first { it.depth >= 0.75 }
        val xs = (0..200).map { i -> field.centre(flake, i / 10.0, 0.0, pose); pose.x }
        assertTrue(xs.max() - xs.min() > 2.0)
    }

    @Test
    fun snowDriftsWithTheWindAndMoreForNearFlakes() {
        val field = SnowField.create(0.4, width, height)
        val far = field.flakes.first { it.depth <= 0.15 }
        val near = field.flakes.first { it.depth >= 1.0 }
        val a = Pose()
        val b = Pose()
        val period = width + 200
        fun shift(flake: Flake): Double {
            field.centre(flake, 4.0, 0.0, a)
            field.centre(flake, 4.0, 2.0, b)
            val d = b.x - a.x
            return if (d < -period / 2) d + period else d
        }
        assertTrue(shift(near) > shift(far))
        assertTrue(shift(far) > 0.0)
    }

    @Test
    fun aBigScreenKeepsEveryLayerAndTheCap() {
        val snow = SnowField.create(1.0, 600.0, 1400.0)
        assertTrue(snow.flakes.size <= SnowField.MAX_FLAKES)
        assertEquals(5, snow.flakes.map { it.depth }.toSet().size)
    }

    @Test
    fun strengthStepsAreFifths() {
        assertEquals(0.0, strengthStep(-1.0), 1e-9)
        assertEquals(0.2, strengthStep(0.13), 1e-9)
        assertEquals(0.6, strengthStep(0.55), 1e-9)
        assertEquals(1.0, strengthStep(7.0), 1e-9)
        assertNotNull(PrecipSpec(PrecipKind.Rain, 0.0, 0.0, 1.0))
    }
}
