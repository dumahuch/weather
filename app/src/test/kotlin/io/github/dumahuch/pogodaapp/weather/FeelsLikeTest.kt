package io.github.dumahuch.pogodaapp.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FeelsLikeTest {
    @Test
    fun coldFollowsTheOfficialWindChillTable() {
        // Таблица службы погоды США: 0 °F и 15 миль/ч дают −19 °F.
        assertEquals(-28.3, FeelsLike.of(-17.8, 24.1, null), 0.4)
        // Ганновер 23.12.2026: 7,6° и 15 км/ч; прежняя формула давала 4,0°.
        assertEquals(5.2, FeelsLike.of(7.6, 15.0, 78.0), 0.3)
    }

    @Test
    fun mildAirFeelsLikeItsTemperature() {
        assertEquals(15.0, FeelsLike.of(15.0, 40.0, 80.0), 0.0)
        assertEquals(22.0, FeelsLike.of(22.0, 5.0, 95.0), 0.0)
        assertEquals("без ветра и влажности судить не по чему", 3.0, FeelsLike.of(3.0, null, null), 0.0)
    }

    @Test
    fun heatFollowsTheOfficialHeatIndex() {
        // Таблица индекса жары: 32,2 °C и 70 % дают 41 °C.
        assertEquals(41.0, FeelsLike.of(32.2, 5.0, 70.0), 0.6)
        assertTrue(FeelsLike.of(30.0, 5.0, 20.0) < 30.0)
    }

    @Test
    fun nothingJumpsAsTemperatureOrWindChange() {
        for (wind in listOf(0.0, 4.9, 5.1, 15.0, 60.0)) for (humidity in listOf(10.0, 45.0, 90.0)) {
            var previous = FeelsLike.of(-30.0, wind, humidity)
            var t = -29.9
            while (t < 42) {
                val next = FeelsLike.of(t, wind, humidity)
                assertTrue("$t°, $wind км/ч, $humidity %: $previous → $next", abs(next - previous) < 0.8)
                previous = next
                t += 0.1
            }
        }
        for (t in listOf(-15.0, 0.0, 9.0)) assertEquals(FeelsLike.of(t, 4.99, null), FeelsLike.of(t, 5.0, null), 0.2)
    }

    @Test
    fun windNeverWarms() {
        for (t in -20..13) for (wind in 0..100 step 5) assertTrue(FeelsLike.of(t.toDouble(), wind.toDouble(), 80.0) <= t)
    }

    @Test
    fun moistureFormulasAgreeWithTables() {
        assertEquals(9.3, Moisture.dewPoint(20.0, 50.0), 0.2)
        assertEquals(50.0, Moisture.humidity(20.0, 9.3), 1.0)
        // Пример из статьи Стулла: 20° и 50 % дают 13,7°.
        assertEquals(13.7, Moisture.wetBulb(20.0, 50.0), 0.05)
        assertEquals("в насыщенном воздухе почти сама температура", 1.0, Moisture.wetBulb(1.0, 99.0), 0.3)
    }
}
