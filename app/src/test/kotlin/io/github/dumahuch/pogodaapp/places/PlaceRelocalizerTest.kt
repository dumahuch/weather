package io.github.dumahuch.pogodaapp.places

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceRelocalizerTest {

    private val russian = PinnedPlace("50.98_8.80", "Франкенберг", "Гессен", "Германия", 51.06, 8.80, "ru")

    private fun found(name: String, lat: Double, lon: Double) = PlaceSuggestion(name, "Hessen", "Deutschland", "DE", lat, lon)

    @Test
    fun staleWhenTheLanguageDiffersOrIsUnknown() {
        assertTrue(PlaceRelocalizer.isStale(russian, "de"))
        assertTrue(PlaceRelocalizer.isStale(russian.copy(language = null), "ru"))
        assertFalse(PlaceRelocalizer.isStale(russian, "ru"))
    }

    @Test
    fun picksTheNearestResultWithinTheRadius() {
        val near = found("Frankenberg (Eder)", 51.06, 8.81)
        val nearer = found("Frankenberg", 51.061, 8.801)
        val saxony = found("Frankenberg", 50.91, 13.03)
        assertEquals(nearer, PlaceRelocalizer.pick(russian, listOf(saxony, near, nearer)))
    }

    @Test
    fun otherCityWithTheSameNameFarAwayIsNotPicked() {
        assertNull(PlaceRelocalizer.pick(russian, listOf(found("Frankenberg", 50.91, 13.03))))
        assertNull(PlaceRelocalizer.pick(russian, emptyList()))
    }

    @Test
    fun applyTakesNameRegionAndCountryButKeepsCoordinatesAndId() {
        val result = PlaceRelocalizer.apply(russian, found("Frankenberg (Eder)", 51.07, 8.81), "de")
        assertEquals("Frankenberg (Eder)", result.name)
        assertEquals("Hessen", result.admin1)
        assertEquals("Deutschland", result.country)
        assertEquals("de", result.language)
        assertEquals(russian.id, result.id)
        assertEquals(russian.latitude, result.latitude, 0.0)
        assertEquals(russian.longitude, result.longitude, 0.0)
    }

    @Test
    fun nothingFoundKeepsTheNameButMarksTheLanguage() {
        val result = PlaceRelocalizer.apply(russian, null, "de")
        assertEquals(russian.copy(language = "de"), result)
    }
}
