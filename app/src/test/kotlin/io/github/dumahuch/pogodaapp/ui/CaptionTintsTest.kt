package io.github.dumahuch.pogodaapp.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Оттенки значков строки под температурой: заметны там, где небо даёт запас контраста, держат контраст значка (2 : 1, как у стрелок)
 * и подстраиваются под худший цвет неба под строкой.
 */
class CaptionTintsTest {

    private val darkInk = Color(0xFF30363E)
    private val lightInk = Color(0xFFE8ECF1)

    /** Серое дневное небо со снимка Димы и ночное тёмное. */
    private val graySky = Color(0xFFACAFB0)
    private val nightSky = Color(0xFF2B3340)

    @Test
    fun eachIndicatorKeepsItsOwnColourOnALightSky() {
        val sky = Color(0xFFE6EEF6)
        val ink = Color(0xFF101722)
        val drop = CaptionTints.icon(ink, 0f, DataHue.Humidity, sky)
        val wind = CaptionTints.icon(ink, 0f, DataHue.Wind, sky)
        val rain = CaptionTints.icon(ink, 0f, DataHue.Rain, sky)
        val pressure = CaptionTints.icon(ink, 0f, DataHue.Pressure, sky)
        assertTrue("влажность бирюзовая", drop.from.green - drop.from.red >= 0.2f && drop.from.blue - drop.from.red >= 0.2f)
        assertTrue("ветер начинается бирюзовым", wind.from.green - wind.from.red >= 0.2f)
        assertTrue("ветер кончается синим", wind.to.blue - wind.to.green >= 0.2f)
        assertTrue("дождь синий, не фиолетовый", rain.to.blue > rain.to.green && rain.to.green > rain.to.red)
        assertTrue("давление фиолетовое", pressure.from.red > pressure.from.green && pressure.from.blue > pressure.from.green)
    }

    @Test
    fun everyHueKeepsTheIconContrastOnTheGrayAndOnTheNightSky() {
        for ((ink, smoke, sky) in listOf(Triple(darkInk, 0f, graySky), Triple(lightInk, 1f, nightSky))) {
            for (hue in DataHue.entries) {
                val pair = CaptionTints.icon(ink, smoke, hue, sky)
                for (color in listOf(pair.from, pair.to)) {
                    val contrast = ExtremeTints.contrastRatio(color, sky)
                    assertTrue("$hue: контраст $contrast", contrast >= ExtremeTints.MIN_EXTREME_ARROW_CONTRAST)
                }
            }
        }
    }

    @Test
    fun theTintSurvivesWhenTheTextItselfHoldsLessThanThreeToOneWithTheSky() {
        // Без подложек текст держит с небом 2,5 : 1; при пороге 3,0 значок терял оттенок (Дима 26.11, 0.8.111).
        val midSky = Color(0xFF959595)
        assertTrue(ExtremeTints.contrastRatio(lightInk, midSky) in 2.0f..3.0f)
        for (hue in DataHue.entries) {
            val pair = CaptionTints.icon(lightInk, 1f, hue, midSky)
            // Верхний, светлый конец обязан остаться цветным; нижний на таком небе может уйти в цвет текста.
            assertTrue("$hue: оттенок пропал", pair.from != lightInk)
            for (color in listOf(pair.from, pair.to)) {
                assertTrue("$hue: контраст", ExtremeTints.contrastRatio(color, midSky) >= ExtremeTints.MIN_EXTREME_ARROW_CONTRAST)
            }
        }
    }

    @Test
    fun theIconFallsBackToTheTextColourWhenNoTintHoldsTheContrast() {
        // Небо ровно того цвета, что и текст: никакой оттенок контраст не вернёт.
        assertEquals(HuePair(darkInk, darkInk), CaptionTints.icon(darkInk, 0f, DataHue.Humidity, darkInk))
    }

    @Test
    fun theTintSlidesFromTheDaySetToTheNightSetWithSmoke() {
        for (hue in DataHue.entries) {
            assertEquals(hue.day, hue.at(0f))
            assertEquals(hue.night, hue.at(1f))
            val day = hue.at(0f).to
            val night = hue.at(1f).to
            assertTrue("$hue: на тёмном небе оттенок светлее", night.luminance() > day.luminance())
        }
    }
}
