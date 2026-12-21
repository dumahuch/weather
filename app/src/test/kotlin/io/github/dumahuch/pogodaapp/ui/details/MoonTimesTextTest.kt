package io.github.dumahuch.pogodaapp.ui.details

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class MoonTimesTextTest {
    private val ru = Locale.forLanguageTag("ru")
    private val parts = listOf("заход Луны 12:05", "восход Луны 21:40")

    @Test
    fun oneLineWhenItFits() {
        assertEquals("Заход Луны 12:05 · восход Луны 21:40", moonTimesText(parts, ru) { true })
    }

    @Test
    fun lineForEachEventWhenTooLong() {
        assertEquals("Заход Луны 12:05\nВосход Луны 21:40", moonTimesText(parts, ru) { it.length <= 20 })
    }

    @Test
    fun timeGoesBelowWordsWhenEvenOneEventIsTooLong() {
        assertEquals("Заход Луны\n12:05\nВосход Луны\n21:40", moonTimesText(parts, ru) { it.length <= 12 })
    }
}
