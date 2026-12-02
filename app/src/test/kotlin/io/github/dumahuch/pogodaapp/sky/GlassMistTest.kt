package io.github.dumahuch.pogodaapp.sky

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Запотевшее стекло: палец стирает дочиста, валик по краю, запотевание в два этапа, капли со следа. */
class GlassMistTest {

    private fun index(glass: MistWipe, x: Double, y: Double): Int = (y / glass.cell).toInt() * glass.cols + (x / glass.cell).toInt()

    private fun run(glass: MistWipe, seconds: Double, level: Double = 1.0, animate: Boolean = true) {
        var t = 0.0
        while (t < seconds) {
            glass.step(0.05, level, animate)
            t += 0.05
        }
    }

    @Test
    fun `a finger clears its path completely and leaves the rest fogged`() {
        val glass = MistWipe(350.0, 250.0)
        glass.wipe(60.0, 100.0, 240.0, 100.0)
        assertEquals(0f, glass.film(index(glass, 150.0, 100.0)), 1e-6f)
        assertEquals(0f, glass.film(index(glass, 150.0, 100.0 + MistWipe.BRUSH_DP * 0.6)), 1e-6f)
        assertEquals(1f, glass.film(index(glass, 150.0, 160.0)), 1e-6f)
        assertEquals(1f, glass.film(index(glass, 150.0, 40.0)), 1e-6f)
        assertTrue(glass.active)
    }

    @Test
    fun `water pushed by the finger lies in a ridge along the edge of the path`() {
        val glass = MistWipe(350.0, 250.0)
        glass.wipe(60.0, 100.0, 240.0, 100.0)
        val ridge = (0..12).maxOf { glass.rim(index(glass, 150.0, 100.0 + MistWipe.BRUSH_DP + it * 0.5)) }
        assertTrue(ridge > 0.5f)
        assertEquals(0f, glass.rim(index(glass, 150.0, 100.0)), 1e-6f)
        assertEquals(0f, glass.rim(index(glass, 150.0, 150.0)), 1e-6f)
    }

    @Test
    fun `wiped glass stays clear for a minute then tiny drops grow before the film returns`() {
        val glass = MistWipe(350.0, 250.0)
        glass.wipe(60.0, 100.0, 240.0, 100.0)
        val path = (70..230 step 4).map { index(glass, it.toDouble(), 100.0) }
        run(glass, 40.0, animate = false)
        assertTrue("первые 40 с капель нет", path.map { glass.beads(it) }.average() < 0.01)
        assertTrue(path.map { glass.film(it) }.average() < 0.01)
        run(glass, 160.0, animate = false)
        val beads = path.map { glass.beads(it) }.average()
        assertTrue("$beads", beads > 0.3)
        assertTrue(path.map { glass.film(it) }.average() < 0.5)
        run(glass, 300.0, animate = false)
        assertTrue(path.all { glass.film(it) > 0.999f })
        assertFalse(glass.step(0.05, 1.0, false))
    }

    @Test
    fun `drops run down from the bottom of strokes and clear a trail`() {
        val glass = MistWipe(350.0, 400.0, seed = 3)
        for (y in listOf(60.0, 120.0)) glass.wipe(20.0, y, 330.0, y)
        var seen = 0
        var lowest = 0.0
        repeat(120) {
            glass.step(0.05, 1.0, true)
            seen = maxOf(seen, glass.drips.size)
            glass.drips.forEach { lowest = maxOf(lowest, it.y) }
        }
        assertTrue(seen > 0)
        assertTrue(glass.drips.size <= MistWipe.MAX_DRIPS)
        assertTrue(lowest > 120.0 + MistWipe.BRUSH_DP + 5)
        val drip = glass.drips.firstOrNull() ?: return
        assertTrue(glass.film(index(glass, drip.x, drip.y - drip.radius - 3)) < 0.5f)
    }

    @Test
    fun `about one stroke in five drips early, the others never before a second`() {
        val strokes = 400
        var early = 0
        for (seed in 1L..strokes) {
            val glass = MistWipe(350.0, 250.0, seed)
            glass.press()
            glass.wipe(20.0, 60.0, 330.0, 60.0)
            var dripped = false
            // 0,95 с: обычный след раньше секунды не капает, быстрый капает с 0,3–0,8 с.
            repeat(19) {
                glass.step(0.05, 1.0, true)
                if (glass.drips.isNotEmpty()) dripped = true
            }
            if (dripped) early++
            assertTrue(glass.drips.size <= MistWipe.MAX_DRIPS)
        }
        val share = early.toDouble() / strokes
        assertTrue("доля быстрых следов $share", share in 0.12..0.28)
    }

