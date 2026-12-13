package io.github.dumahuch.pogodaapp.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PageBackTest {
    @Test
    fun `без жеста колода как была`() {
        assertEquals(-0.2f, deckShiftWith(0f, -0.2f), 0f)
        assertEquals(0f, deckAlphaWith(0f, 0f), 0f)
        assertEquals(1f, deckAlphaWith(0f, 1f), 0f)
    }

    @Test
    fun `окно за краем, колода на месте и видна`() {
        assertEquals(0f, deckShiftWith(1f, -0.2f), 0f)
        assertEquals(1f, deckAlphaWith(1f, 0f), 0f)
    }

    @Test
    fun `колода уже на месте жестом не двигается`() {
        assertEquals(0f, deckShiftWith(0.5f, 0f), 0f)
        assertEquals(1f, deckAlphaWith(0.5f, 1f), 0f)
    }

    @Test
    fun `на полпути к трети колода посередине`() {
        assertEquals(-0.1f, deckShiftWith(0.15f, -0.2f), 1e-6f)
        assertEquals(0.5f, deckAlphaWith(0.15f, 0f), 1e-6f)
    }

    @Test
    fun `после трети пути колода уже на месте`() {
        assertEquals(0f, deckShiftWith(0.4f, -0.2f), 0f)
        assertEquals(1f, deckAlphaWith(0.4f, 0f), 0f)
    }

    @Test
    fun `сдвиг колоды в пикселях целый и ровно ноль на месте`() {
        assertEquals(-288, deckOffsetPx(0f, -0.2f, 1440))
        assertEquals(0, deckOffsetPx(1f, -0.2f, 1440))
        assertEquals(0, deckOffsetPx(0.4f, -0.2f, 1440))
        assertEquals(-144, deckOffsetPx(0.15f, -0.2f, 1440))
    }

    @Test
    fun `страница без данных жестом не закрывается`() {
        assertEquals(false, pageOnTop(settingsOpen = false, placesOpen = false, searching = false, hasContent = false, pageOpen = true))
        assertEquals(true, pageOnTop(settingsOpen = false, placesOpen = false, searching = false, hasContent = true, pageOpen = true))
    }

    @Test
    fun `настройки и места закрываются жестом и без данных`() {
        assertEquals(true, pageOnTop(settingsOpen = true, placesOpen = false, searching = false, hasContent = false, pageOpen = false))
        assertEquals(true, pageOnTop(settingsOpen = false, placesOpen = true, searching = false, hasContent = false, pageOpen = false))
        assertEquals(false, pageOnTop(settingsOpen = false, placesOpen = true, searching = true, hasContent = false, pageOpen = false))
    }

    @Test
    fun `страницы закрываются, когда данные были и пропали`() {
        assertEquals(true, dropPagesOnContentLoss(hadContent = true, hasContent = false))
        assertEquals(false, dropPagesOnContentLoss(hadContent = false, hasContent = false))
        assertEquals(false, dropPagesOnContentLoss(hadContent = true, hasContent = true))
    }

    @Test
    fun `колода под страницей не ловит дождь, на экране и при жесте ловит`() {
        assertEquals(true, deckIsLive(0f, 1f))
        assertEquals(false, deckIsLive(0f, 0f))
        assertEquals(false, deckIsLive(0.005f, 0f))
        assertEquals(true, deckIsLive(0.15f, 0f))
        assertEquals(true, deckIsLive(1f, 0f))
    }
}
