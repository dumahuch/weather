package io.github.dumahuch.pogodaapp.home

import io.github.dumahuch.pogodaapp.data.AlertsSource
import io.github.dumahuch.pogodaapp.data.ForecastCache
import io.github.dumahuch.pogodaapp.data.ForecastSource
import io.github.dumahuch.pogodaapp.data.ObservationSource
import io.github.dumahuch.pogodaapp.location.GeoPoint
import io.github.dumahuch.pogodaapp.location.LocationSource
import io.github.dumahuch.pogodaapp.location.PlaceNamer
import io.github.dumahuch.pogodaapp.location.PollenRegionLocator
import io.github.dumahuch.pogodaapp.places.PlaceSuggestion
import io.github.dumahuch.pogodaapp.weather.ForecastException
import io.github.dumahuch.pogodaapp.weather.Observation
import io.github.dumahuch.pogodaapp.weather.Reading
import io.github.dumahuch.pogodaapp.weather.StationNow
import io.github.dumahuch.pogodaapp.weather.StationWeather
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** Предупреждения DWD на «Главной»: приходят вместе с прогнозом, только для Германии, их сбой ничего не ломает. */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelAlertsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private class Locations(var point: GeoPoint?) : LocationSource {
        override fun lastKnown(): GeoPoint? = point
        override suspend fun fresh(): GeoPoint? = point
    }

    private class Namer : PlaceNamer {
        override suspend fun nameOf(point: GeoPoint): String = "Hannover"
    }

    private class Forecasts(var raw: String?) : ForecastSource {
        override suspend fun fetchRaw(latitude: Double, longitude: Double): String = raw ?: throw ForecastException("нет сети")
    }

    private class Alerts(var raw: String?) : AlertsSource {
        var calls = 0

        override suspend fun fetchRaw(latitude: Double, longitude: Double): String {
            calls++
            return raw ?: throw ForecastException("нет сети")
        }
    }

    private class Germany(var inside: Boolean) : PollenRegionLocator {
        override suspend fun keyOf(latitude: Double, longitude: Double): Int? = if (inside) 92 else null
    }

    private class FixedClock(var now: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = now
    }

    private val hannover = GeoPoint(52.3745, 9.7386)
    private val now = Instant.parse("2026-10-28T11:20:00Z")

    private fun resource(path: String): String =
        checkNotNull(javaClass.classLoader?.getResource(path)).readText(Charsets.UTF_8)

    private lateinit var locations: Locations
    private lateinit var forecasts: Forecasts
    private lateinit var alerts: Alerts
    private lateinit var germany: Germany
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        locations = Locations(hannover)
        forecasts = Forecasts(resource("open-meteo/hannover.json"))
        alerts = Alerts(resource("brightsky/alerts-hannover.json"))
        germany = Germany(inside = true)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun model() = HomeViewModel(
        locations = locations,
        namer = Namer(),
        source = forecasts,
        cache = ForecastCache(File(folder.root, "cache.json")),
        clock = FixedClock(now),
        pollenRegions = germany,
        alerts = alerts,
        worker = dispatcher,
    )

    /** Станция теплее прогноза, адрес спрошенного места запоминается. */
    private class Observer(private val now: Instant) : ObservationSource {
        val asked = ArrayList<GeoPoint>()

        /** Ответ для этого места не приходит. */
        var silentAt: GeoPoint? = null
        override suspend fun observe(latitude: Double, longitude: Double, now: Instant): Observation {
            asked += GeoPoint(latitude, longitude)
            if (silentAt?.latitude == latitude) awaitCancellation()
            val station = StationNow(this.now, weather = Reading(StationWeather.Dry, 5_000.0, null), temperatureC = Reading(14.7, 5_000.0, null))
            return Observation(latitude, longitude, now, station, null)
        }
    }

    @Test
    fun observationCorrectsWhatIsOnScreenAndIsHandedToTheWidget() {
        val observer = Observer(now)
        val kept = ArrayList<Observation>()
        val clock = FixedClock(now)
        val model = HomeViewModel(
            locations, Namer(), forecasts, ForecastCache(File(folder.root, "cache.json")), clock, pollenRegions = germany,
            observer = observer, keepObservation = { kept += it }, worker = dispatcher,
        )
        model.onResumed(permissionGranted = true)
        assertEquals(1, observer.asked.size)
        val content = model.content()
        assertTrue("${content.forecast.current.temperature}", content.forecast.current.temperature > 14.0)
        assertEquals(content.forecast.current.temperature, content.strip.first().temperature, 0.0)
        assertEquals(RadarView.Failed, content.radar)
        assertNotNull(content.trace!!.temperatureShift)
        assertEquals(1, kept.size)
        model.onMinute(permissionGranted = true)
        assertEquals("раньше пяти минут не спрашивает", 1, observer.asked.size)
        clock.now = now.plusSeconds(301)
        model.onMinute(permissionGranted = true)
        assertEquals(2, observer.asked.size)
    }

    @Test
    fun anotherPlaceIsAskedEvenWhileTheFirstOneIsSilent() {
        val observer = Observer(now).apply { silentAt = hannover }
        val model = HomeViewModel(
            locations, Namer(), forecasts, ForecastCache(File(folder.root, "cache.json")), FixedClock(now), pollenRegions = germany,
            observer = observer, worker = dispatcher,
        )
        model.onResumed(permissionGranted = true)
        assertEquals(RadarView.Loading, model.content().radar)
        model.preview(PlaceSuggestion("Berlin", null, null, "DE", 52.52, 13.4))
        assertEquals(listOf(hannover.latitude, 52.52), observer.asked.map { it.latitude })
        assertNotNull(model.content().trace!!.temperatureShift)
    }

    private fun HomeViewModel.content(): HomeUiState.Content {
        val current = state.value
        assertTrue("ожидалось содержимое, а есть $current", current is HomeUiState.Content)
        return current as HomeUiState.Content
    }

    @Test
    fun alertsArriveWithTheForecast() {
        val model = model()
        model.onResumed(permissionGranted = true)

        assertEquals(1, alerts.calls)
        val set = model.content().alerts
        assertNotNull(set)
        assertEquals("Stadt Hannover", set!!.area)
        assertEquals(3, set.alerts.size)
        // Показ: самое серьёзное (гроза, уровень 3) первым.
        assertTrue(set.shownAt(now).first().id.endsWith("storm-1"))
    }

    @Test
    fun outsideGermanyNothingIsRequested() {
        germany.inside = false
        val model = model()
        model.onResumed(permissionGranted = true)

        assertEquals(0, alerts.calls)
        val set = model.content().alerts
        assertTrue("вне Германии пусто: ${set?.alerts}", set == null || set.alerts.isEmpty())
    }

    @Test
    fun failureDoesNotBreakTheForecast() {
        alerts.raw = null
        val model = model()
        model.onResumed(permissionGranted = true)

        val content = model.content()
        assertFalse(content.offline)
        assertNull(content.alerts)
    }

    @Test
    fun brokenAnswerDoesNotBreakTheForecast() {
        alerts.raw = "не json"
        val model = model()
        model.onResumed(permissionGranted = true)
        assertNull(model.content().alerts)
    }

    @Test
    fun lastAlertsStayWhenTheNextRequestFails() {
        val model = model()
        model.onResumed(permissionGranted = true)
        assertNotNull(model.content().alerts)

        alerts.raw = null
        model.refresh(permissionGranted = true)
        assertEquals(2, alerts.calls)
        assertEquals(3, model.content().alerts?.alerts?.size)
    }

    @Test
    fun withoutSourceThereAreNoAlerts() {
        val model = HomeViewModel(
            locations = locations,
            namer = Namer(),
            source = forecasts,
            cache = ForecastCache(File(folder.root, "cache.json")),
            clock = FixedClock(now),
            pollenRegions = germany,
            worker = dispatcher,
        )
        model.onResumed(permissionGranted = true)
        assertNull(model.content().alerts)
    }
}
