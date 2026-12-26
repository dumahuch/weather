package io.github.dumahuch.pogodaapp.weather

import io.github.dumahuch.pogodaapp.forecast.PrecipitationCaption
import io.github.dumahuch.pogodaapp.forecast.precipitationCaption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** «Сейчас» одно на всех: станция и радар поправляют прогноз, а числа и слова на экранах не спорят. */
class NowForecastTest {
    private val now = Instant.parse("2026-12-26T09:20:00Z")
    private val start = Instant.parse("2026-12-26T00:00:00Z")

    private fun forecast(condition: Condition = Condition.Cloudy, drizzle: Boolean = false, mm: Double = 0.0): Forecast {
        val hours = (0 until 72).map {
            HourPoint(start.plusSeconds(it * 3600L), 5.0, condition, isDay = true, precipitationMm = mm, cloudCover = 85, precipitationProbability = 40, drizzle = drizzle)
        }
        return Forecast(
            zone = ZoneOffset.UTC,
            current = CurrentWeather(now.minusSeconds(300), 5.0, 2.0, condition, isDay = true, cloudCover = 85, drizzle = drizzle, precipitationMm = mm, humidity = 80.0, windKmh = 10.0),
            today = DayRange(6.0, 3.0),
            hours = hours,
            days = (0L..2L).map {
                DayForecast(LocalDate.of(2026, 12, 26).plusDays(it), condition, 6.0, 3.0, mm * 24, 40, 12.0, 20.0, 0.5, null, null)
            },
            hourDetails = hours.map { HourDetails(it.time, 80, 1010.0, 20_000.0, 10.0, 200, 18.0, 0.0, 2.8, 1.8, 40, 40, 20) },
        )
    }

    private fun <T> read(value: T, km: Double = 5.0) = Reading(value, km * 1000)

    private fun seen(station: StationNow? = null, radar: List<RadarFrame>? = null) = Observation(52.37, 9.73, now, station, radar)

    private fun dry(cover: Double? = null) = StationNow(
        at = now.minusSeconds(600),
        weather = read(StationWeather.Dry),
        temperatureC = read(9.0),
        coverPercent = cover?.let { read(it) },
        rain10Mm = read(0.0),
        rain60Mm = read(0.0),
    )

    /** Кадры от 15 минут назад до двух часов вперёд; [mm] по номеру пятиминутки от «сейчас». */
    private fun radar(mm: (Int) -> Double) = (-3..24).map { RadarFrame(now.plusSeconds(it * 300L), mm(it)) }

    private fun at(forecast: Forecast, observation: Observation?) = NowForecast.at(forecast, observation, now)!!

    @Test
    fun withoutObservationsTheModelStaysAndTheFirstHourIsNow() {
        val live = at(forecast().copy(current = forecast().current.copy(temperature = 5.4)), null)
        assertEquals(5.4, live.current.temperature, 1e-9)
        assertEquals(5.4, live.strip(now).first().temperature, 1e-9)
        assertEquals(5.0, live.strip(now)[1].temperature, 1e-9)
        assertEquals(live.current.feelsLike, live.detailsAt(now)!!.feelsLikeC!!, 1e-9)
        assertEquals("прошедшие часы не меняются", forecast().hours[3], live.hours[3])
    }

    @Test
    fun stationDoesNotTouchTemperatureHumidityAndPressure() {
        // Замер 26.12.2026: модель для места точнее соседней станции (0,49° против 0,58°).
        val live = at(forecast(), seen(dry()))
        assertEquals(5.0, live.current.temperature, 0.0)
        assertEquals(80, live.detailsAt(now)!!.humidity)
        assertEquals(1010.0, live.detailsAt(now)!!.pressureHpa!!, 0.0)
    }

    @Test
    fun nowIsNeverOutsideTheDayRange() {
        val live = at(forecast().let { it.copy(current = it.current.copy(temperature = 8.0)) }, null)
        assertEquals(DayRange(8.0, 3.0), live.today)
        assertEquals(8.0, live.days[0].max, 0.0)
        assertEquals("завтра не тронуто", 6.0, live.days[1].max, 0.0)
        assertEquals("ощущается по ветру и влажности сейчас", FeelsLike.of(8.0, 10.0, 80.0), live.current.feelsLike, 0.0)
    }

    @Test
    fun stationCloudsChangeTheDryWordAndTheLayers() {
        assertEquals(Condition.Cloudy, at(forecast(Condition.Clear), seen(dry(cover = 100.0))).current.condition)
        val clear = at(forecast(Condition.Cloudy), seen(dry(cover = 10.0)))
        assertEquals(Condition.Clear, clear.current.condition)
        assertEquals(Condition.Clear, clear.strip(now).first().condition)
        assertTrue(clear.detailsAt(now)!!.cloudLowPercent!! < 10)
        assertEquals("на границе остаётся слово прогноза", Condition.Cloudy, at(forecast(), seen(dry(cover = 72.0))).current.condition)
        assertEquals("туман облачность не отменяет", Condition.Fog, at(forecast(Condition.Fog), seen(dry(cover = 10.0))).current.condition)
    }

