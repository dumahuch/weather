package io.github.dumahuch.pogodaapp.sky

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Поверхности внутри стекла: значения системы (claude/design-system.md, раздел 1) и их порядок. */
class SurfaceVeilTest {

    @Test
    fun valuesMatchTheDesignSystemAtBothEnds() {
        assertEquals(0.12, SurfaceVeil.nested(0.0), 1e-12)
        assertEquals(0.08, SurfaceVeil.nested(1.0), 1e-12)
        assertEquals(0.24, SurfaceVeil.selected(0.0), 1e-12)
        assertEquals(0.15, SurfaceVeil.selected(1.0), 1e-12)
        assertEquals(0.50, SurfaceVeil.selectedLine(0.0), 1e-12)
        assertEquals(0.30, SurfaceVeil.selectedLine(1.0), 1e-12)
    }

    @Test
    fun selectedIsAlwaysLighterThanNestedAndFadesTowardNight() {
        for (smoke in listOf(0.0, 0.25, 0.5, 0.75, 1.0)) {
            assertTrue("выбранное плотнее вложенного при $smoke", SurfaceVeil.selected(smoke) > SurfaceVeil.nested(smoke))
        }
        assertTrue(SurfaceVeil.nested(0.5) in SurfaceVeil.NESTED_NIGHT..SurfaceVeil.NESTED_DAY)
        assertTrue(SurfaceVeil.selected(0.5) in SurfaceVeil.SELECTED_NIGHT..SurfaceVeil.SELECTED_DAY)
    }
}
