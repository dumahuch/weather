package io.github.dumahuch.pogodaapp.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SizeSettleTest {

    private val ms = 1_000_000L

    @Test
    fun notSettledRightAfterTheFirstSizeThenSettles() {
        val settle = SizeSettle()
        settle.note(300f, 200f, 1_000 * ms)
        assertFalse(settle.settled(1_050 * ms))
        assertTrue(settle.settled(1_000 * ms + SETTLE_NANOS))
    }

    @Test
    fun everyFrameOfAGrowingCardRestartsTheWait() {
        val settle = SizeSettle()
        var now = 1_000 * ms
        var height = 100f
        repeat(16) {
            settle.note(300f, height, now)
            assertFalse(settle.settled(now))
            now += 16 * ms
            height += 20f
        }
        // Кадры кончились: размер стоит, ждём конец паузы от последнего изменения.
        assertFalse(settle.settled(now + 100 * ms - 16 * ms))
        assertTrue(settle.settled(now + SETTLE_NANOS))
    }

    @Test
    fun changeWithinTheToleranceDoesNotRestartTheWait() {
        val settle = SizeSettle(tolerance = 1f)
        settle.note(300f, 200f, 1_000 * ms)
        settle.note(300.4f, 200.6f, 1_100 * ms)
        assertTrue(settle.settled(1_000 * ms + SETTLE_NANOS))
        settle.note(300f, 202f, 1_200 * ms)
        assertFalse(settle.settled(1_250 * ms))
    }
}
