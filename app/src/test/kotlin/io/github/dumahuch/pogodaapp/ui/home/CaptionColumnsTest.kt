package io.github.dumahuch.pogodaapp.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Ширины колонок строки показателей «Главной» (S25 Ultra, 24.12.2026). */
class CaptionColumnsTest {
    @Test
    fun equalThirdsWhileEverythingFits() {
        assertEquals(listOf(100, 100, 100), captionColumns(listOf(60, 90, 100), 300))
    }

    @Test
    fun longWordGetsItsWidthAndTheOthersShareTheRest() {
        assertEquals(listOf(95, 95, 120), captionColumns(listOf(60, 90, 120), 310))
    }

    @Test
    fun aSecondLongItemKeepsItsNeedToo() {
        assertEquals(listOf(80, 110, 120), captionColumns(listOf(60, 110, 120), 310))
    }

    @Test
    fun nothingWhenTheSumDoesNotFit() {
        assertNull(captionColumns(listOf(100, 110, 120), 310))
    }
}
