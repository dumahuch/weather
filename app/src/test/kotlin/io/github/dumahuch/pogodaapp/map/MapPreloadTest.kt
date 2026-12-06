package io.github.dumahuch.pogodaapp.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Фоновая подгрузка карты (0.8.151): когда просыпается, что подгружается и как переживает сбои. */
class MapPreloadTest {

    private val now = Instant.parse("2026-11-10T19:52:00Z")

    private fun utc(text: String) = Instant.parse("2026-11-10T${text}:00Z")

    @Test
    fun checksTheRunFortyFiveMinutesAfterItsStart() {
        // 19:52: идёт прогон 18 UTC (с 18:45 по 21:45 по времени проверки).
        assertEquals(utc("18:00"), MapPreload.runAt(now))
        assertEquals(utc("18:00"), MapPreload.runAt(utc("18:45")))
        assertEquals(utc("15:00"), MapPreload.runAt(utc("18:44")))
        assertEquals(utc("21:45"), MapPreload.nextCheck(now))
        // Ровно в момент проверки следующая уже через три часа.
        assertEquals(utc("21:45").plus(Duration.ofHours(3)), MapPreload.nextCheck(utc("21:45")))
    }

    @Test
    fun retriesEveryTenMinutesForAnHourThenWaitsForTheNextRun() {
        assertEquals(utc("21:45"), MapPreload.nextWake(now, retry = false))
        assertEquals(utc("19:02"), MapPreload.nextWake(utc("18:52"), retry = true))
        assertEquals(utc("19:45"), MapPreload.nextWake(utc("19:35"), retry = true))
        // 19:45 это ещё в пределах часа после первой проверки (18:45 плюс час), 19:55 уже нет.
        assertEquals(utc("21:45"), MapPreload.nextWake(utc("19:45"), retry = true))
        assertEquals(utc("21:45"), MapPreload.nextWake(now, retry = true))
    }

    @Test
    fun stopsWhenTheMapWasNotOpenedForADay() {
        assertFalse(MapPreload.wanted(null, now))
        assertTrue(MapPreload.wanted(now.minus(Duration.ofHours(23)), now))
        assertTrue(MapPreload.wanted(now.minus(Duration.ofHours(24)), now))
        assertFalse(MapPreload.wanted(now.minus(Duration.ofHours(25)), now))
    }

    @Test
    fun readyRunIsOneWhoseLastHourOfTheRulerIsListed() {
        // Конец шкалы 22:45, ближайший час 23:00, от старта прогона 18 UTC это пятый час.
        assertEquals(5, MapPreload.lastLead(utc("18:00"), now))
    }

    @Test
    fun hoursOfThreeLayersAndModelRainAfterRadar() {
        val tasks = MapPreload.tasks(now)
        fun of(kind: PreloadKind) = tasks.filter { it.kind == kind }.map { it.time }
        // Часы с 18:00 до 23:00 по шесть, все целые.
        assertEquals(6, of(PreloadKind.Clouds).size)
        assertEquals(of(PreloadKind.Clouds), of(PreloadKind.Wind))
        assertEquals(of(PreloadKind.Clouds), of(PreloadKind.Temperature))
        assertEquals(utc("18:00"), of(PreloadKind.Clouds).first())
        assertTrue(of(PreloadKind.Clouds).all { it.epochSecond % 3600 == 0L })
        // Дождь модели только после радара, шаг 15 минут, до конца шкалы.
        val rain = of(PreloadKind.Rain)
        assertTrue(rain.none { MapTimeline.fromRadar(it, now) })
        assertEquals(listOf(utc("22:00"), utc("22:15"), utc("22:30"), utc("22:45")), rain)
        // Порядок по времени.
        assertEquals(tasks.map { it.time }.sorted(), tasks.map { it.time })
    }

    @Test
    fun everyTaskIsRunOnce() {
        val seen = ConcurrentHashMap<PreloadTask, Int>()
        val tasks = MapPreload.tasks(now)
        val result = MapPreload.run(tasks, stop = { false }) { seen.merge(it, 1, Int::plus) }
        assertEquals(tasks.size, result.done)
        assertEquals(0, result.failed)
        assertTrue(seen.values.all { it == 1 })
        assertEquals(tasks.toSet(), seen.keys)
    }

    @Test
    fun failedFrameDoesNotStopTheRestButThreeInARowStopTheKind() {
        val tasks = MapPreload.tasks(now)
        val windDone = AtomicInteger()
        val result = MapPreload.run(tasks, stop = { false }) { task ->
            when (task.kind) {
                // Облака: первый кадр не удался, остальные да.
                PreloadKind.Clouds -> if (task.time == tasks.first { it.kind == PreloadKind.Clouds }.time) error("нет файла")
                // Дождь: всё не удаётся, поток останавливается после трёх подряд.
                PreloadKind.Rain -> error("нет сети")
                else -> windDone.incrementAndGet()
            }
        }
        assertEquals(1 + 3, result.failed)
        assertEquals(6 - 1 + windDone.get(), result.done)
        assertEquals(12, windDone.get())
    }

    @Test
    fun stopRequestEndsWorkBetweenFrames() {
        val count = AtomicInteger()
        val tasks = MapPreload.tasks(now)
        val result = MapPreload.run(tasks, stop = { count.get() >= 5 }) { count.incrementAndGet() }
        assertTrue(result.done < tasks.size)
        assertFalse(result.done == 0)
    }
}
