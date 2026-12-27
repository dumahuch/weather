package io.github.dumahuch.pogodaapp.sky

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Выбранная поверхность внутри стекла: значения системы (claude/design-system.md, раздел 1). */
class SurfaceVeilTest {

    @Test
    fun valuesMatchTheDesignSystemAtBothEnds() {
        assertEquals(0.24, SurfaceVeil.selected(0.0), 1e-12)
        assertEquals(0.15, SurfaceVeil.selected(1.0), 1e-12)
        assertEquals(0.50, SurfaceVeil.selectedLine(0.0), 1e-12)
        assertEquals(0.30, SurfaceVeil.selectedLine(1.0), 1e-12)
    }

    @Test
    fun selectedFadesTowardNight() {
        assertTrue(SurfaceVeil.selected(0.5) in SurfaceVeil.SELECTED_NIGHT..SurfaceVeil.SELECTED_DAY)
    }
}
