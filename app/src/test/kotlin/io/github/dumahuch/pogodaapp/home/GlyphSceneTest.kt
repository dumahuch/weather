package io.github.dumahuch.pogodaapp.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import io.github.dumahuch.pogodaapp.weather.Condition

class GlyphSceneTest {

    private val small = Condition.entries.flatMap { c ->
        listOf(true, false).flatMap { day ->
            listOf(true, false).flatMap { wet -> listOf(true, false).map { drizzle -> GlyphScenes.small(c, day, wet, drizzle = drizzle) } }
        }
    }

    private val all = HeroIcon.entries.map { it to GlyphScenes.of(it) } +
        listOf(true, false).map { null to GlyphScenes.clear(it) } +
        small.map { null to it }

    @Test
    fun everyIconFitsTheSquare() {
        for ((icon, scene) in all) {
            assertTrue("$icon: низ ${scene.bottom}", scene.bottom <= 24f)
            scene.front?.let {
                assertTrue("$icon: облако слева", it.left >= 0f)
                assertTrue("$icon: облако справа", it.right <= 24f)
                assertTrue("$icon: облако сверху", it.top >= 0f)
            }
        }
    }

    @Test
    fun theCloudIsWiderThanTallAndItsHeadIsLeftOfCentre() {
        val width = CloudShape.RIGHT - CloudShape.LEFT
        val height = CloudShape.BOTTOM - CloudShape.TOP
        assertEquals(1.48f, width / height, 0.05f)
        val head = CloudShape.circles.maxBy { it.r }
        assertTrue("голова левее середины", head.x < (CloudShape.LEFT + CloudShape.RIGHT) / 2)
    }

    @Test
    fun theCloudBoundsMatchItsCirclesAndBase() {
        assertEquals(CloudShape.TOP, CloudShape.circles.minOf { it.y - it.r }, 1e-4f)
        assertEquals(CloudShape.LEFT, CloudShape.circles.minOf { it.x - it.r }, 1e-4f)
        assertEquals(CloudShape.RIGHT, CloudShape.circles.maxOf { it.x + it.r }, 1e-4f)
        assertEquals(CloudShape.BOTTOM, CloudShape.base.bottom, 0f)
    }

    @Test
    fun rainHangsBelowTheCloudInShortDashes() {
        for (icon in listOf(HeroIcon.Rain, HeroIcon.RainWind)) {
            val scene = GlyphScenes.of(icon)
            val rain = scene.parts.filterIsInstance<GlyphPart.Rain>().single()
            for (d in rain.dashes) assertTrue("$icon: штрих короткий", d.y2 - d.y1 < 3f)
            assertTrue("$icon: свисает ниже облака", rain.bottom > scene.cloudBottom + 4f)
        }
        val plain = GlyphScenes.of(HeroIcon.Rain)
        assertTrue("начинается за облаком", plain.parts.filterIsInstance<GlyphPart.Rain>().single().dashes.minOf { it.y1 } < plain.cloudBottom)
    }

    @Test
    fun windStandsRightOfTheRainAndSnowAndDoesNotTouchThem() {
        for (icon in listOf(HeroIcon.RainWind, HeroIcon.SnowWind, HeroIcon.DrizzleWind)) {
            val scene = GlyphScenes.of(icon)
            val wind = scene.parts.filterIsInstance<GlyphPart.Wind>().single()
            val edge = scene.parts.maxOf { part ->
                when (part) {
                    is GlyphPart.Rain -> part.dashes.maxOf { maxOf(it.x1, it.x2) } + GlyphPart.DASH_WIDTH / 2
                    is GlyphPart.Star -> part.x + part.r + part.width / 2
                    is GlyphPart.Drops -> part.dots.maxOf { it.first } + GlyphPart.DOT_R
                    else -> 0f
                }
            }
            assertTrue("$icon: осадки до $edge", edge < wind.strokes.minOf { it.fromX } - GlyphPart.WIND_WIDTH / 2)
            assertTrue("$icon: ветер в квадрате", wind.strokes.all { it.cx + it.r + GlyphPart.WIND_WIDTH / 2 <= 24f })
        }
    }

