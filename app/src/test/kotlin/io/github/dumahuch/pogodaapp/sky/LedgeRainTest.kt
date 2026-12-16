package io.github.dumahuch.pogodaapp.sky

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Дождь и карточки: удары ближних капель о верхнюю кромку, висящие капли под нижней, падение на карточку ниже. */
class LedgeRainTest {

    private val width = 400.0
    private val height = 900.0
    private val upper = Ledge(1, 20.0, 400.0, 380.0, 560.0, 24.0)
    private val lower = Ledge(2, 20.0, 580.0, 380.0, 700.0, 24.0)

    private fun run(rain: LedgeRain, ledges: List<Ledge>, strength: Double, seconds: Double, each: (Double) -> Unit = {}) {
        val field = RainField.create(strength, width, height)
        var t = 3.0
        while (t < 3.0 + seconds) {
            rain.step(field, 0.1, t, t + 0.03, ledges, strength)
            t += 0.03
            each(t)
        }
    }

    @Test
    fun topIsFlatInTheMiddleLowerAtRoundCornersAndAbsentOutside() {
        assertEquals(400.0, upper.topAt(200.0)!!, 1e-9)
        assertTrue(upper.topAt(22.0)!! > 400.0)
        assertTrue(upper.topAt(22.0)!! > upper.topAt(30.0)!!)
        assertNull(upper.topAt(10.0))
        assertNull(upper.topAt(390.0))
        val capsule = Ledge(3, 0.0, 0.0, 100.0, 40.0, 24.0)
        assertEquals(20.0, capsule.topAt(0.0)!!, 1e-9)
    }

    @Test
    fun theFirstCardInTheColumnStopsTheDrop() {
        val rain = LedgeRain()
        assertEquals(400.0, rain.firstTop(200.0, listOf(lower, upper)), 1e-9)
        assertTrue(rain.firstTop(5.0, listOf(lower, upper)).isInfinite())
    }

    @Test
    fun nearDropsSplashOnTheTopEdgeOfTheFirstCardOnly() {
        val rain = LedgeRain()
        var seen = 0
        run(rain, listOf(upper, lower), 1.0, 6.0) {
            for (s in rain.splashes) {
                if (s.fromDrip) continue
                assertEquals(upper.topAt(s.x)!!, s.y, 1e-6)
                assertTrue(s.vy.all { v -> v < 0 })
                assertTrue(s.life in 0.0..0.4)
            }
            seen = maxOf(seen, rain.splashes.size)
        }
        assertTrue(seen > 0)
        assertTrue(seen <= LedgeRain.MAX_SPLASHES)
        val dry = LedgeRain()
        run(dry, emptyList(), 1.0, 3.0)
        assertTrue(dry.splashes.isEmpty() && dry.drips.isEmpty())
    }

    @Test
    fun heavierRainSplashesMore() {
        fun count(strength: Double): Int {
            val rain = LedgeRain()
            val born = HashSet<LedgeRain.Splash>()
            run(rain, listOf(upper), strength, 10.0) { born.addAll(rain.splashes) }
            return born.size
        }
        assertTrue(count(0.1) < count(1.0))
    }

    @Test
    fun hangingDropsSwellNeckAndFallOntoTheCardBelow() {
        val rain = LedgeRain()
        var dripped = false
        var landedBelow = false
        run(rain, listOf(upper, lower), 1.0, 30.0) {
            for (p in rain.pendants(upper)) assertTrue(p.radius <= p.critical * 1.2)
            for (d in rain.drips) {
                dripped = true
                assertTrue(d.y >= upper.bottom || d.y >= lower.bottom)
            }
            if (rain.splashes.any { s -> s.fromDrip && kotlin.math.abs(s.y - lower.topAt(s.x)!!) < 1e-6 }) landedBelow = true
        }
        assertTrue(dripped)
        assertTrue(landedBelow)
        assertTrue(rain.drips.size <= LedgeRain.MAX_DRIPS)
    }

    @Test
    fun pendantsFollowTheCardAndVanishWithIt() {
        val rain = LedgeRain()
        val first = rain.pendants(upper)
        assertTrue(first.isNotEmpty())
        assertTrue(first.all { it.x in 0.0..upper.width })
        assertTrue(rain.pendants(upper) === first)
        val moved = Ledge(1, 20.0, 100.0, 380.0, 260.0, 24.0)
        assertTrue(rain.pendants(moved) === first)
        val wider = Ledge(1, 0.0, 100.0, 400.0, 260.0, 24.0)
        assertTrue(rain.pendants(wider) !== first)
        run(rain, emptyList(), 0.5, 0.1)
        assertTrue(rain.pendants(upper) !== first)
    }

    @Test
    fun aSlightlyWiderCardKeepsItsDropsWhereTheyHang() {
        // Нижняя панель меняет ширину при смене вкладки: висящие капли не должны вырастать заново в других местах.
        val rain = LedgeRain()
        val narrow = Ledge(5, 100.0, 700.0, 300.0, 760.0, 30.0)
        val before = rain.pendants(narrow)
        val wider = Ledge(5, 90.0, 700.0, 310.0, 760.0, 30.0)
        val after = rain.pendants(wider)
        val kept = before.filter { it.x in 30.0..(narrow.width - 30.0) }
        assertTrue(kept.all { k -> after.any { it === k } })
        assertTrue(after.all { it.x in 30.0..(wider.width - 30.0) })
        val narrowAgain = rain.pendants(narrow)
        assertTrue(narrowAgain.isNotEmpty())
        assertTrue(narrowAgain.all { it.x in 30.0..(narrow.width - 30.0) })
    }

