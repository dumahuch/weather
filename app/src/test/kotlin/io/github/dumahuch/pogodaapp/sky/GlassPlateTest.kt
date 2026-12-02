package io.github.dumahuch.pogodaapp.sky

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Непрозрачная плита вместо стекла: текст читается на любом небе, светлая с тёмным текстом, тёмная со светлым. */
class GlassPlateTest {

    @Test
    fun `secondary text keeps small text contrast on both plates and on their nested surfaces`() {
        for (dark in listOf(false, true)) {
            val p = GlassPlate.palette(dark)
            val label = if (dark) "тёмная" else "светлая"
            assertTrue("$label: карточки ${p.contrast.cards}", p.contrast.cards >= SkyTheme.TARGET)
            assertTrue("$label: S2 ${p.contrast.nested}", p.contrast.nested >= SkyTheme.TARGET)
            assertTrue("$label: S3 ${p.contrast.selected}", p.contrast.selected >= SkyTheme.TARGET)
            assertTrue("$label: основной текст ${p.contrast.info}", p.contrast.info >= 7.0)
        }
    }

    @Test
    fun `plates are opaque and text matches the plate`() {
        val light = GlassPlate.palette(dark = false)
        val dark = GlassPlate.palette(dark = true)
        for (p in listOf(light, dark)) {
            assertEquals(1.0, p.glass.alpha, 0.0)
            assertEquals(1.0, p.glassAlert.alpha, 0.0)
            assertEquals(1.0, p.buttonBackground.alpha, 0.0)
        }
        assertTrue(light.darkInk)
        assertEquals(SkyTheme.INK_DARK, light.ink)
        assertFalse(dark.darkInk)
        assertEquals(SkyTheme.INK_LIGHT, dark.ink)
        assertEquals(0.0, light.smoke, 0.0)
        assertEquals(1.0, dark.smoke, 0.0)
    }

    @Test
    fun `selected tab on the light plate is darker than the plate, not white on white`() {
        val light = GlassPlate.palette(dark = false)
        assertEquals(SkyTheme.INK_DARK, light.buttonOn.rgb)
        assertTrue(GlassPlate.LIGHT_NESTED < GlassPlate.LIGHT_SELECTED)
    }
}
