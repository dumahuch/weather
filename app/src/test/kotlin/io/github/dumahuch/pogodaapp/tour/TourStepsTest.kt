package io.github.dumahuch.pogodaapp.tour

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TourStepsTest {
    private val everything = TourFacts(forecast = true, details = true, rain = true, tomorrow = true)

    @Test
    fun withEverythingOnScreenAllTwelveAreShown() {
        assertEquals(TourStep.entries, tourSteps(everything))
        assertEquals(12, tourSteps(everything).size)
    }

    @Test
    fun waterIsExplainedOnlyWhenThereIsWater() = assertFalse(TourStep.Rain in tourSteps(everything.copy(rain = false)))

    /** Без сети: остаётся то, что есть и без прогноза. */
    @Test
    fun withoutAForecastOnlyWhatExistsIsShown() = assertEquals(
        listOf(TourStep.Place, TourStep.MapLayers, TourStep.MapTime, TourStep.Notices, TourStep.Widget, TourStep.About),
        tourSteps(TourFacts()),
    )

    @Test
    fun abroadNothingIsSaidAboutTheMapAndGermanNotices() {
        val steps = tourSteps(everything.copy(germany = false))
        assertEquals(TourStep.entries - listOf(TourStep.MapLayers, TourStep.MapTime, TourStep.Notices), steps)
    }
}
