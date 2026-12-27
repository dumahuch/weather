package io.github.dumahuch.pogodaapp.sky

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Неподвижные капли мокрого стекла: доля воды по силе дождя, размеры, ключи жизни, повторяемость. */
class WetGlassMapTest {

    private val width = 410.0
    private val height = 890.0

    private fun wetShare(map: WetMap): Double = map.water.count { it.toInt() != 0 }.toDouble() / map.water.size

    @Test
    fun heavierRainWetsMoreGlassWithMoreDrops() {
        val light = WetGlassMap.generate(width, height, 0.0)
        val heavy = WetGlassMap.generate(width, height, 1.0)
        assertTrue("${wetShare(light)} < ${wetShare(heavy)}", wetShare(light) < wetShare(heavy))
        assertTrue(light.drops > 1000)
        assertTrue(heavy.drops > light.drops)
        // Мокро не меньше половины цели и не больше цели с запасом на неровные края.
        for ((map, s) in listOf(light to 0.0, heavy to 1.0)) {
            val share = wetShare(map)
            assertTrue("$share", share > WetGlassMap.coverage(s) * 0.5 && share < WetGlassMap.coverage(s) * 1.6)
        }
    }

    @Test
    fun mostDropsAreSmallAndFewAreBig() {
        val top = WetGlassMap.maxRadius(0.6)
        val radii = List(10_000) { WetGlassMap.radius(it / 10_000.0, top) }
        assertTrue(radii.all { it in 0.449..top + 1e-9 })
        val small = radii.count { it < 1.0 }
        val big = radii.count { it > 2.5 }
        assertTrue("$small", small > 6_000)
        assertTrue("$big", big in 1..600)
        assertTrue(WetGlassMap.maxRadius(1.0) > WetGlassMap.maxRadius(0.0))
    }

    @Test
    fun bigDropsAreFlatterThanSmallOnes() {
        assertTrue(WetGlassMap.height(4.0) / 4.0 < WetGlassMap.height(0.5) / 0.5 + 1e-9)
        assertTrue(WetGlassMap.height(10.0) <= WetGlassMap.MAX_HEIGHT_DP)
    }

    @Test
    fun calmRainScattersFewDropsOnTheGlassAndEachDropHasItsMoment() {
        assertEquals(0.15, WetGlassMap.scatter(0.0), 1e-9)
        assertEquals(1.0, WetGlassMap.scatter(60.0), 1e-9)
        val calm = WetGlassMap.generate(200.0, 300.0, 0.6, share = WetGlassMap.scatter(5.0))
        val windy = WetGlassMap.generate(200.0, 300.0, 0.6, share = WetGlassMap.scatter(50.0))
        assertTrue(wetShare(calm) < wetShare(windy) * 0.3)
        for (row in 0 until windy.rows) for (col in 0 until windy.cols) {
            if (windy.water[row * windy.cols + col].toInt() == 0) continue
            assertTrue((windy.order[row * windy.cols + col].toInt() and 0xFF) != 0)
        }
        assertTrue(windy.order.map { it.toInt() and 0xFF }.filter { it != 0 }.toSet().size > 100)
    }

    @Test
    fun everyWetCellAndItsDryNeighboursHaveALifeKey() {
        // Край капли сглаживается на соседние клетки: без ключа там оставались рамочки и уголки невидимых капель.
        val map = WetGlassMap.generate(200.0, 300.0, 0.6)
        for (row in 1 until map.rows - 1) for (col in 1 until map.cols - 1) {
            if (map.water[row * map.cols + col].toInt() == 0) continue
            for (r in row - 1..row + 1) for (c in col - 1..col + 1) {
                assertTrue("$c,$r", (map.keys[r * map.cols + c].toInt() and 0xFF) != 0)
            }
        }
        val keys = map.keys.map { it.toInt() and 0xFF }.filter { it != 0 }.toSet()
        assertTrue(keys.size > 50)
        assertTrue(WetGlassMap.PERSISTENT_KEY in WetGlassMap.generate(width, height, 1.0).keys.map { it.toInt() and 0xFF })
    }

