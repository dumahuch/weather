package io.github.dumahuch.pogodaapp.sky

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.min

/**
 * Нижние пределы стекла (0.8.148): у новых стёкол плёнка тоньше макетной, но там, где текст требует, стекло по-прежнему
 * уплотняется до контраста 4,5. Проверка на всех небах эталона, при тёмном и светлом тексте.
 */
class GlassFloorsTest {

    private val golden = SkyTestData.golden()

    @Test
    fun mockupFloorsKeepTheGoldenPalette() {
        val g = golden.first()
        val q = SkyTheme.scores(g.backdrops())
        val byDefault = SkyTheme.palette(q, 0.0)
        val mockup = SkyTheme.palette(q, 0.0, GlassFloors.Mockup)
        assertEquals(byDefault.glass.alpha, mockup.glass.alpha, 0.0)
        assertEquals(byDefault.buttonBackground.alpha, mockup.buttonBackground.alpha, 0.0)
    }

    @Test
    fun thinnerGlassStillReadsWhereTheMockupDid() {
        for (floors in listOf(GlassFloors.ColorKept, GlassFloors.Thin)) {
            for (g in golden) {
                val q = SkyTheme.scores(g.backdrops())
                for (k in listOf(0.0, 1.0)) {
                    val mockup = SkyTheme.palette(q, k)
                    val p = SkyTheme.palette(q, k, floors)
                    val label = "${g.label} k=$k $floors"
                    assertTrue("$label стекло не плотнее макетного", p.glass.alpha <= mockup.glass.alpha + 1e-9)
                    assertTrue("$label не ниже предела", p.glass.alpha >= floors.cards - 1e-9)
                    assertTrue(
                        "$label контраст карточек ${p.contrast.cards}",
                        p.contrast.cards >= min(SkyTheme.TARGET, mockup.contrast.cards) - 0.02,
                    )
                    assertTrue(
                        "$label контраст кнопок ${p.contrast.buttons}",
                        p.contrast.buttons >= min(SkyTheme.TARGET, mockup.contrast.buttons) - 0.02,
                    )
                }
            }
        }
    }

    @Test
    fun colourKeptIsTheClearestGlass() {
        for (g in golden) {
            val q = SkyTheme.scores(g.backdrops())
            val kept = SkyTheme.palette(q, 0.0, GlassFloors.ColorKept)
            val thin = SkyTheme.palette(q, 0.0, GlassFloors.Thin)
            assertTrue(g.label, kept.glass.alpha <= thin.glass.alpha + 1e-9)
        }
    }
}
