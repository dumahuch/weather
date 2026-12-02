package io.github.dumahuch.pogodaapp.sky

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Стекающие капли: число по силе дождя, движение только вниз и рывками, след сохнет, данные для видеокарты. */
class WetGlassRunnersTest {

    private val width = 410.0
    private val height = 890.0

    private fun run(strength: Double, seconds: Double, seed: Long = 9, each: (WetRunners) -> Unit = {}): WetRunners {
        val r = WetRunners(width, height, strength, seed)
        var t = 3.0
        r.advance(t)
        while (t < 3.0 + seconds) {
            t += 0.03
            r.advance(t)
            each(r)
        }
        return r
    }

    @Test
    fun heavierRainKeepsMoreDropsMovingButNeverTooMany() {
        assertEquals(2, WetRunners(width, height, 0.0).target)
        assertEquals(WetRunners.MAX_RUNNERS, WetRunners(width, height, 1.0).target)
        var lightMax = 0
        var heavyMax = 0
        run(0.0, 60.0) { lightMax = maxOf(lightMax, it.runners.size) }
        run(1.0, 60.0) { heavyMax = maxOf(heavyMax, it.runners.size); assertTrue(it.runners.size <= WetRunners.MAX_RUNNERS) }
        assertTrue("$lightMax < $heavyMax", lightMax < heavyMax)
    }

    @Test
    fun dropsOnlyMoveDownAndStayAcrossTheGlass() {
        val seen = HashMap<WetRunner, Double>()
        run(0.8, 40.0) { r ->
            for (d in r.runners) {
                val before = seen[d]
                if (before != null) assertTrue(d.y >= before - 1e-9)
                seen[d] = d.y
                assertTrue(d.x in 0.0..width)
                assertTrue(d.trail <= WetRunners.MAX_TRAIL)
            }
        }
        assertTrue(seen.size > 10)
    }

    @Test
    fun slowDropsCrawlInJerksAtMeasuredSpeeds() {
        var stalls = 0
        var maxSlow = 0.0
        run(0.5, 60.0) { r ->
            for (d in r.runners) {
                if (d.fast) continue
                if (d.state == WetRunner.STALL) stalls++
                maxSlow = maxOf(maxSlow, d.speed)
            }
        }
        assertTrue(stalls > 0)
        assertTrue("$maxSlow", maxSlow in 20.0..170.0)
    }

    @Test
    fun trailsDryAndFinishedDropsLeave() {
        val r = run(0.6, 30.0)
        val widths = r.runners.flatMap { d -> (0 until d.trail).map { d.trailW[it] } }
        assertTrue(widths.all { it > 0.0 && it < 2.0 })
        // Без новых капель (часы идут долго) всё старое уходит или сменяется: никто не живёт вечно.
        val first = r.runners.toSet()
        var t = 33.0
        while (t < 140.0) {
            t += 0.05
            r.advance(t)
        }
        assertTrue(r.runners.none { it in first })
    }

    @Test
    fun stoppedClockStopsTheDrops() {
        val r = run(0.6, 5.0)
        val before = r.runners.map { it.y }
        r.advance(8.0)
        r.advance(8.0)
        r.advance(7.0)
        assertEquals(before.size, r.runners.size)
    }

    @Test
    fun packedDataMatchesTheDropsInPixels() {
        val r = run(1.0, 20.0)
        val heads = FloatArray(WetRunners.MAX_RUNNERS * 4)
        val boxes = FloatArray(WetRunners.MAX_RUNNERS * 4)
        val points = FloatArray(WetRunners.MAX_RUNNERS * WetRunners.MAX_POINTS * 4)
        val px = 3.5f
        r.pack(px, heads, points, boxes)
        for ((i, d) in r.runners.withIndex()) {
            assertEquals(d.x * px, heads[i * 4].toDouble(), 1e-3)
            assertEquals(d.y * px, heads[i * 4 + 1].toDouble(), 1e-3)
            assertTrue(boxes[i * 4] <= heads[i * 4] && boxes[i * 4 + 1] >= heads[i * 4])
            assertTrue(boxes[i * 4 + 2] <= heads[i * 4 + 1] && boxes[i * 4 + 3] >= heads[i * 4 + 1])
            val base = i * WetRunners.MAX_POINTS * 4
            val used = (0 until WetRunners.MAX_POINTS).count { points[base + it * 4 + 3] == 1f }
            assertTrue(used <= WetRunners.MAX_POINTS)
        }
        for (i in r.runners.size until WetRunners.MAX_RUNNERS) assertTrue(boxes[i * 4] > boxes[i * 4 + 1])
    }

