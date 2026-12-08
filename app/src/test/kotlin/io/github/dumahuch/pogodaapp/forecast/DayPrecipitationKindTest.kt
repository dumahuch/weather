package io.github.dumahuch.pogodaapp.forecast

import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.HourPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class DayPrecipitationKindTest {
    private fun hour(mm: Double, condition: Condition, drizzle: Boolean = false) =
        HourPoint(time = Instant.EPOCH, temperature = 5.0, condition = condition, isDay = true, precipitationMm = mm, drizzle = drizzle)

    @Test
    fun `осадков за сутки нет, вида нет`() {
        assertNull(dayPrecipitationKind(0.0, emptyList(), Condition.Rain))
        assertNull(dayPrecipitationKind(0.04, listOf(hour(0.04, Condition.Rain)), Condition.Rain))
    }

    @Test
    fun `вид берётся по первому часу с заметными осадками`() {
        val hours = listOf(hour(0.0, Condition.Cloudy), hour(1.2, Condition.Snow), hour(2.0, Condition.Rain))
        assertEquals(PrecipitationKind.Snow, dayPrecipitationKind(3.2, hours, Condition.Rain))
    }

    @Test
    fun `часов нет, вид по состоянию дня`() {
        assertEquals(PrecipitationKind.Rain, dayPrecipitationKind(5.4, emptyList(), Condition.Rain))
    }

    @Test
    fun `морось по многим часам, ни в одном не заметна, вид по состоянию дня`() {
        val hours = List(24) { hour(0.04, Condition.Cloudy) }
        assertEquals(PrecipitationKind.Rain, dayPrecipitationKind(0.96, hours, Condition.Rain))
    }

    @Test
    fun `день одной мороси без миллиметров не сухой`() {
        val hours = listOf(hour(0.0, Condition.Cloudy), hour(0.0, Condition.Rain, drizzle = true))
        assertEquals(PrecipitationKind.Drizzle, dayPrecipitationKind(0.0, hours, Condition.Rain))
    }

    @Test
    fun `заметные осадки важнее мороси перед ними`() {
        val hours = listOf(hour(0.0, Condition.Rain, drizzle = true), hour(2.0, Condition.Rain))
        assertEquals(PrecipitationKind.Rain, dayPrecipitationKind(2.0, hours, Condition.Rain))
    }

    @Test
    fun `час мороси называется моросью`() {
        assertEquals(PrecipitationKind.Drizzle, PrecipitationKind.of(hour(0.2, Condition.Rain, drizzle = true)))
        assertEquals(PrecipitationKind.Rain, PrecipitationKind.of(hour(0.2, Condition.Rain)))
    }
}
