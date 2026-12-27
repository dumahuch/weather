package io.github.dumahuch.pogodaapp.forecast

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.dumahuch.pogodaapp.map.TemperatureField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TemperatureToneTest {
    @Test
    fun atNightTheBarUsesTheMapScaleAndByDayTheSameHuesDarker() {
        for (celsius in -30..42 step 2) {
            val map = TemperatureField.colorOf(celsius.toDouble())
            assertEquals(map, TemperatureTone.of(celsius.toDouble(), onLight = false))
            val day = Color(0xFF000000.toInt() or TemperatureTone.of(celsius.toDouble(), onLight = true))
            assertTrue("$celsius°: днём темнее", day.luminance() < Color(0xFF000000.toInt() or map).luminance())
        }
    }
}
