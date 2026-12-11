package io.github.dumahuch.pogodaapp.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FontScaleTest {

    @Test
    fun layoutStaysUpTo13() {
        assertFalse(isLargeFont(1.0f))
        assertFalse(isLargeFont(1.3f))
        assertEquals(1f, hourStripScale(1.3f))
    }

    @Test
    fun layoutChangesFromNextPixelStep() {
        assertTrue(isLargeFont(1.5f))
        assertTrue(isLargeFont(2.0f))
        assertEquals(LARGE_STRIP_SCALE, hourStripScale(2.0f))
    }
}