    /** Связные пятна воды (4 соседа): границы в клетках и число клеток. */
    private fun blobs(map: WetMap): List<IntArray> {
        val seen = BooleanArray(map.water.size)
        val out = ArrayList<IntArray>()
        val stack = ArrayDeque<Int>()
        for (start in map.water.indices) {
            if (seen[start] || map.water[start].toInt() == 0) continue
            var c0 = Int.MAX_VALUE; var c1 = -1; var r0 = Int.MAX_VALUE; var r1 = -1; var count = 0
            seen[start] = true
            stack.addLast(start)
            while (stack.isNotEmpty()) {
                val i = stack.removeLast()
                val c = i % map.cols
                val r = i / map.cols
                c0 = minOf(c0, c); c1 = maxOf(c1, c); r0 = minOf(r0, r); r1 = maxOf(r1, r); count++
                for ((nc, nr) in listOf(c - 1 to r, c + 1 to r, c to r - 1, c to r + 1)) {
                    if (nc !in 0 until map.cols || nr !in 0 until map.rows) continue
                    val j = nr * map.cols + nc
                    if (!seen[j] && map.water[j].toInt() != 0) { seen[j] = true; stack.addLast(j) }
                }
            }
            out += intArrayOf(c1 - c0 + 1, r1 - r0 + 1, count)
        }
        return out
    }

    @Test
    fun someDropsAreMergedIntoOddOblongShapes() {
        val share = { s: Double ->
            val big = blobs(WetGlassMap.generate(300.0, 500.0, s)).filter { it[2] >= 60 }
            // Одиночная капля почти круглая (с хвостом до 1:1,3), слитая вытянута или с перемычкой.
            big.count { maxOf(it[0], it[1]).toDouble() / minOf(it[0], it[1]) > 1.6 }.toDouble() / big.size
        }
        assertTrue("${share(0.5)}", share(0.5) > 0.04)
        assertTrue(WetGlassMap.mergeShare(1.0) > WetGlassMap.mergeShare(0.0))
        assertTrue(WetGlassMap.mergeShare(0.0) in 0.05..0.4 && WetGlassMap.mergeShare(1.0) < 0.5)
    }

    @Test
    fun wetAtReadsTheDepthOfTheWaterAndZeroOutside() {
        val map = WetGlassMap.generate(100.0, 100.0, 0.8)
        val i = map.water.indexOfFirst { it.toInt() != 0 }
        val x = (i % map.cols + 0.5) / map.texelsPerDp
        val y = (i / map.cols + 0.5) / map.texelsPerDp
        assertEquals((map.water[i].toInt() and 0xFF) / 255.0, map.wetAt(x, y), 1e-9)
        assertEquals(0.0, map.wetAt(-1.0, 5.0), 0.0)
        assertEquals(0.0, map.wetAt(5.0, 1e6), 0.0)
    }

    @Test
    fun theSameSeedGivesTheSameGlass() {
        val a = WetGlassMap.generate(200.0, 300.0, 0.4)
        val b = WetGlassMap.generate(200.0, 300.0, 0.4)
        assertArrayEquals(a.water, b.water)
        assertTrue(!a.water.contentEquals(WetGlassMap.generate(200.0, 300.0, 0.4, seed = 2).water))
    }

    @Test
    fun gridMatchesTheSizeAndTinyGlassStillWorks() {
        val map = WetGlassMap.generate(100.0, 40.0, 0.5)
        assertEquals(250, map.cols)
        assertEquals(100, map.rows)
        assertEquals(map.water.size, map.keys.size)
        assertEquals(map.water.size, map.order.size)
        val tiny = WetGlassMap.generate(1.0, 1.0, 0.5)
        assertEquals(tiny.cols * tiny.rows, tiny.water.size)
    }
}