    @Test
    fun drizzleMeasuredByTheStationReachesEveryScreen() {
        // Прогноз сух сейчас, но через час обещает дождь: осадкомер станции решает, что он уже начался.
        val before = forecast().let { f -> f.copy(hours = f.hours.mapIndexed { i, h -> if (i == 10) h.copy(condition = Condition.Rain, precipitationMm = 0.4) else h }) }
        val live = at(before, seen(dry().copy(weather = read(StationWeather.Rain), rain10Mm = read(0.05)), radar { 0.0 }))
        assertEquals(Condition.Rain, live.current.condition)
        assertTrue(live.current.drizzle && live.strip(now).first().drizzle)
        assertTrue(live.current.cloudCover!! >= 90)
        assertNull("«морось» и рядом «40 %»", live.strip(now).first().precipitationProbability)
        assertEquals(100, live.days[0].precipitationProbability)
        assertEquals(40, live.days[1].precipitationProbability)
    }

    @Test
    fun weakRainOnRadarIsRainEverywhere() {
        // 0,12 мм/ч, наименьшее, что отдаёт радар: до 0.9.3 приложение писало «Пасмурно».
        val before = forecast()
        val live = at(before, seen(null, radar { 0.12 }))
        assertEquals(Condition.Rain, live.current.condition)
        assertEquals(0.12, live.current.precipitationMm!!, 1e-9)
        assertTrue(live.strip(now).take(2).all { it.condition == Condition.Rain && it.precipitationMm > 0.1 })
        assertEquals(PrecipitationCaption.None, precipitationCaption(before, now))
        assertNotEquals("под словом «Дождь» не стоит «Без осадков»", PrecipitationCaption.None, precipitationCaption(live, now))
    }

    @Test
    fun radarRainEntersTheHourlyStripAndTheDayTotal() {
        // Дождь 1,2 мм/ч весь следующий час (10:00–11:00), сейчас сухо.
        val live = at(forecast(), seen(null, radar { if (it in 9..20) 1.2 else 0.0 }))
        val strip = live.strip(now)
        assertEquals(Condition.Cloudy, live.current.condition)
        assertEquals(Condition.Rain, strip[1].condition)
        assertEquals(1.2, strip[1].precipitationMm, 1e-9)
        assertNull("вероятность модели про её сухой час", strip[1].precipitationProbability)
        assertEquals("третий час радар видит не целиком", Condition.Cloudy, strip[2].condition)
        assertEquals(1.2, live.days[0].precipitationMm, 1e-9)
    }

    @Test
    fun dryRadarClearsTheNextHourOnlyWhenItCanBeTrusted() {
        val rainy = forecast(Condition.Rain, mm = 1.0)
        val silent = at(rainy, seen(null, radar { 0.0 }))
        assertEquals("одни нули: радар мог и пропасть", Condition.Rain, silent.current.condition)
        assertEquals(1.0, silent.strip(now)[1].precipitationMm, 0.0)
        val sure = at(rainy, seen(dry(), radar { 0.0 }))
        assertEquals(Condition.Cloudy, sure.current.condition)
        assertEquals(0.0, sure.strip(now)[0].precipitationMm, 0.0)
        assertEquals(0.0, sure.strip(now)[1].precipitationMm, 0.0)
        assertEquals("дальше двух часов прогноз", 1.0, sure.strip(now)[4].precipitationMm, 0.0)
        val drizzly = at(forecast(Condition.Rain, drizzle = true, mm = 0.1), seen(dry(), radar { 0.0 }))
        assertEquals("сейчас станция рядом сухая", Condition.Cloudy, drizzly.current.condition)
        assertEquals("отменённый дождь не оставляет миллиметров", 0.0, drizzly.strip(now)[0].precipitationMm, 0.0)
        assertTrue("дальше морось прогноза радар не отменяет", drizzly.strip(now)[1].drizzle)
    }

    @Test
    fun radarSnowInFrost() {
        val frosty = forecast().let { f -> f.copy(current = f.current.copy(temperature = -4.0), hours = f.hours.map { it.copy(temperature = -4.0) }) }
        val live = at(frosty, seen(null, radar { 0.8 }))
        assertEquals(Condition.Snow, live.current.condition)
        val next = live.strip(now)[1]
        assertEquals(Condition.Snow, next.condition)
        assertTrue(HourSnow.showsSnow(next.precipitationMm, next.snowfallCm))
    }

    @Test
    fun oldForecastHasNoNow() {
        assertNull(NowForecast.at(forecast(), null, now.plusSeconds(25 * 3600)))
    }

    @Test
    fun traceNamesTheSources() {
        val (_, trace) = NowForecast.traced(forecast(), seen(dry(), radar { 0.0 }), now)!!
        assertEquals(9.0, trace.station!!.temperatureC!!.value, 0.0)
        assertEquals(5.0, trace.model.temperature, 0.0)
        assertEquals(Wet.No, trace.radarSays)
        assertEquals(Wet.No, trace.stationSays)
        assertNull(NowForecast.traced(forecast(), null, now)!!.second.station)
    }
}