    @Test
    fun freshnessIsMeasuredFromTheLastRunSoAPauseDoesNotExpireCards() {
        val window = 500_000_000L
        // обычный ход: прошлый шаг 16 мс назад, окно почти то же, что от «сейчас»
        assertEquals(1_000_000_000L - 16_000_000L - window, freshSince(984_000_000L, 1_000_000_000L, window))
        // переход длился 2 с: карточка, отмеченная перед ним, остаётся свежей
        val seenBeforePause = 990_000_000L
        assertTrue(seenBeforePause >= freshSince(1_000_000_000L, 3_000_000_000L, window))
        // первый шаг: мерим от «сейчас»
        assertEquals(1_000_000_000L - window, freshSince(0L, 1_000_000_000L, window))
    }

    @Test
    fun stoppedClockChangesNothing() {
        val rain = LedgeRain()
        val field = RainField.create(1.0, width, height)
        rain.step(field, 0.0, 3.0, 3.0, listOf(upper), 1.0)
        rain.step(field, 0.0, 3.0, 2.0, listOf(upper), 1.0)
        assertTrue(rain.splashes.isEmpty() && rain.drips.isEmpty())
    }

    @Test
    fun waterRunningOffTheGlassFeedsTheNearestHangingDrop() {
        val rain = LedgeRain()
        val sites = rain.pendants(upper)
        val near = sites.minByOrNull { kotlin.math.abs(it.x - 100.0) }!!
        val before = near.volume
        rain.drain(upper, upper.left + 100.0, 2.0)
        assertEquals(before + 8.0 * LedgeRain.DRAIN_SHARE, near.volume, 1e-9)
    }

    @Test
    fun freshSplashesKnowTheirCard() {
        val rain = LedgeRain()
        var any = false
        run(rain, listOf(upper), 1.0, 3.0) {
            for (s in rain.fresh) {
                assertEquals(upper.id, s.ledge)
                any = true
            }
        }
        assertTrue(any)
    }

    private fun manyCards(count: Int): List<List<LedgeRain.Pendant>> {
        val rain = LedgeRain()
        return (1..count).map { rain.pendants(Ledge(it.toLong(), 20.0, 400.0, 380.0, 560.0, 24.0)) }
    }

    @Test
    fun hangingDropsAreSpacedUnevenlyAndNeverOverlap() {
        val gaps = ArrayList<Double>()
        for (sites in manyCards(40)) {
            sites.zipWithNext().forEach { (a, b) ->
                val gap = b.x - a.x
                gaps += gap
                assertTrue("слиплись: $gap", gap >= a.critical + b.critical)
            }
        }
        val mean = gaps.average()
        val spread = kotlin.math.sqrt(gaps.sumOf { (it - mean) * (it - mean) } / gaps.size)
        // Ровная расстановка даёт разброс близко к нулю; здесь промежутки заметно гуляют, есть и грозди, и пустоты.
        assertTrue("разброс ${spread / mean}", spread / mean > 0.45)
        assertTrue(gaps.min() < 0.3 * mean && gaps.max() > 1.8 * mean)
    }

    @Test
    fun hangingDropsDifferInSizePaceAndNeck() {
        val sites = manyCards(40).flatten()
        assertTrue(sites.all { it.critical in LedgeRain.MIN_CRITICAL..LedgeRain.MAX_CRITICAL })
        assertTrue(sites.maxOf { it.critical } / sites.minOf { it.critical } > 1.8)
        assertTrue(sites.all { it.neckTime in LedgeRain.MIN_NECK_TIME..LedgeRain.MAX_NECK_TIME })
        assertTrue(sites.maxOf { it.neckTime } - sites.minOf { it.neckTime } > 0.1)
        assertTrue(sites.maxOf { it.pace } / sites.minOf { it.pace } > 2.0)
        // Мелких больше, чем крупных.
        val middle = (LedgeRain.MIN_CRITICAL + LedgeRain.MAX_CRITICAL) / 2
        assertTrue(sites.count { it.critical < middle } > sites.count { it.critical >= middle })
    }

    @Test
    fun afterDetachingOnlyASmallBeadRemainsAndDrawsBackToTheEdge() {
        val rain = LedgeRain()
        val site = rain.pendants(upper).first()
        site.volume = site.critical * site.critical * site.critical * 1.01
        val field = RainField.create(1.0, width, height)
        var t = 3.0
        while (rain.drips.isEmpty() && t < 5.0) {
            rain.step(field, 0.1, t, t + 0.03, listOf(upper), 1.0)
            t += 0.03
            if (site.neck >= 0) assertTrue(site.stretch in 0.0..1.0)
        }
        assertTrue(rain.drips.isNotEmpty())
        assertTrue("остаток ${site.radius}", site.radius <= site.critical * 0.37)
        assertEquals(-1.0, site.neck, 0.0)
        assertEquals(0.0, site.stretch, 0.0)
        assertTrue(site.settled < 0.5)
        repeat(8) {
            rain.step(field, 0.1, t, t + 0.03, listOf(upper), 1.0)
            t += 0.03
        }
        assertEquals(1.0, site.settled, 1e-9)
    }
}
