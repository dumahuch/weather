package io.github.dumahuch.pogodaapp.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SplashThemesTest {

    @Test
    fun everyStepIsNearestToItself() {
        SplashThemes.colors.forEachIndexed { i, c -> assertEquals(i, SplashThemes.nearestIndex(c)) }
    }

    @Test
    fun nightSkyAverageGivesTheNightStep() {
        // Средний цвет снимка настоящего ночного неба на телефоне (28.11.2026): #202534.
        assertEquals(0, SplashThemes.nearestIndex(0x202534))
    }

    @Test
    fun brightBlueSkyGivesTheDayStep() {
        assertEquals(4, SplashThemes.nearestIndex(0x9FC2E0))
    }

    @Test
    fun darkGreyBlueIsStillNightNotDusk() {
        assertEquals(0, SplashThemes.nearestIndex(0x1C1F28))
    }

    @Test
    fun overcastGreyGivesTheGreyStep() {
        assertEquals(3, SplashThemes.nearestIndex(0x808B99))
    }
}
