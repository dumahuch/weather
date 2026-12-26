package io.github.dumahuch.pogodaapp.ui.sky

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StartTimesTest {
    /** Номера меток из документации ApplicationStartInfo: 0 запуск, 4 первый кадр. */
    @Test
    fun fromTheTapToTheFirstFrame() {
        assertEquals(812L, StartTimes.millis(mapOf(0 to 1_000_000_000L, 2 to 1_200_000_000L, 4 to 1_812_000_000L)))
    }

    @Test
    fun startWithoutAFrameIsNotCounted() {
        assertNull(StartTimes.millis(mapOf(0 to 1_000L)))
        assertNull(StartTimes.millis(mapOf(4 to 1_000L)))
        assertNull(StartTimes.millis(mapOf(0 to 5_000_000L, 4 to 1_000_000L)))
    }

    @Test
    fun oneSlowStartDoesNotSpoilTheUsualTime() {
        assertEquals(700L, StartTimes.median(listOf(690L, 4200L, 700L, 710L, 650L)))
    }
}
