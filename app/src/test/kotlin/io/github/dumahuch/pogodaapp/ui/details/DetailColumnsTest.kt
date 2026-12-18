package io.github.dumahuch.pogodaapp.ui.details

import org.junit.Assert.assertEquals
import org.junit.Test

/** Сколько плиток в ряд на «Подробно»: от ширины окна и шрифта, а не от модели телефона. */
class DetailColumnsTest {

    @Test
    fun phoneWithNormalFontHasTwoColumns() {
        assertEquals(2, detailColumns(320f, 1f))
        assertEquals(2, detailColumns(412f, 1f))
        assertEquals(2, detailColumns(412f, 1.3f))
    }

    @Test
    fun narrowWindowWithBiggerFontHasOneColumn() {
        assertEquals(1, detailColumns(320f, 1.3f))
    }

    @Test
    fun largeFontOnPhoneHasOneColumn() {
        assertEquals(1, detailColumns(412f, 1.5f))
        assertEquals(1, detailColumns(412f, 2f))
    }

    @Test
    fun wideWindowHasMoreColumns() {
        assertEquals(4, detailColumns(600f, 1f))
        assertEquals(4, detailColumns(840f, 1f))
        assertEquals(2, detailColumns(600f, 1.3f))
        assertEquals(2, detailColumns(840f, 2f))
    }
}
