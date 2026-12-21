package io.github.dumahuch.pogodaapp.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HourColumnWidthTest {
    @Test
    fun keepsUsualWidthWhileNowFits() {
        assertEquals(58f, HourlyGeometry.columnWidth(58f, 44.1f), 0.01f)
    }

    @Test
    fun widensColumnForLongNowLabel() {
        assertEquals(67.3f, HourlyGeometry.columnWidth(58f, 57.3f), 0.01f)
        assertEquals(98.2f, HourlyGeometry.columnWidth(92.8f, 88.2f), 0.01f)
    }

    @Test
    fun ignoresLabelWhenStripHasNoNow() {
        assertEquals(58f, HourlyGeometry.columnWidth(58f, 0f), 0.01f)
    }
}