    @Test
    fun drizzleIsDotsWellBelowTheCloudAndApartFromEachOtherAndTheWind() {
        // Контур мелкого значка: линия 1,7, вокруг облака стирается 1,2 толщины, точка растёт с линией.
        val width = 1.7f
        val erased = 1.2f * width
        val r = GlyphPart.DOT_R * width / GlyphPart.DASH_WIDTH
        for (icon in listOf(HeroIcon.Drizzle, HeroIcon.DrizzleWind)) {
            val scene = GlyphScenes.of(icon)
            val drops = scene.parts.filterIsInstance<GlyphPart.Drops>().single()
            assertTrue("$icon: штрихов дождя нет", scene.parts.none { it is GlyphPart.Rain })
            for ((x, y) in drops.dots) {
                assertTrue("$icon: точка $x не в зазоре облака", y - r > scene.cloudBottom + erased)
                assertTrue("$icon: точка $x в квадрате", x - r >= 0f && x + r <= 24f && y + r <= 24f)
            }
            for (a in drops.dots) for (b in drops.dots) if (a !== b) {
                assertTrue("$icon: точки не сливаются", hypot(a.first - b.first, a.second - b.second) > 2 * r + 1f)
            }
            scene.parts.filterIsInstance<GlyphPart.Wind>().singleOrNull()?.let { wind ->
                for ((x, y) in drops.dots) for (st in wind.strokes) {
                    val nearestX = x.coerceIn(st.fromX, st.toX)
                    assertTrue("$icon: точка $x не касается ветра", hypot(x - nearestX, y - st.y) > r + GlyphPart.WIND_WIDTH / 2 + 0.3f)
                }
            }
        }
        assertEquals(GlyphScenes.of(HeroIcon.Drizzle).parts, GlyphScenes.small(Condition.Rain, isDay = true, wet = false, drizzle = true).parts)
        assertEquals(GlyphScenes.of(HeroIcon.Rain).parts, GlyphScenes.small(Condition.Rain, isDay = true, wet = false).parts)
    }

    @Test
    fun cloudsAreAlignedByTheBottomOfTheFrontCloud() {
        for (icon in HeroIcon.entries) {
            val scene = GlyphScenes.of(icon)
            val front = scene.front
            if (front != null) assertEquals(front.bottom, glyphCloudBottom(icon), 0f)
            else assertEquals(scene.bottom, glyphCloudBottom(icon), 0f)
        }
    }

    @Test
    fun overcastHasASmallerCloudBehindAndHigher() {
        val scene = GlyphScenes.of(HeroIcon.Clouds)
        val back = scene.parts.filterIsInstance<GlyphPart.BackCloud>().single().place
        val front = scene.front!!
        assertTrue(back.k < front.k)
        assertTrue(back.top < front.top)
    }

    @Test
    fun stormWithRainKeepsTheRainLeftOfTheBoltAndNoneOnTheRight() {
        val dry = GlyphScenes.of(HeroIcon.Storm).parts.filterIsInstance<GlyphPart.Bolt>().single()
        val wet = GlyphScenes.of(HeroIcon.StormRain)
        val bolt = wet.parts.filterIsInstance<GlyphPart.Bolt>().single()
        val rain = wet.parts.filterIsInstance<GlyphPart.Rain>().single()
        assertTrue("молния сдвинута вправо", bolt.points.minOf { it.first } > dry.points.minOf { it.first })
        val boltLeft = bolt.points.minOf { it.first }
        // Справа от молнии штрихов нет (решение Димы 08.11.2026), слева два ряда.
        assertTrue("штрихи только слева", rain.dashes.all { maxOf(it.x1, it.x2) < boltLeft })
        assertTrue("штрихи свисают ниже облака", rain.bottom > wet.cloudBottom + 3f)
    }

    @Test
    fun smallFogIsACloudWithTwoBars() {
        val scene = GlyphScenes.small(Condition.Fog, isDay = true, wet = false)
        assertTrue("у мелкого тумана есть облако", scene.front != null)
        assertEquals(2, scene.parts.filterIsInstance<GlyphPart.Fog>().single().bars.size)
    }

    @Test
    fun smallClearSkyIsTheSunWithRaysByDayAndTheMoonByNight() {
        assertTrue(GlyphScenes.small(Condition.Clear, true, false).parts.single().let { it is GlyphPart.Sun && it.rays })
        assertTrue(GlyphScenes.small(Condition.Clear, false, false).parts.single() is GlyphPart.Moon)
    }

    @Test
    fun smallStormFollowsThePrecipitationFlag() {
        val dry = GlyphScenes.small(Condition.Storm, true, wet = false)
        val wet = GlyphScenes.small(Condition.Storm, true, wet = true)
        assertTrue(dry.parts.none { it is GlyphPart.Rain })
        assertTrue(wet.parts.any { it is GlyphPart.Rain })
    }

    @Test
    fun compactSnowflakesStayClearOfTheCloudLineAndOfEachOther() {
        val scene = GlyphScenes.small(Condition.Snow, isDay = true, wet = false, compact = true)
        val stars = scene.parts.filterIsInstance<GlyphPart.Star>()
        assertEquals(3, stars.size)
        val cloudLine = scene.cloudBottom + 1.7f / 2f
        for (star in stars) {
            assertTrue("снежинка задевает линию облака", star.y - star.r - star.width * 1.7f / 1.5f / 2f > cloudLine + 0.5f)
            assertTrue("снежинка вышла за низ", star.bottom <= 24f)
        }
        for (a in stars) for (b in stars) if (a !== b) {
            val gap = kotlin.math.hypot(a.x - b.x, a.y - b.y) - a.r - b.r - (a.width + b.width) / 2f
            assertTrue("снежинки слиплись: $gap", gap > 0.8f)
        }
    }

    @Test
    fun largeSnowKeepsTheOriginalPicture() {
        assertEquals(GlyphScenes.of(HeroIcon.Snow).parts, GlyphScenes.small(Condition.Snow, isDay = true, wet = false).parts)
    }
}
