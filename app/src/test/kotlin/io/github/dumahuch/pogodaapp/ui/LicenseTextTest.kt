package io.github.dumahuch.pogodaapp.ui

import io.github.dumahuch.pogodaapp.ui.settings.LicenseParagraph
import io.github.dumahuch.pogodaapp.ui.settings.reflowLicense
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Склейка строк в текстах лицензий: слова не теряются, абзацы и заголовки остаются. */
class LicenseTextTest {

    private val names = listOf("OFL-Manrope.txt", "OFL-Bai-Jamjuree.txt", "OFL-Google-Sans-Flex.txt", "LICENSE-Lucide.txt", "Apache-2.0.txt", "BSD-2-MapLibre.txt")

    private fun asset(name: String): String {
        val file = listOf("src/main/assets/licenses/$name", "app/src/main/assets/licenses/$name").map { File(it) }.first { it.isFile }
        return file.readText(Charsets.UTF_8)
    }

    @Test
    fun hardWrappedLinesAreJoinedInsideAParagraph() {
        val got = reflowLicense("The goals of the license are to\nstimulate worldwide\ndevelopment.\n\nNext paragraph.")
        assertEquals(listOf(LicenseParagraph("The goals of the license are to stimulate worldwide development."), LicenseParagraph("Next paragraph.")), got)
    }

    @Test
    fun ruleLinesAreDroppedAndSplitParagraphs() {
        val got = reflowLicense("Intro text\n-----------\nSIL Open Font License 1.1\n-----------\n\nBody")
        assertEquals(listOf("Intro text", "SIL Open Font License 1.1", "Body"), got.map { it.text })
    }

    @Test
    fun capitalHeadingStaysSeparateAndNumberedItemsStartAParagraph() {
        val got = reflowLicense("PREAMBLE\nThe goals\nof the license.\n\n1) First item\ncontinues here.\n2) Second item.\n\nOTHER DEALINGS IN THE SOFTWARE.")
        assertEquals(
            listOf(
                LicenseParagraph("PREAMBLE", heading = true),
                LicenseParagraph("The goals of the license."),
                LicenseParagraph("1) First item continues here."),
                LicenseParagraph("2) Second item."),
                LicenseParagraph("OTHER DEALINGS IN THE SOFTWARE."),
            ),
            got,
        )
    }

    @Test
    fun noWordIsLostOrReorderedInTheRealLicenseTexts() {
        for (name in names) {
            val original = asset(name)
            // Исчезать могут только целые строки из дефисов; одиночные «-» и «--» внутри предложений остаются.
            val kept = original.lines().filterNot { line -> line.trim().let { it.length >= 3 && it.all { c -> c == '-' } } }
            val words = kept.joinToString(" ").split(Regex("\\s+")).filter { it.isNotEmpty() }
            val reflowed = reflowLicense(original).joinToString(" ") { it.text }.split(Regex("\\s+")).filter { it.isNotEmpty() }
            assertEquals("слова $name", words, reflowed)
            assertTrue("мало абзацев $name", reflowLicense(original).size >= 3)
        }
    }

    @Test
    fun theSectionTitlesOfTheOflAreHeadingsAndNoTailLineStandsAlone() {
        val got = reflowLicense(asset("OFL-Manrope.txt"))
        val headings = got.filter { it.heading }.map { it.text }
        assertTrue(headings.toString(), headings.containsAll(listOf("PREAMBLE", "DEFINITIONS", "TERMINATION", "DISCLAIMER")))
        assertTrue("одинокая строка-хвост", got.none { !it.heading && it.text.length < 40 && it.text.none { c -> c.isLowerCase() } })
    }
}
