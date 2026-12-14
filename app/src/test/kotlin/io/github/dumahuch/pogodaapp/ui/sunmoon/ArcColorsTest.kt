package io.github.dumahuch.pogodaapp.ui.sunmoon

import io.github.dumahuch.pogodaapp.sky.Rgb
import io.github.dumahuch.pogodaapp.sky.contrast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Цвет кривой «Солнце и Луна» вдоль пути: утро и вечер разные, день и ночь читаются, метка не теряется. */
class ArcColorsTest {

    @Test
    fun endsOfThePathAreTheStopsAndMorningDiffersFromEvening() {
        listOf(true, false).forEach { daytime ->
            val stops = ArcColors.stops(daytime)
            assertEquals(0f, stops.first().first, 0f)
            assertEquals(1f, stops.last().first, 0f)
            assertTrue(stops.zipWithNext().all { (a, b) -> b.first > a.first })
            assertEquals(stops.first().second, ArcColors.at(daytime, 0f))
            assertEquals(stops.last().second, ArcColors.at(daytime, 1f))
            assertNotEquals(ArcColors.at(daytime, 0f), ArcColors.at(daytime, 1f))
        }
    }

    @Test
    fun dayGetsWarmerTowardsTheEveningAndNightKeepsTheMoonBlueAtMidnight() {
        // Зелёная составляющая падает от жёлтого к оранжевому: вечер теплее полудня, полдень светлее утра по зелёному.
        fun green(color: Int) = (color shr 8) and 0xFF
        assertTrue(green(ArcColors.at(true, 1f)) < green(ArcColors.at(true, 0.75f)))
        assertTrue(green(ArcColors.at(true, 0.75f)) < green(ArcColors.at(true, 0.5f)))
        assertEquals(SunMoonColors.MOON_LINE, ArcColors.at(false, 0.5f))
    }

    @Test
    fun colorBetweenStopsIsBetweenTheirChannels() {
        val a = ArcColors.at(true, 0.25f)
        val b = ArcColors.at(true, 0.5f)
        val mid = ArcColors.at(true, 0.375f)
        listOf(16, 8, 0).forEach { shift ->
            val lo = minOf((a shr shift) and 0xFF, (b shr shift) and 0xFF)
            val hi = maxOf((a shr shift) and 0xFF, (b shr shift) and 0xFF)
            assertTrue((mid shr shift) and 0xFF in lo..hi)
        }
        // Вне пути цвет держится на концах.
        assertEquals(ArcColors.at(true, 0f), ArcColors.at(true, -3f))
        assertEquals(ArcColors.at(false, 1f), ArcColors.at(false, 7f))
    }

    @Test
    fun sunIconReadsOnEveryPointOfTheDayPath() {
        val icon = Rgb.hex(SunMoonColors.SUN_ICON)
        (0..100).forEach { step ->
            val fill = Rgb.hex(ArcColors.at(true, step / 100f))
            val onFill = contrast(icon, fill)
            assertTrue("$step: $onFill", onFill >= 4.5)
            // Белый ободок метки отличается от заливки.
            assertTrue("$step: ободок", contrast(Rgb.White, fill) >= 1.5)
        }
    }

    @Test
    fun nightLineStaysLightOnDarkGlass() {
        val dark = Rgb.hex(SunMoonColors.NIGHT)
        (0..100).forEach { step ->
            val line = contrast(Rgb.hex(ArcColors.at(false, step / 100f)), dark)
            assertTrue("$step: $line", line >= 4.5)
        }
    }
}
