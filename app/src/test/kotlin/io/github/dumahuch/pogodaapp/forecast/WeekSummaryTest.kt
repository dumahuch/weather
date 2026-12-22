package io.github.dumahuch.pogodaapp.forecast

import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.DayForecast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WeekSummaryTest {

    private val start = LocalDate.of(2026, 11, 26)

    private fun day(
        index: Int,
        max: Double = 2.0,
        min: Double = -3.0,
        condition: Condition = Condition.Cloudy,
        mm: Double = 0.0,
        probability: Int? = 0,
        gust: Double = 0.0,
    ) = DayForecast(
        date = start.plusDays(index.toLong()),
        condition = condition,
        max = max,
        min = min,
        precipitationMm = mm,
        precipitationProbability = probability,
        windMaxKmh = 0.0,
        gustMaxKmh = gust,
        uvMax = 0.0,
        sunrise = null,
        sunset = null,
    )

    private fun week(build: (Int) -> DayForecast) = (0 until 10).map(build)

    @Test
    fun tooFewDaysGiveNoSummary() {
        assertNull(WeekSummaries.of(listOf(day(0), day(1))))
    }

    @Test
    fun onlyTheFirstSevenDaysCount() {
        // Дождь на восьмой день в неделю не входит.
        val summary = WeekSummaries.of(week { if (it == 7) day(it, condition = Condition.Rain) else day(it) })!!
        assertTrue(summary.precipitation is WeekPrecipitation.Dry)
    }

    @Test
    fun anOvercastDryWeekIsDryAndCloudy() {
        val summary = WeekSummaries.of(week { day(it) })!!
        assertEquals(WeekPrecipitation.Dry(DrySky.Cloudy), summary.precipitation)
    }

    @Test
    fun aMostlyClearDryWeekIsSunny() {
        val summary = WeekSummaries.of(week { day(it, condition = if (it < 5) Condition.Clear else Condition.Partly) })!!
        assertEquals(WeekPrecipitation.Dry(DrySky.Clear), summary.precipitation)
    }

    @Test
    fun aMixedDryWeekHasNoWordAboutTheSky() {
        val summary = WeekSummaries.of(week { day(it, condition = if (it % 2 == 0) Condition.Clear else Condition.Cloudy) })!!
        assertEquals(WeekPrecipitation.Dry(DrySky.Plain), summary.precipitation)
    }

    @Test
    fun aRainyDayWithLowProbabilityIsOnlyPossible() {
        val summary = WeekSummaries.of(week { day(it, condition = if (it == 4) Condition.Rain else Condition.Cloudy, probability = if (it == 4) 38 else 0) })!!
        val wet = summary.precipitation as WeekPrecipitation.Wet
        assertEquals(WeekPrecipKind.Rain, wet.kind)
        assertEquals(listOf(start.plusDays(4)), wet.dates)
        assertTrue(wet.possible)
    }

    @Test
    fun aLikelyRainIsNotJustPossible() {
        val summary = WeekSummaries.of(week { day(it, condition = if (it == 2) Condition.Rain else Condition.Cloudy, probability = if (it == 2) 80 else 0) })!!
        assertEquals(false, (summary.precipitation as WeekPrecipitation.Wet).possible)
    }

    @Test
    fun aDayWithoutProbabilityDataCountsAsLikely() {
        val summary = WeekSummaries.of(week { day(it, condition = if (it == 2) Condition.Rain else Condition.Cloudy, probability = null) })!!
        assertEquals(false, (summary.precipitation as WeekPrecipitation.Wet).possible)
    }

    @Test
    fun snowDaysGiveSnowAndMixedKindsGiveGenericPrecipitation() {
        val snow = WeekSummaries.of(week { day(it, condition = if (it == 1) Condition.Snow else Condition.Cloudy, probability = 80) })!!
        assertEquals(WeekPrecipKind.Snow, (snow.precipitation as WeekPrecipitation.Wet).kind)
        val mixed = WeekSummaries.of(
            week { day(it, condition = when (it) { 1 -> Condition.Snow; 3 -> Condition.Rain; else -> Condition.Cloudy }, probability = 80) },
        )!!
        assertEquals(WeekPrecipKind.Mixed, (mixed.precipitation as WeekPrecipitation.Wet).kind)
    }

    @Test
    fun aCloudyDayWithAMillimetreOfWaterCountsAsWet() {
        val summary = WeekSummaries.of(week { day(it, mm = if (it == 3) 1.0 else 0.4) })!!
        val wet = summary.precipitation as WeekPrecipitation.Wet
        assertEquals(WeekPrecipKind.Mixed, wet.kind)
        assertEquals(listOf(start.plusDays(3)), wet.dates)
    }

    @Test
    fun aRainIconWithALowChanceAndLittleWaterIsADryDay() {
        val summary = WeekSummaries.of(week { day(it, condition = if (it == 2) Condition.Rain else Condition.Cloudy, mm = if (it == 2) 0.3 else 0.0, probability = 18) })!!
        assertTrue(summary.precipitation is WeekPrecipitation.Dry)
    }

    @Test
    fun wetDaysAreListedWithThreeInARowAsOneRun() {
        val wetDays = setOf(1, 2, 3, 5)
        val summary = WeekSummaries.of(week { day(it, condition = if (it in wetDays) Condition.Rain else Condition.Cloudy, probability = 80) })!!
        val wet = summary.precipitation as WeekPrecipitation.Wet
        assertEquals(listOf(DayRun(start.plusDays(1), start.plusDays(3)), DayRun(start.plusDays(5), start.plusDays(5))), wet.runs)
        assertEquals(false, wet.almostEveryDay)
    }

    @Test
    fun twoDaysInARowStaySeparate() {
        assertEquals(
            listOf(DayRun(start, start), DayRun(start.plusDays(1), start.plusDays(1))),
            WeekSummaries.runs(listOf(start, start.plusDays(1))),
        )
    }

    @Test
    fun fiveWetDaysAreAlmostEveryDayAndTheDryOnesAreKnown() {
        val summary = WeekSummaries.of(week { day(it, condition = if (it == 2 || it == 4) Condition.Cloudy else Condition.Rain, probability = 80) })!!
        val wet = summary.precipitation as WeekPrecipitation.Wet
        assertTrue(wet.almostEveryDay)
        assertEquals(listOf(start.plusDays(2), start.plusDays(4)), wet.dryDates)
    }

    @Test
    fun theWettestDayIsNamedOnlyWhenItStandsOut() {
        fun summary(vararg mm: Double) = WeekSummaries.of(week { day(it, mm = mm.getOrElse(it) { 0.0 }) })!!.wettest
        assertEquals(WettestDay(start.plusDays(1), 13, only = false), summary(2.0, 12.6, 2.7))
        assertEquals(WettestDay(start, 8, only = true), summary(8.2))
        assertNull(summary(6.0, 5.0))
        assertNull(summary(4.0, 1.0))
    }

    @Test
    fun aSteadyWeekGivesTheRangeOfTheDaysTheWarmestOneAndTheColdestNight() {
        val summary = WeekSummaries.of(week { day(it, max = if (it == 3) 5.4 else 2.0 + it % 2, min = if (it == 1) -4.4 else -2.0) })!!
        assertEquals(WeekTemperatures.Range(2, 5, start.plusDays(3)), summary.temperatures)
        assertEquals(-4, summary.nightC)
    }

    @Test
    fun noWarmestDayWhenTheDaysAreAlikeOrTwoShareTheTop() {
        val alike = WeekSummaries.of(week { day(it, max = if (it == 3) 3.0 else 2.0) })!!
        assertEquals(WeekTemperatures.Range(2, 3, null), alike.temperatures)
        val twice = WeekSummaries.of(week { day(it, max = if (it == 2 || it == 4) 8.0 else 4.0) })!!
        assertEquals(WeekTemperatures.Range(4, 8, null), twice.temperatures)
    }

    @Test
    fun warmingAndCoolingGoFromTheFirstDaysToTheLastOnes() {
        val warmer = WeekSummaries.of(week { day(it, max = if (it < 3) 0.0 - it else 4.0 + it) })!!
        assertEquals(WeekTemperatures.Trend(true, -2, 10), warmer.temperatures)
        val colder = WeekSummaries.of(week { day(it, max = 9.0 - 2 * it) })!!
        assertEquals(WeekTemperatures.Trend(false, 9, -3), colder.temperatures)
    }

    @Test
    fun onlyStrongGustsAreMentioned() {
        val strong = WeekSummaries.of(week { day(it, gust = if (it == 2) 65.2 else 30.0) })!!
        assertEquals(GustDay(start.plusDays(2), 65), strong.gust)
        assertNull(WeekSummaries.of(week { day(it, gust = 49.0) })!!.gust)
    }

    @Test
    fun theSecondWeekIsSummarisedFromItsOwnSevenDays() {
        // Первые семь дней сухие, на 9-й день дождь: вторая неделя о дожде, и дата в ней своя.
        val days = week { day(it, condition = if (it == 8) Condition.Rain else Condition.Cloudy, probability = if (it == 8) 70 else 0) } + day(10) + day(11) + day(12) + day(13)
        val first = WeekSummaries.of(days)!!
        assertTrue(first.precipitation is WeekPrecipitation.Dry)
        val second = WeekSummaries.of(days.drop(WeekSummaries.DAYS))!!
        assertEquals(listOf(start.plusDays(8)), (second.precipitation as WeekPrecipitation.Wet).dates)
    }
}
