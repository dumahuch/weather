package io.github.dumahuch.pogodaapp.ui.sunmoon

import androidx.compose.ui.graphics.lerp
import io.github.dumahuch.pogodaapp.ui.DataHue
import io.github.dumahuch.pogodaapp.ui.ExtremeTints
import io.github.dumahuch.pogodaapp.forecast.LightPhase
import io.github.dumahuch.pogodaapp.sky.Rgb
import io.github.dumahuch.pogodaapp.sky.contrast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Кривая «Солнце и Луна» (колокол с плоскими хвостами), метки и цвета полосы света. */
class SunMoonShapeTest {

    @Test
    fun bellRisesFromTheEndsToTheTopAndItsTailsLieJustBelowTheHorizon() {
        assertEquals(0f, BellShape.lift(BellShape.LEFT), 1e-4f)
        assertEquals(0f, BellShape.lift(BellShape.RIGHT), 1e-4f)
        assertEquals(1f, BellShape.lift((BellShape.LEFT + BellShape.RIGHT) / 2f), 1e-4f)
        // Хвосты ниже горизонта, но неглубоко, и у краёв карточки почти плоские.
        val edge = BellShape.lift(0f)
        assertTrue("$edge", edge < 0f && edge > -BellShape.TAIL - 1e-4f)
        assertTrue(BellShape.lift(0.05f) - edge < 0.03f)
        // Симметрия и подъём без провалов до вершины.
        assertEquals(BellShape.lift(0.3f), BellShape.lift(0.7f), 1e-4f)
        val rising = (0..50).map { BellShape.lift(it / 100f) }
        assertTrue(rising.zipWithNext().all { (a, b) -> b >= a })
    }

    @Test
    fun markerRunsFromSunriseToSunset() {
        assertEquals(BellShape.LEFT, BellShape.xAt(0f), 1e-6f)
        assertEquals(BellShape.RIGHT, BellShape.xAt(1f), 1e-6f)
        assertEquals(BellShape.RIGHT, BellShape.xAt(1.5f), 1e-6f)
    }

    @Test
    fun markerIconsReadOnTheirFill() {
        val suns = listOf(DataHue.Sun.day, DataHue.Sun.night).flatMap { pair -> (0..10).map { lerp(pair.from, pair.to, it / 10f) } }
        for (fill in suns + rgb(SunMoonColors.MOON_FILL)) {
            val ratio = ExtremeTints.contrastRatio(markerInk(fill), fill)
            assertTrue("значок на $fill: $ratio", ratio >= 3f)
        }
        // Метка луны в белом ободке отличается от него.
        assertTrue(contrast(Rgb.hex(SunMoonColors.MOON_FILL), Rgb.White) >= 3.0)
    }

    @Test
    fun neighbouringLightPhasesAreDistinguishable() {
        val colors = LightPhase.entries.map { Rgb.hex(SunMoonColors.of(it)) }
        colors.zipWithNext().forEach { (a, b) -> assertTrue("${contrast(a, b)}", contrast(a, b) >= 1.25) }
    }

    @Test
    fun runsGroupEqualNeighboursAndTheStripBlendsSmoothlyInOrder() {
        val phases = listOf(LightPhase.Night, LightPhase.Night, LightPhase.Blue, LightPhase.Golden, LightPhase.Golden, LightPhase.Day)
        assertEquals(
            listOf(LightPhase.Night to 0..1, LightPhase.Blue to 2..2, LightPhase.Golden to 3..4, LightPhase.Day to 5..5),
            runs(phases),
        )
        // Опорные точки идут по возрастанию и не выходят за полосу; у каждого отрезка две точки.
        val stops = stripStops(phases).map { it.first }
        assertEquals(8, stops.size)
        assertTrue("$stops", stops.zipWithNext().all { (a, b) -> b >= a })
        assertTrue(stops.first() > 0f && stops.last() < 1f)
    }
}
