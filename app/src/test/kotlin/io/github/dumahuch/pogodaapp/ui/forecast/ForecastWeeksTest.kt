package io.github.dumahuch.pogodaapp.ui.forecast

import org.junit.Assert.assertEquals
import org.junit.Test

class ForecastWeeksTest {
    @Test
    fun `второй недели нет, пока дней не больше семи`() {
        assertEquals(false, hasNextWeek(0))
        assertEquals(false, hasNextWeek(5))
        assertEquals(false, hasNextWeek(7))
    }

    @Test
    fun `вторая неделя есть, когда дней больше семи`() {
        assertEquals(true, hasNextWeek(8))
        assertEquals(true, hasNextWeek(14))
    }
}
