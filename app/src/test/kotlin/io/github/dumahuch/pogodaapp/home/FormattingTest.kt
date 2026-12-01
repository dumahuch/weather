package io.github.dumahuch.pogodaapp.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class FormattingTest {

    @Test
    fun roundsHalfAwayFromZero() {
        assertEquals(3, roundTemperature(2.5))
        assertEquals(-3, roundTemperature(-2.5))
        assertEquals(2, roundTemperature(2.4))
        assertEquals(-2, roundTemperature(-2.4))
        assertEquals(13, roundTemperature(12.7))
        assertEquals(-1, roundTemperature(-0.5))
    }

    @Test
    fun smallNegativeValueIsZeroWithoutSign() {
        assertEquals(0, roundTemperature(-0.4))
        assertEquals("0", temperatureDigits(-0.4))
        assertEquals("0°", temperatureText(-0.4))
        assertEquals("0°", temperatureText(0.0))
    }

    @Test
    fun usesRealMinusSign() {
        assertEquals("−2", temperatureDigits(-2.0))
        assertEquals("−2°", temperatureText(-1.6))
        assertEquals("13°", temperatureText(12.7))
        assertTrue(!temperatureText(-5.0).contains("-"))
    }

    @Test
    fun heroDigitsShrinkForLongNumbers() {
        assertEquals(124, heroDigitsSize(5.0))
        assertEquals(124, heroDigitsSize(12.7))
        assertEquals(124, heroDigitsSize(-0.4))
        assertEquals(124, heroDigitsSize(99.0))
        assertEquals(112, heroDigitsSize(-2.0))
        assertEquals(112, heroDigitsSize(-9.4))
        assertEquals(94, heroDigitsSize(-12.0))
        assertEquals(94, heroDigitsSize(-40.0))
        assertEquals(94, heroDigitsSize(100.0))
    }

    @Test
    fun precipitationUsesLocaleSeparator() {
        assertEquals("–", precipitationText(0.0, Locale.forLanguageTag("ru")))
        assertEquals("0,3", precipitationText(0.3, Locale.forLanguageTag("ru")))
        assertEquals("0,3", precipitationText(0.3, Locale.forLanguageTag("de")))
        assertEquals("0.3", precipitationText(0.3, Locale.forLanguageTag("en")))
        assertEquals("12.0", precipitationText(12.0, Locale.forLanguageTag("en")))
    }

    @Test
    fun precipitationRoundsToOneDecimal() {
        assertEquals("0.1", precipitationText(0.06, Locale.forLanguageTag("en")))
        assertEquals("2.5", precipitationText(2.54, Locale.forLanguageTag("en")))
    }

    private val berlin = ZoneId.of("Europe/Berlin")

    @Test
    fun hourLabelHasTwoDigits() {
        assertEquals("05", hourLabel(Instant.parse("2026-10-28T04:00:00Z"), berlin))
        assertEquals("23", hourLabel(Instant.parse("2026-10-28T22:00:00Z"), berlin))
    }

    @Test
    fun midnightIsLabelledZeroZero() {
        // 23:00Z это 00:00 в Берлине уже 29 октября 2026; день отмечает черта между сутками, а не подпись.
        assertEquals("00", hourLabel(Instant.parse("2026-10-28T23:00:00Z"), berlin))
        assertEquals("00", hourLabel(Instant.parse("2026-10-29T23:00:00Z"), berlin))
    }

    @Test
    fun hourLabelFollowsThePlaceZoneNotTheTelephone() {
        assertEquals("13", hourLabel(Instant.parse("2026-10-28T00:00:00Z"), ZoneId.of("Pacific/Auckland")))
    }

    @Test
    fun waterIsOnlyNeededWhenItRainsWithinTheNextDay() {
        val dry = List(48) { 0.0 }
        assertEquals(false, HourlyGeometry.needsWater(dry))
        assertEquals(true, HourlyGeometry.needsWater(dry.toMutableList().also { it[23] = 0.1 }))
        // Дождь на 25-м часу ленту не удлиняет: она про ближайшие сутки.
        assertEquals(false, HourlyGeometry.needsWater(dry.toMutableList().also { it[24] = 2.0 }))
        assertEquals(false, HourlyGeometry.needsWater(emptyList()))
    }

    @Test
    fun curveHeightRunsFromWarmHighToColdLow() {
        assertEquals(listOf(96f, 96f), HourlyGeometry.curveY(listOf(5, 5)))
        assertEquals(listOf(110f, 82f), HourlyGeometry.curveY(listOf(10, 14)))
        assertEquals(listOf(82f, 96f, 110f), HourlyGeometry.curveY(listOf(14, 12, 10)))
        assertEquals(emptyList<Float>(), HourlyGeometry.curveY(emptyList()))
    }

    @Test
    fun waterRisesInProportionUpToOneMillimetreAndThenEases() {
        assertEquals(0f, HourlyGeometry.waterHeight(0.0), 0f)
        assertEquals("любые осадки видны", 3f, HourlyGeometry.waterHeight(0.05), 0.001f)
        assertEquals(HourlyGeometry.WATER_ONE_MM / 2, HourlyGeometry.waterHeight(0.5), 0.001f)
        assertEquals(HourlyGeometry.WATER_ONE_MM, HourlyGeometry.waterHeight(1.0), 0.001f)
        val heavy = HourlyGeometry.waterHeight(8.0)
        assertTrue("ливень выше, но не выше предела: $heavy", heavy > HourlyGeometry.waterHeight(2.0) && heavy <= HourlyGeometry.WATER_MAX)
    }

    @Test
    fun amountIsWrittenOverTheStrongestHourOfEachShower() {
        assertEquals(emptyList<Int>(), HourlyGeometry.waterPeaks(listOf(0.0, 0.0)))
        assertEquals(listOf(2, 6), HourlyGeometry.waterPeaks(listOf(0.0, 0.2, 0.6, 0.1, 0.0, 0.0, 0.4)))
        assertEquals(listOf(0), HourlyGeometry.waterPeaks(listOf(0.3, 0.3, 0.0)))
    }
}
