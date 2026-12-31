package io.github.dumahuch.pogodaapp.home

import io.github.dumahuch.pogodaapp.data.AirQualitySource
import io.github.dumahuch.pogodaapp.data.EuropePollenSource
import io.github.dumahuch.pogodaapp.data.ForecastCache
import io.github.dumahuch.pogodaapp.data.ForecastSource
import io.github.dumahuch.pogodaapp.data.PollenSource
import io.github.dumahuch.pogodaapp.location.GeoPoint
import io.github.dumahuch.pogodaapp.location.LocationSource
import io.github.dumahuch.pogodaapp.location.PlaceNamer
import io.github.dumahuch.pogodaapp.location.PollenRegionLocator
import io.github.dumahuch.pogodaapp.weather.Area
import io.github.dumahuch.pogodaapp.weather.PollenKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** За границей: пыльца из модели по Европе, без плиток того, чего для места нет. */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelAbroadTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val dispatcher = UnconfinedTestDispatcher()
    private val now = Instant.parse("2026-10-28T11:20:00Z")
    private val paris = GeoPoint(48.8566, 2.3522)
    private val newYork = GeoPoint(40.7128, -74.006)

    private var dwdCalls = 0
    private var europeCalls = 0

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun pollen(grass: String): String {
        val start = Instant.parse("2026-10-27T23:00:00Z").epochSecond
        val times = (0 until 72).joinToString(",") { (start + it * 3600L).toString() }
        val values = List(72) { grass }.joinToString(",")
        return """{"utc_offset_seconds":3600,"hourly":{"time":[$times],"grass_pollen":[$values]}}"""
    }

    private fun air(value: String) = """{"hourly":{"time":[${now.epochSecond - 600}],"european_aqi":[$value]}}"""

    private fun model(point: GeoPoint, germanKey: Int?, europe: String = pollen("40"), airRaw: String = air("23")): HomeViewModel {
        val forecast = checkNotNull(javaClass.classLoader?.getResource("open-meteo/hannover.json")).readText(Charsets.UTF_8)
        val locations = object : LocationSource {
            override fun lastKnown(): GeoPoint = point
            override suspend fun fresh(): GeoPoint = point
        }
        val namer = object : PlaceNamer {
            override suspend fun nameOf(point: GeoPoint): String? = null
        }
        val model = HomeViewModel(
            locations = locations,
            namer = namer,
            source = object : ForecastSource {
                override suspend fun fetchRaw(latitude: Double, longitude: Double): String = forecast
            },
            cache = ForecastCache(File(folder.root, "cache.json")),
            clock = Clock.fixed(now, ZoneOffset.UTC),
            air = object : AirQualitySource {
                override suspend fun fetchRaw(latitude: Double, longitude: Double): String = airRaw
            },
            pollenSource = object : PollenSource {
                override suspend fun fetchRaw(): String {
                    dwdCalls++
                    return "{}"
                }
            },
            pollenRegions = object : PollenRegionLocator {
                override suspend fun keyOf(latitude: Double, longitude: Double): Int? = germanKey
            },
            europePollen = object : EuropePollenSource {
                override suspend fun fetchRaw(latitude: Double, longitude: Double): String {
                    europeCalls++
                    return europe
                }
            },
            worker = dispatcher,
        )
        model.onResumed(permissionGranted = true)
        return model
    }

    private fun HomeViewModel.content() = state.value as HomeUiState.Content

    @Test
    fun inEuropePollenComesFromTheModelAndThereIsNoMap() {
        val model = model(paris, germanKey = null)
        val content = model.content()
        assertEquals(0, dwdCalls)
        assertEquals(1, europeCalls)
        assertEquals(PollenStatus.Loaded, content.pollenStatus)
        assertEquals(listOf(PollenKind.Grass), content.pollen!!.kinds)
        assertEquals(Area.Europe, content.area)
        assertEquals(Area.Europe, model.homeArea.value)
        assertTrue(content.airCovered)
    }

    @Test
    fun outsideEuropeNothingIsAskedAndTilesAreGone() {
        val model = model(newYork, germanKey = null, airRaw = air("null"))
        val content = model.content()
        assertEquals(0, europeCalls)
        assertEquals(PollenStatus.NotCovered, content.pollenStatus)
        assertNull(content.pollen)
        assertFalse(content.airCovered)
        assertEquals(Area.Elsewhere, content.area)
        assertEquals(Area.Elsewhere, model.homeArea.value)
    }

    @Test
    fun outOfSeasonModelHidesTheTile() {
        val content = model(paris, germanKey = null, europe = pollen("null")).content()
        assertEquals(PollenStatus.NotCovered, content.pollenStatus)
        assertNull(content.pollen)
    }

    @Test
    fun brokenModelAnswerIsAFailureNotAbsence() {
        val content = model(paris, germanKey = null, europe = "<html>").content()
        assertEquals(PollenStatus.Unavailable, content.pollenStatus)
    }

    @Test
    fun inGermanyEverythingStaysAsItWas() {
        val content = model(GeoPoint(52.3745, 9.7386), germanKey = 92).content()
        assertEquals(1, dwdCalls)
        assertEquals(0, europeCalls)
        assertEquals(Area.Germany, content.area)
    }
}
