package io.github.dumahuch.pogodaapp.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * Шкала времени карты (0.8.151): одна, от полутора часов назад до трёх часов вперёд; около «сейчас» шаг 5 минут пока
 * есть радар, дальше 15 минут, как дождь ICON-D2.
 */
class MapTimelineTest {

    private val zone = ZoneId.of("Europe/Berlin")

    /** Пн 09.11.2026, 20:52:30 по Берлину. */
    private val now = Instant.parse("2026-11-09T19:52:30Z")

    private fun utc(text: String) = Instant.parse("2026-11-09T${text}:00Z")

    @Test
    fun anchorIsLastRadarFrame() {
        assertEquals(utc("19:50"), MapTimeline.anchor(now))
    }

    @Test
    fun rulerRunsFromNinetyMinutesBackToThreeHoursAhead() {
        val (start, end) = MapTimeline.range(now)
        assertEquals(utc("18:20"), start)
        // Конец на четверти часа: 19:50 плюс три часа это 22:50, четверть до него 22:45.
        assertEquals(utc("22:45"), end)
    }

    @Test
    fun nearNowSnapsToFiveMinutesAfterRadarToQuarterHours() {
        assertEquals(utc("19:55"), MapTimeline.snap(utc("19:53"), now))
        assertEquals(utc("19:50"), MapTimeline.snap(utc("19:52"), now))
        // Радар кончается в 21:50 (два часа от «сейчас»), дальше четверти часа.
        assertEquals(utc("21:50"), MapTimeline.snap(utc("21:52"), now))
        assertEquals(utc("22:15"), MapTimeline.snap(utc("22:11"), now))
        assertEquals(utc("22:00"), MapTimeline.snap(utc("21:58"), now))
    }

    @Test
    fun snapKeepsTimeInsideTheRuler() {
        assertEquals(utc("18:20"), MapTimeline.snap(utc("12:00"), now))
        assertEquals(utc("22:45"), MapTimeline.snap(Instant.parse("2026-11-12T00:00:00Z"), now))
    }

    @Test
    fun framesAreExactlyThePlacesTheRulerCanStopOn() {
        val (start, end) = MapTimeline.range(now)
        val frames = MapTimeline.frames(start, end, now)
        // 43 кадра радара по 5 минут (с 18:20 до 21:50) и четыре четверти часа модели.
        assertEquals(47, frames.size)
        assertEquals(start, frames.first())
        assertEquals(end, frames.last())
        assertTrue(frames.all { MapTimeline.snap(it, now) == it })
        assertEquals(Duration.ofMinutes(5), Duration.between(frames[0], frames[1]))
        assertEquals(listOf(utc("22:00"), utc("22:15"), utc("22:30"), utc("22:45")), frames.takeLast(4))
    }

    @Test
    fun ticksAreQuarterHoursWithMajorEveryHour() {
        val ticks = MapTimeline.ticks(now, zone)
        assertEquals(utc("18:30"), ticks.first().time)
        assertEquals(utc("22:45"), ticks.last().time)
        assertEquals(18, ticks.size)
        assertEquals(listOf(utc("19:00"), utc("20:00"), utc("21:00"), utc("22:00")), ticks.filter { it.major }.map { it.time })
    }

    @Test
    fun playFramesCoverTheWholeRulerAndHourlyKeepsWholeHours() {
        val frames = MapTimeline.playFrames(now)
        assertEquals(utc("18:30"), frames.first())
        assertEquals(utc("22:45"), frames.last())
        assertTrue(frames.zipWithNext().all { (a, b) -> Duration.between(a, b) == Duration.ofMinutes(15) })
        assertEquals(
            listOf(utc("19:00"), utc("20:00"), utc("21:00"), utc("22:00")),
            MapTimeline.playFrames(now, hourly = true),
        )
    }