    @Test
    fun `a stroke without a touch start is never fast`() {
        for (seed in 1L..100L) {
            val glass = MistWipe(350.0, 250.0, seed)
            glass.wipe(20.0, 60.0, 330.0, 60.0)
            repeat(19) { glass.step(0.05, 1.0, true) }
            assertEquals(0, glass.drips.size)
        }
    }

    @Test
    fun `no drops run without animation or in light mist`() {
        val still = MistWipe(350.0, 250.0, seed = 3)
        still.wipe(20.0, 60.0, 330.0, 60.0)
        repeat(100) { still.step(0.05, 1.0, false) }
        assertEquals(0, still.drips.size)
        val light = MistWipe(350.0, 250.0, seed = 3)
        light.wipe(20.0, 60.0, 330.0, 60.0)
        repeat(100) { light.step(0.05, 0.2, true) }
        assertEquals(0, light.drips.size)
    }

    @Test
    fun `a drop that starts by itself reaches its end and is gone`() {
        val glass = MistWipe(300.0, 200.0, seed = 5)
        assertTrue(glass.startRun())
        repeat(400) { glass.step(0.05, 1.0, true) }
        assertEquals(0, glass.drips.size)
    }

    @Test
    fun `cells stay small on a card and fewer on a tall one`() {
        assertEquals(2.0, MistWipe(350.0, 250.0).cell, 1e-9)
        val tall = MistWipe(360.0, 2400.0)
        assertTrue(tall.cols * tall.rows <= 40_500)
    }

    @Test
    fun `the packed picture carries film, drops and ridge`() {
        val glass = MistWipe(100.0, 60.0)
        val pixels = IntArray(glass.cols * glass.rows)
        glass.pack(pixels)
        assertEquals(0xFFFF0000.toInt(), pixels[0])
        glass.wipe(10.0, 30.0, 90.0, 30.0)
        glass.pack(pixels)
        assertEquals(0, (pixels[index(glass, 50.0, 30.0)] shr 16) and 0xFF)
        val heads = FloatArray(MistWipe.MAX_DRIPS * 4)
        glass.startRun()
        glass.packDrips(3.5f, heads)
        assertTrue(heads[2] > 0f)
        assertEquals(0f, heads[6], 0f)
    }

    @Test
    fun `a raindrop running down the glass clears a narrow trail that fogs over again later`() {
        val glass = MistWipe(350.0, 250.0)
        assertTrue(glass.trail(120.0, 40.0, 122.0, 160.0, 2.4))
        assertEquals(0f, glass.film(index(glass, 121.0, 100.0)), 1e-6f)
        assertEquals("рядом туман на месте", 1f, glass.film(index(glass, 140.0, 100.0)), 1e-6f)
        assertEquals("валика от капли нет", 0f, glass.rim(index(glass, 121.0 + 4.0, 100.0)), 1e-6f)
        assertFalse("тот же путь второй раз ничего не стирает", glass.trail(120.0, 40.0, 122.0, 160.0, 2.4))
        run(glass, 40.0, animate = false)
        assertEquals("первую минуту дорожка чистая", 0f, glass.film(index(glass, 121.0, 100.0)), 1e-6f)
        run(glass, 460.0, animate = false)
        assertEquals(1f, glass.film(index(glass, 121.0, 100.0)), 1e-6f)
    }

    @Test
    fun `a thin streak still leaves a visible trail and drops outside the glass are ignored`() {
        val glass = MistWipe(350.0, 250.0)
        assertTrue(glass.trail(200.0, 10.0, 200.0, 200.0, 0.4))
        assertTrue(glass.film(index(glass, 200.0, 100.0)) < 0.5f)
        assertFalse(glass.trail(-40.0, 10.0, -40.0, 200.0, 2.0))
        assertFalse(glass.trail(500.0, 10.0, 500.0, 200.0, 2.0))
    }
}
