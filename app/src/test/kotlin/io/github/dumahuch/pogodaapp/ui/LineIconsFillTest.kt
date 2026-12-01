package io.github.dumahuch.pogodaapp.ui

import io.github.dumahuch.pogodaapp.ui.components.LineIcon
import io.github.dumahuch.pogodaapp.ui.components.LineIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Заливка 14 % у значков (дизайн-система, раздел 5): закрашиваются только замкнутые контуры, номера существуют. */
class LineIconsFillTest {

    private val filledIcons = mapOf(
        "Sun" to LineIcons.Sun,
        "Moon" to LineIcons.Moon,
        "Drop" to LineIcons.Drop,
        "Droplets" to LineIcons.Droplets,
        "Thermometer" to LineIcons.Thermometer,
    )

    @Test
    fun filledPathsExistAndAreClosed() {
        for ((name, icon) in filledIcons) {
            assertTrue("$name: нет закрашиваемого контура", icon.filled.isNotEmpty())
            for (index in icon.filled) {
                assertTrue("$name: контура $index нет", index in icon.paths.indices)
                assertTrue("$name: закрашиваемый контур $index не замкнут", icon.paths[index].trim().lowercase().endsWith("z"))
            }
        }
    }

    @Test
    fun openLinesAreNotFilled() {
        assertTrue(LineIcons.Wind.filled.isEmpty())
        assertTrue(LineIcons.Rain.filled.isEmpty() || LineIcons.Rain.filled.all { it in LineIcons.Rain.paths.indices })
        assertEquals(emptySet<Int>(), LineIcon(listOf("M0 0L1 1")).filled)
    }
}
