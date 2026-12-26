package io.github.dumahuch.pogodaapp.home

import io.github.dumahuch.pogodaapp.data.ObservationSource
import io.github.dumahuch.pogodaapp.location.GeoPoint
import io.github.dumahuch.pogodaapp.location.PollenRegionLocator
import io.github.dumahuch.pogodaapp.weather.Observation
import io.github.dumahuch.pogodaapp.weather.RadarFrame
import io.github.dumahuch.pogodaapp.weather.StationNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class ObservationFeedTest {
    private var now: Instant = Instant.parse("2026-12-26T09:20:00Z")
    private val clock = object : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId) = this
        override fun instant() = now
    }
    private val hannover = GeoPoint(52.37, 9.73)
    private val istanbul = GeoPoint(41.0, 29.0)
    private val germany = object : PollenRegionLocator {
        override suspend fun keyOf(latitude: Double, longitude: Double): Int? = if (latitude > 47) 1 else null
    }
    private var radarWorks = true
    private val kept = ArrayList<Observation>()
    private val source = object : ObservationSource {
        override suspend fun observe(latitude: Double, longitude: Double, now: Instant) = Observation(
            latitude, longitude, now, StationNow(now),
            if (radarWorks && latitude > 47) (0..25).map { RadarFrame(now.plusSeconds(it * 300L), 0.0) } else null,
        )
    }

    private fun feed(saved: Observation? = null) = ObservationFeed(source, germany, clock, Dispatchers.Unconfined, { saved }, { kept += it })

    @Test
    fun radarCardGoesFromLoadingToFramesAndIsAbsentAbroad() = runBlocking {
        val feed = feed()
        assertEquals(RadarView.Loading, feed.radarFor(hannover))
        feed.fetch(hannover)
        assertTrue(feed.radarFor(hannover) is RadarView.Ready)
        assertEquals("для другого места ещё не спрашивали", RadarView.Loading, feed.radarFor(istanbul))
        feed.fetch(istanbul)
        assertEquals(RadarView.Outside, feed.radarFor(istanbul))
        assertNull("прежнее место забыто", feed.seenFor(hannover))
    }

    @Test
    fun framesOutliveAFailureUntilTheyAreInThePast() = runBlocking {
        val feed = feed()
        feed.fetch(hannover)
        radarWorks = false
        now = now.plusSeconds(600)
        feed.fetch(hannover)
        assertTrue(feed.radarFor(hannover) is RadarView.Ready)
        now = now.plusSeconds(3 * 3600)
        assertEquals(RadarView.Failed, feed.radarFor(hannover))
    }

    @Test
    fun asksEveryFiveMinutesOrAtOnceForAnotherPlace() = runBlocking {
        val feed = feed()
        assertTrue(feed.isDue(hannover))
        feed.fetch(hannover)
        assertFalse(feed.isDue(hannover))
        assertTrue(feed.isDue(istanbul))
        now = now.plusSeconds(300)
        assertTrue(feed.isDue(hannover))
    }

    @Test
    fun savedObservationIsShownFirstAndTheNewOneIsHandedOn() = runBlocking {
        val saved = Observation(52.37, 9.73, now, StationNow(now, "прежняя"), null)
        val feed = feed(saved)
        feed.restore(istanbul)
        assertNull("запись о другом месте", feed.seenFor(istanbul))
        feed.restore(hannover)
        assertEquals(saved, feed.seenFor(hannover))
        feed.fetch(hannover)
        assertEquals(1, kept.size)
        assertEquals(feed.seenFor(hannover), kept.single())
    }

    @Test
    fun withoutASourceNothingIsAsked() = runBlocking {
        val feed = ObservationFeed(null, germany, clock)
        assertFalse(feed.fetch(hannover))
        assertEquals(RadarView.Loading, feed.radarFor(hannover))
    }
}
