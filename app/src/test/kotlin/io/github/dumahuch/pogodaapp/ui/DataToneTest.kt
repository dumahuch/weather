package io.github.dumahuch.pogodaapp.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import io.github.dumahuch.pogodaapp.ui.metric.BeaufortColors
import io.github.dumahuch.pogodaapp.ui.metric.RainColors
import io.github.dumahuch.pogodaapp.ui.metric.rainColors
import io.github.dumahuch.pogodaapp.ui.pages.AirColors
import io.github.dumahuch.pogodaapp.ui.pages.UvColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Цвета ступеней на светлом небе видны (3 : 1 с карточкой), на тёмном остаются прежними. */
class DataToneTest {

    /** Карточки, на которых текст тёмный: от светлого неба до самого тёмного, где тёмный текст ещё выбирают. */
    private val dayBackdrops = listOf(0xFFE6EEF6, 0xFFC9DCEA, 0xFF9DBFDD, 0xFF7FB2B8, 0xFF9AA3AB, 0xFFD9B65A, 0xFF8FA9B8).map { Color(it) }

    private val data = RainColors + AirColors + UvColors + BeaufortColors + PASTEL_BLUE + PASTEL_LILAC

    private fun day(sky: Color) = PogodaPalette.Neutral.copy(infoBackdrop = sky)

    private fun card(palette: PogodaPalette) = palette.glass.compositeOver(palette.infoBackdrop)

    @Test
    fun everyDataColourIsVisibleOnEveryDayCard() {
        for (sky in dayBackdrops) {
            val palette = day(sky)
            for (color in data) {
                val ratio = ExtremeTints.contrastRatio(palette.dataTone(color), card(palette))
                assertTrue("цвет $color на небе $sky: $ratio", ratio >= DataTone.MARK_CONTRAST)
            }
        }
    }

    @Test
    fun nightColoursStayAsTheyAre() {
        val night = PogodaPalette.Neutral.copy(infoBackdrop = Color(0xFF141C2B), darkInk = false, smoke = 1f)
        for (color in data) {
            assertEquals(color, night.dataTone(color))
            assertEquals(Color.Transparent, night.dataEdge(color))
        }
    }

    @Test
    fun aColourThatIsAlreadyDarkEnoughIsNotTouched() {
        val dark = Color(0xFF1F3F7A)
        assertEquals(dark, DataTone.twin(dark, Color(0xFFE6EEF6)))
    }

    @Test
    fun theTwinKeepsItsHue() {
        // Синий остаётся синим, сиреневый сиреневым: синего больше, чем красного и зелёного.
        for (color in listOf(PASTEL_BLUE, PASTEL_LILAC)) {
            val twin = DataTone.twin(color, Color(0xFF9DBFDD))
            assertTrue("$twin", twin.blue > twin.red && twin.blue > twin.green)
        }
    }

    @Test
    fun strongerRainIsDarkerByDay() {
        for (sky in dayBackdrops) {
            val (light, moderate, heavy) = day(sky).rainColors().map { it.luminance() }
            assertTrue("небо $sky: $light, $moderate, $heavy", light > moderate && moderate > heavy)
        }
    }

    @Test
    fun theColourChangesSmoothlyWithTheSky() {
        var previous = day(dayBackdrops[2]).dataTone(PASTEL_LILAC)
        for (step in 1..100) {
            val current = day(dayBackdrops[2]).copy(smoke = step / 100f).dataTone(PASTEL_LILAC)
            for (gap in listOf(current.red - previous.red, current.green - previous.green, current.blue - previous.blue)) {
                assertTrue("скачок на шаге $step", kotlin.math.abs(gap) < 0.03f)
            }
            previous = current
        }
        assertEquals(PASTEL_LILAC, lerp(previous, PASTEL_LILAC, 1f))
    }

    private companion object {
        /** Светлые цвета, которые на дневной карточке без близнеца не видны. */
        val PASTEL_BLUE = Color(0xFFA9D3F7)
        val PASTEL_LILAC = Color(0xFFB9A6F2)
    }
}
