package io.github.dumahuch.pogodaapp.map

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** Очередь подгрузки кадров карты: одна ошибка не ломает остальное. */
class WarmQueueTest {

    private val pauses = listOf(Duration.ofMillis(1), Duration.ofMillis(1))

    private fun queue(
        parallel: Int = 1,
        allowed: () -> Boolean = { true },
        settled: MutableList<Int> = CopyOnWriteArrayList(),
        log: MutableList<String> = CopyOnWriteArrayList(),
        load: suspend (Int) -> Boolean,
    ) = WarmQueue(
        parallel = parallel,
        pauses = pauses,
        next = { pending -> pending.minOrNull() },
        allowed = allowed,
        load = load,
        settled = { settled += it },
        log = { log += it },
    )

    @Test
    fun everyKeyIsLoadedOnceInThePriorityOrder() = runBlocking {
        val order = CopyOnWriteArrayList<Int>()
        val settled = CopyOnWriteArrayList<Int>()
        val failed = queue(settled = settled) { order += it; true }.run(listOf(5, 1, 3, 2, 4))
        assertTrue(failed.isEmpty())
        assertEquals(listOf(1, 2, 3, 4, 5), order)
        assertEquals(order, settled)
    }

    @Test
    fun oneFailingKeyDoesNotStopTheOthers() = runBlocking {
        val settled = CopyOnWriteArrayList<Int>()
        val failed = queue(parallel = 3, settled = settled) { it != 3 }.run((1..10).toList())
        assertEquals(setOf(3), failed)
        assertEquals((1..10).filter { it != 3 }.toSet(), settled.toSet())
    }

    @Test
    fun unexpectedExceptionIsCaughtOnItsKeyAndLogged() = runBlocking {
        val log = CopyOnWriteArrayList<String>()
        val settled = CopyOnWriteArrayList<Int>()
        val failed = queue(parallel = 2, settled = settled, log = log) {
            if (it == 2) throw IllegalStateException("сломан разбор") else true
        }.run(listOf(1, 2, 3, 4))
        assertEquals(setOf(2), failed)
        assertEquals(setOf(1, 3, 4), settled.toSet())
        assertTrue(log.any { "сломан разбор" in it })
    }

    @Test
    fun brokenSettledCallbackDoesNotFailTheKey() = runBlocking {
        val log = CopyOnWriteArrayList<String>()
        val queue = WarmQueue(
            parallel = 1,
            pauses = pauses,
            next = { pending: Collection<Int> -> pending.minOrNull() },
            allowed = { true },
            load = { true },
            settled = { error("счётчик не обновился") },
            log = { log += it },
        )
        assertTrue(queue.run(listOf(1, 2)).isEmpty())
        assertEquals(2, log.size)
    }

    @Test
    fun failedKeyIsTriedAgainAfterThePause() = runBlocking {
        val tries = AtomicInteger()
        val failed = queue { if (it == 2) tries.incrementAndGet() >= 2 else true }.run(listOf(1, 2, 3))
        assertTrue(failed.isEmpty())
        assertEquals(2, tries.get())
    }

    @Test
    fun fourFailuresInARowStopThePassAndTheRestWaitsForThePause() = runBlocking {
        // Связи нет первые четыре запроса: проход останавливается, не тратя запросы на остальные.
        val calls = AtomicInteger()
        val failed = queue { calls.incrementAndGet() > 4 }.run((1..10).toList())
        assertTrue(failed.isEmpty())
        // 4 неудачи в первом проходе и потом все десять во втором.
        assertEquals(14, calls.get())
    }

    @Test
    fun hopelessKeysEndAfterTheLastPause() = runBlocking {
        val calls = AtomicInteger()
        val failed = queue { calls.incrementAndGet(); false }.run(listOf(1, 2, 3))
        assertEquals(setOf(1, 2, 3), failed)
        // Первый проход и два повтора, в каждом до четырёх неудач подряд: всего три прохода по три кадра.
        assertEquals(9, calls.get())
    }

    @Test
    fun stopsBetweenKeysWhenNotAllowedAnyMore() = runBlocking {
        val loaded = AtomicInteger()
        val failed = queue(allowed = { loaded.get() < 3 }) { loaded.incrementAndGet(); true }.run((1..10).toList())
        assertEquals(3, loaded.get())
        assertEquals((4..10).toSet(), failed)
    }

    @Test
    fun cancellationGoesUpAndStopsTheWork() = runBlocking {
        val started = AtomicInteger()
        val job = async {
            queue { started.incrementAndGet(); delay(10_000); true }.run(listOf(1, 2, 3))
        }
        while (started.get() == 0) delay(5)
        job.cancel()
        var cancelled = false
        try {
            job.await()
        } catch (e: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
        assertEquals(1, started.get())
    }
}
