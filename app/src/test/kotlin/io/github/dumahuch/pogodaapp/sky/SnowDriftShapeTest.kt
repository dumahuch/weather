package io.github.dumahuch.pogodaapp.sky

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Форма сугроба на карточке: высота по силе снега, края тоньше, низ по скруглению. */
class SnowDriftShapeTest {

    @Test
    fun heavierSnowGrowsTheDriftFasterFromFiveToEightSeconds() {
        assertEquals(8.0, SnowDriftShape.growSeconds(0.0), 1e-9)
        assertEquals(5.0, SnowDriftShape.growSeconds(1.0), 1e-9)
        assertEquals(5.0, SnowDriftShape.growSeconds(3.0), 1e-9)
        assertTrue(SnowDriftShape.growSeconds(0.3) > SnowDriftShape.growSeconds(0.6))
    }

    @Test
    fun driftHeightFollowsLyingSnowSnowfallTemperatureAndWind() {
        // Снег только начался: сразу заметный сугроб; лежит много: выше, но не выше предела.
        assertEquals(SnowDriftShape.SNOWING_MIN_DP, SnowDriftShape.targetDp(true, 0.0, -2.0, 1.0), 1e-9)
        assertTrue(SnowDriftShape.targetDp(true, 10.0, -2.0, 1.0) > SnowDriftShape.SNOWING_MIN_DP)
        assertEquals(SnowDriftShape.MAX_HEIGHT_DP, SnowDriftShape.targetDp(true, 60.0, -2.0, 1.0), 1e-9)
        // Снегопад кончился: в мороз лежит, в оттепель тает, без снега ничего.
        assertTrue(SnowDriftShape.targetDp(false, 3.0, -4.0, 1.0) > 0.0)
        assertEquals(0.0, SnowDriftShape.targetDp(false, 3.0, 4.0, 1.0), 0.0)
        assertEquals(0.0, SnowDriftShape.targetDp(false, 0.2, -4.0, 1.0), 0.0)
        // Сильный ветер уносит часть сугроба.
        assertTrue(SnowDriftShape.targetDp(true, 5.0, -4.0, 14.0) < 0.7 * SnowDriftShape.targetDp(true, 5.0, -4.0, 1.0))
        assertTrue(SnowDriftShape.meltDpPerSecond(8.0) > SnowDriftShape.meltDpPerSecond(0.0))
    }

    @Test
    fun windPilesSnowOnTheLeeSideWithACorniceAndBlowsPowderOffInStrongWind() {
        val width = 340.0
        assertEquals(0.0, SnowDriftShape.windSkew(0.5), 0.0)
        assertEquals(1.0, SnowDriftShape.windSkew(8.0), 0.0)
        // Тихо: сугроб симметричный по форме краёв; ветер: подветренный край выше наветренного.
        assertEquals(SnowDriftShape.taper(20.0, width), SnowDriftShape.taper(width - 20.0, width), 1e-9)
        val windward = SnowDriftShape.share(20.0, width, 3, 1.0) / SnowDriftShape.profile(20.0, 3)
        val lee = SnowDriftShape.share(width - 20.0, width, 3, 1.0) / SnowDriftShape.profile(width - 20.0, 3)
        assertTrue("$windward $lee", lee > 2 * windward)
        assertEquals(SnowDriftShape.share(100.0, width, 3, 0.0), SnowDriftShape.profile(100.0, 3) * SnowDriftShape.taper(100.0, width), 1e-9)
        // Козырёк растёт с сугробом и ветром, очень сильный ветер его срывает.
        assertEquals(0.0, SnowDriftShape.corniceDp(10.0, 0.0, 1.0), 0.0)
        assertTrue(SnowDriftShape.corniceDp(10.0, 1.0, 6.0) > 4.0)
        assertTrue(SnowDriftShape.corniceDp(10.0, 1.0, 16.0) < 0.01)
        // Пыль с гребня с 4–5 м/с.
        assertEquals(0.0, SnowDriftShape.powder(3.0), 0.0)
        assertEquals(1.0, SnowDriftShape.powder(10.0), 0.0)
    }

