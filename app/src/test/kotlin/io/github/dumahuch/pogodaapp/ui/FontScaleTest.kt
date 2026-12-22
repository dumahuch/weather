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
    fun phoneWidthsKeepOldLayout() {
        for (w in listOf(320f, 360f, 380f, 412f, 599.4f)) {
            assertFalse("$w", isWideWindow(w))
            assertEquals("$w", 1f, hourStripWindowScale(w))
        }
    }

    @Test
    fun wideWindowsGetTwoColumnsAndBiggerStrip() {
        assertTrue(isWideWindow(600f))
        // Ширина окна из пикселей бывает чуть меньше круглой (599,99 на эмуляторе): это всё ещё 600.
        assertTrue(isWideWindow(599.99f))
        assertEquals(WIDE_STRIP_SCALE, hourStripWindowScale(600f))
        assertEquals(WIDE_STRIP_SCALE, hourStripWindowScale(839.4f))
        assertEquals(EXPANDED_STRIP_SCALE, hourStripWindowScale(839.99f))
        assertEquals(EXPANDED_STRIP_SCALE, hourStripWindowScale(840f))
        assertEquals(EXPANDED_STRIP_SCALE, hourStripWindowScale(1200f))
    }

    @Test
    fun hourGlyphsMatchMockupOnWideWindows() {
        assertEquals(1f, hourGlyphWindowScale(412f))
        assertEquals(40f, 24f * hourGlyphWindowScale(600f), 0.01f)
        assertEquals(52f, 24f * hourGlyphWindowScale(840f), 0.01f)
    }

    @Test
    fun twoColumnsOnlyOnWideWindowsWithNormalFont() {
        assertTrue(usesTwoColumns(600f, 1.0f))
        assertTrue(usesTwoColumns(840f, 1.3f))
        assertFalse(usesTwoColumns(840f, 2.0f))
        assertFalse(usesTwoColumns(412f, 1.0f))
    }

    @Test
    fun layoutChangesFromNextPixelStep() {
        assertTrue(isLargeFont(1.5f))
        assertTrue(isLargeFont(2.0f))
        assertEquals(LARGE_STRIP_SCALE, hourStripScale(2.0f))
    }

    @Test
    fun shortMapWindowDependsOnHeightAndFont() {
        assertTrue(isShortMapWindow(390f, 1f))
        assertTrue(isShortMapWindow(640f, 2f))
        assertFalse(isShortMapWindow(640f, 1f))
        assertFalse(isShortMapWindow(780f, 2f))
    }
}
