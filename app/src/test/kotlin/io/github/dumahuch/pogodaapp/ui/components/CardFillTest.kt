package io.github.dumahuch.pogodaapp.ui.components

import androidx.compose.ui.graphics.Color
import io.github.dumahuch.pogodaapp.settings.CardFill
import io.github.dumahuch.pogodaapp.sky.GlassFloors
import io.github.dumahuch.pogodaapp.ui.PogodaPalette
import io.github.dumahuch.pogodaapp.ui.mixWith
import io.github.dumahuch.pogodaapp.ui.surfaceNested
import io.github.dumahuch.pogodaapp.ui.surfaceSelected
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Заливка карточек: стекло берёт цвета неба, плита свои, на светлой плите вложенное темнее, а не светлее. */
class CardFillTest {

    private val sky = PogodaPalette.Neutral.copy(ink = Color(244, 247, 251), darkInk = false, smoke = 1f)

    @Test
    fun glassKeepsTheSkyColours() {
        assertSame(sky, sky.forCards(CardFill.Glass))
        assertSame(sky, sky.forCards(CardFill.GlassThin))
        assertTrue(CardFill.Glass.isGlass && CardFill.GlassThin.isGlass)
        assertFalse(CardFill.SolidLight.isGlass || CardFill.SolidDark.isGlass)
        assertEquals(GlassFloors.ColorKept, CardFill.Glass.floors)
        assertEquals(GlassFloors.Thin, CardFill.GlassThin.floors)
        assertFalse(Glass.flat(sky).solid)
    }

    @Test
    fun platesAreOpaqueWithTheirOwnText() {
        val light = sky.forCards(CardFill.SolidLight)
        val dark = sky.forCards(CardFill.SolidDark)
        assertTrue(light.solid && dark.solid)
        assertTrue(light.darkInk)
        assertFalse(dark.darkInk)
        for (p in listOf(light, dark)) {
            assertEquals(1f, p.glass.alpha, 0f)
            assertEquals(1f, p.buttonBackground.alpha, 0f)
            assertEquals(1f, p.glassAlert.alpha, 0f)
        }
        assertTrue(Glass.flat(light).solid)
        // Плита одна и та же при любом небе: цвета не пересчитываются.
        assertSame(light, PogodaPalette.Neutral.forCards(CardFill.SolidLight))
    }

    @Test
    fun nestedSurfacesOnTheLightPlateAreTintedWithInkNotWhite() {
        val light = sky.forCards(CardFill.SolidLight)
        assertEquals(light.ink.copy(alpha = light.surfaceNested().alpha), light.surfaceNested())
        assertTrue(light.surfaceSelected().alpha > light.surfaceNested().alpha)
        val dark = sky.forCards(CardFill.SolidDark)
        assertEquals(Color.White.copy(alpha = dark.surfaceNested().alpha), dark.surfaceNested())
    }

    @Test
    fun mixingKeepsThePlateFlagOfTheNearerPalette() {
        val light = sky.forCards(CardFill.SolidLight)
        assertTrue(sky.mixWith(light, 0.7f).solid)
        assertFalse(sky.mixWith(light, 0.3f).solid)
    }
}