    @Test
    fun theDriftIsThinAtTheEdgesAndFullInTheMiddle() {
        val width = 350.0
        assertEquals(0.12, SnowDriftShape.taper(0.0, width), 1e-9)
        assertEquals(0.12, SnowDriftShape.taper(width, width), 1e-9)
        assertEquals(1.0, SnowDriftShape.taper(width / 2, width), 1e-9)
        assertEquals(SnowDriftShape.taper(30.0, width), SnowDriftShape.taper(width - 30.0, width), 1e-9)
        assertTrue(SnowDriftShape.taper(10.0, width) < SnowDriftShape.taper(30.0, width))
    }

    @Test
    fun aNarrowCardNeverGetsAFullHeightOrANegativeOne() {
        for (x in 0..40) {
            val v = SnowDriftShape.taper(x.toDouble(), 40.0)
            assertTrue("$x $v", v in 0.12..1.0)
        }
    }

    @Test
    fun aNarrowButtonStillGetsFullHeightInTheMiddle() {
        assertEquals(1.0, SnowDriftShape.taper(18.0, 36.0), 1e-9)
        assertTrue(SnowDriftShape.taper(9.0, 36.0) in 0.5..0.9)
        assertEquals(SnowDriftShape.taper(5.0, 36.0), SnowDriftShape.taper(31.0, 36.0), 1e-9)
    }

    @Test
    fun theTopIsUnevenButNeverFlatOrAboveTheLimit() {
        for (seed in 0..20) {
            val values = (0..350).map { SnowDriftShape.profile(it.toDouble(), seed) }
            assertTrue(values.all { it in 0.25..1.0 })
            assertTrue(values.max() - values.min() > 0.1)
        }
    }

    @Test
    fun differentCardsGetDifferentDriftsAndTheSameSeedRepeats() {
        val a = (0..100).map { SnowDriftShape.profile(it.toDouble(), 1) }
        assertEquals(a, (0..100).map { SnowDriftShape.profile(it.toDouble(), 1) })
        assertTrue(a != (0..100).map { SnowDriftShape.profile(it.toDouble(), 2) })
    }

    @Test
    fun theBottomFollowsTheRoundedCorner() {
        val width = 350.0
        val radius = 22.0
        assertEquals(radius, SnowDriftShape.edgeDrop(0.0, width, radius), 1e-9)
        assertEquals(radius, SnowDriftShape.edgeDrop(width, width, radius), 1e-9)
        assertEquals(0.0, SnowDriftShape.edgeDrop(radius, width, radius), 1e-9)
        assertEquals(0.0, SnowDriftShape.edgeDrop(width / 2, width, radius), 1e-9)
        val drops = (0..22).map { SnowDriftShape.edgeDrop(it.toDouble(), width, radius) }
        assertTrue(drops.zipWithNext().all { (a, b) -> a >= b })
    }

    @Test
    fun aSquareCardHasNoDropAndOutsidePointsAreClamped() {
        assertEquals(0.0, SnowDriftShape.edgeDrop(0.0, 100.0, 0.0), 1e-9)
        assertEquals(22.0, SnowDriftShape.edgeDrop(-5.0, 100.0, 22.0), 1e-9)
    }

    @Test
    fun aFullDriftMeltsWithinHalfAMinuteAndFasterInTheWarm() {
        assertTrue(SnowDriftShape.MAX_HEIGHT_DP / SnowDriftShape.meltDpPerSecond(0.0) <= 30.0)
        assertTrue(SnowDriftShape.MAX_HEIGHT_DP / SnowDriftShape.meltDpPerSecond(10.0) <= 10.0)
    }

    @Test
    fun aYoungDriftFadesInInsteadOfAppearingAtOnce() {
        assertEquals(0.0, SnowDriftShape.visibility(0.0), 1e-9)
        assertEquals(1.0, SnowDriftShape.visibility(SnowDriftShape.FADE_IN_DP), 1e-9)
        assertEquals(1.0, SnowDriftShape.visibility(12.0), 1e-9)
        // Первые десятые dp почти не видны, без скачка.
        assertTrue(SnowDriftShape.visibility(0.1) < 0.01)
        assertTrue(SnowDriftShape.visibility(0.25) < 0.05)
        val steps = (0..30).map { SnowDriftShape.visibility(it / 10.0) }
        assertTrue(steps.zipWithNext().all { (a, b) -> b >= a && b - a < 0.08 })
    }
}
