package io.github.dumahuch.pogodaapp.ui.forecast

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** Время в тексте без нуля впереди («7:05»), на оси и в столбце времён с нулём («07:05»); дизайн-система, раздел 9. */
class FormatsTest {

    private val zone: ZoneId = ZoneOffset.UTC
    private val early = Instant.parse("2026-12-01T07:05:00Z")
    private val late = Instant.parse("2026-12-01T19:20:00Z")
    private val midnight = Instant.parse("2026-12-01T00:00:00Z")

    @Test
    fun textTimeHasNoLeadingZeroInTheHour() {
        assertEquals("7:05", clockText(early, zone))
        assertEquals("19:20", clockText(late, zone))
        assertEquals("0:00", clockText(midnight, zone))
        assertEquals("7:00", hourClockText(7))
        assertEquals("17:00", hourClockText(17))
    }

    @Test
    fun axisTimeKeepsTwoDigits() {
        assertEquals("07:05", axisClockText(early, zone))
        assertEquals("19:20", axisClockText(late, zone))
        assertEquals("00:00", axisClockText(midnight, zone))
        assertEquals("06:00", axisHourText(6))
        assertEquals("24:00", axisHourText(24))
    }
}