    @Test
    fun rainSourceAndFrames() {
        assertTrue(MapTimeline.fromRadar(utc("21:50"), now))
        assertFalse(MapTimeline.fromRadar(utc("21:55"), now))
        assertEquals(utc("16:00"), MapTimeline.modelRainFrame(utc("15:00")))
        assertEquals(utc("21:00"), MapTimeline.cloudHour(utc("20:35")))
        assertTrue(MapTimeline.isForecast(utc("19:55"), now))
        assertFalse(MapTimeline.isForecast(utc("19:50"), now))
    }

    @Test
    fun piecesOfOneTimeAreRainFrameAndHour() {
        val all = PreloadKind.entries.toSet()
        assertEquals(
            listOf(PreloadTask(PreloadKind.Rain, utc("20:25")), PreloadTask(PreloadKind.Clouds, utc("20:00")), PreloadTask(PreloadKind.Temperature, utc("20:00")), PreloadTask(PreloadKind.Wind, utc("20:00"))),
            MapTimeline.piecesAt(all, utc("20:25"), now),
        )
        // После радара кадр дождя это сама четверть часа модели.
        assertEquals(PreloadTask(PreloadKind.Rain, utc("22:15")), MapTimeline.piecesAt(setOf(PreloadKind.Rain), utc("22:15"), now).single())
        assertEquals(listOf(PreloadTask(PreloadKind.Wind, utc("22:00"))), MapTimeline.piecesAt(setOf(PreloadKind.Wind), utc("22:15"), now))
    }

    @Test
    fun piecesOfALayerAreEverythingItNeedsOnce() {
        fun count(kinds: Set<PreloadKind>, kind: PreloadKind) = MapTimeline.pieces(kinds, now).count { it.kind == kind }
        val all = PreloadKind.entries.toSet()
        // Дождь: 43 кадра радара и четыре кадра модели; часы 18...23 по шесть на облака, температуру и ветер.
        assertEquals(47, count(all, PreloadKind.Rain))
        assertEquals(6, count(all, PreloadKind.Clouds))
        assertEquals(6, count(all, PreloadKind.Temperature))
        assertEquals(6, count(all, PreloadKind.Wind))
        assertEquals(47 + 18, MapTimeline.pieces(all, now).size)
        assertEquals(6, MapTimeline.pieces(setOf(PreloadKind.Wind), now).size)
        assertTrue(MapTimeline.pieces(emptySet(), now).isEmpty())
    }

    private fun task(kind: PreloadKind, time: String) = PreloadTask(kind, utc(time))

    @Test
    fun warmUpTakesSelectedLayerFirstThenFingerZoneThenFutureThenPast() {
        val pending = mutableSetOf(
            task(PreloadKind.Rain, "20:00"),
            task(PreloadKind.Wind, "22:00"),
            task(PreloadKind.Wind, "20:00"),
            task(PreloadKind.Wind, "18:00"),
        )
        val rank = { kind: PreloadKind -> if (kind == PreloadKind.Wind) 0 else 1 }
        val order = mutableListOf<PreloadTask>()
        while (pending.isNotEmpty()) {
            MapTimeline.nextToWarm(pending, rank, utc("19:50"), now)!!.also { order += it; pending -= it }
        }
        // Ветер выбран: рядом со шкалой (20:00), будущее (22:00), прошлое (18:00); дождь другого слоя в конце.
        assertEquals(
            listOf(task(PreloadKind.Wind, "20:00"), task(PreloadKind.Wind, "22:00"), task(PreloadKind.Wind, "18:00"), task(PreloadKind.Rain, "20:00")),
            order,
        )
    }

    @Test
    fun warmUpFollowsTheFingerIntoThePast() {
        val pending = listOf(task(PreloadKind.Wind, "18:00"), task(PreloadKind.Wind, "22:00"), task(PreloadKind.Wind, "20:00"))
        assertEquals(task(PreloadKind.Wind, "18:00"), MapTimeline.nextToWarm(pending, { 0 }, utc("18:20"), now))
    }

    @Test
    fun warmUpOfEmptyQueueIsNull() {
        assertNull(MapTimeline.nextToWarm(emptyList(), { 0 }, utc("19:50"), now))
    }
}