    @Test
    fun smallerGlassKeepsFewerDropsMovingAndSmallGlassNone() {
        assertTrue(WetRunners(370.0, 200.0, 1.0).target < WetRunners(width, height, 1.0).target)
        assertTrue(WetRunners(370.0, 200.0, 0.0).target >= 1)
        assertEquals(0, WetRunners(200.0, 44.0, 1.0, compact = true).target)
        val small = WetRunners(200.0, 44.0, 1.0, compact = true)
        small.advance(3.0)
        repeat(50) { small.hit(100.0) }
        assertTrue(small.runners.isEmpty())
    }

    @Test
    fun rainHittingTheTopEdgeSometimesStartsADropThere() {
        val r = WetRunners(370.0, 200.0, 0.5, seed = 4)
        r.advance(3.0)
        val before = r.runners.size
        repeat(40) { r.hit(150.0) }
        val fresh = r.runners.drop(before)
        assertTrue(fresh.isNotEmpty())
        assertTrue(r.runners.size <= WetRunners.MAX_RUNNERS)
        assertTrue(fresh.all { abs(it.y - 1.5) < 1e-9 && abs(it.x - 150.0) < 7.0 })
    }

    @Test
    fun aDropFallingFromTheCardAboveStaysEvenOnSmallGlassSitsThenSlidesOff() {
        val dock = WetRunners(300.0, 68.0, 0.5, seed = 6, compact = true)
        var t = 3.0
        dock.advance(t)
        dock.land(150.0)
        assertEquals(1, dock.runners.size)
        val drop = dock.runners.first()
        repeat(30) {
            t += 0.05
            dock.advance(t)
        }
        assertTrue("сидит у кромки", drop.y < 4.0 && drop.radius > 2.0)
        while (t < 30.0) {
            t += 0.05
            dock.advance(t)
        }
        assertTrue("сползла и ушла под стекло", dock.exits.isNotEmpty() || drop.y > 20.0)
    }

    @Test
    fun dropsLeavingTheBottomEdgeAreHandedOver() {
        val r = WetRunners(370.0, 120.0, 1.0, seed = 5)
        var t = 3.0
        r.advance(t)
        while (t < 40.0) {
            t += 0.03
            r.advance(t)
        }
        assertTrue(r.exits.size >= 2 && r.exits.size % 2 == 0)
        for (i in 0 until r.exits.size / 2) {
            assertTrue(r.exits[2 * i] in 0.0..370.0)
            assertTrue(r.exits[2 * i + 1] > 0.0)
        }
    }

    private fun fullyWet(w: Double, h: Double, water: Byte): WetMap {
        val cols = (w * 2.5).toInt()
        val rows = (h * 2.5).toInt()
        return WetMap(cols, rows, 2.5, ByteArray(cols * rows) { water }, 1, 1, ByteArray(1), ByteArray(1), 0)
    }

    private fun biggestGrowth(wet: WetMap?): Double {
        val r = WetRunners(width, height, 0.8, seed = 6, wet = wet)
        var best = 0.0
        var t = 0.0
        while (t < 20.0) {
            t += 0.05
            r.advance(t)
            for (d in r.runners) if (!d.fast && d.state != WetRunner.SWELL) best = maxOf(best, d.radius / d.size)
        }
        return best
    }

    @Test
    fun dropsPickUpWaterOnTheWayAndGrowAtMostToTheLimit() {
        val dry = biggestGrowth(null)
        val empty = biggestGrowth(fullyWet(width, height, 0))
        val wet = biggestGrowth(fullyWet(width, height, -1))
        assertTrue("$dry", dry <= 1.0 + 1e-9)
        assertEquals(dry, empty, 1e-9)
        assertTrue("$wet", wet > 1.2 && wet <= 1.7 + 1e-9)
    }

    @Test
    fun pathsAreRecordedOnlyWhileTracingAndGoDownOnly() {
        val off = run(0.8, 20.0)
        assertTrue("без слежения пути не пишутся", off.path.isEmpty())
        val r = WetRunners(width, height, 0.8)
        r.tracing = true
        var t = 3.0
        r.advance(t)
        assertTrue("прогрев не пишет путей", r.path.isEmpty())
        var segments = 0
        while (t < 33.0) {
            t += 0.03
            r.advance(t)
            var i = 0
            while (i + 4 < r.path.size) {
                assertTrue("только вниз", r.path[i + 3] > r.path[i + 1])
                assertTrue("ширина следа положительна", r.path[i + 4] >= 0.0)
                segments++
                i += 5
            }
            r.path.clear()
        }
        assertTrue("за 30 с есть пути: $segments", segments > 20)
    }
}
