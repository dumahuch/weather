package io.github.dumahuch.pogodaapp.map

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

/**
 * Одна очередь заранее подгружаемых кадров карты (0.8.151). Устроена так, чтобы одна ошибка не ломала всё:
 *  - единица очереди один кадр [K]; сбой кадра (ответ [load] `false` или любое исключение) помечает только его, остальные
 *    идут дальше;
 *  - неожиданное исключение в кадре (не отмена) попадает в [log] и считается сбоем этого кадра, он не обрывает работников;
 *  - [BREAKER] сбоев подряд (пропала связь, DWD не отвечает) останавливают проход: остаток ждёт паузы из [pauses]
 *    и пробуется ещё раз, а не тратит запросы впустую;
 *  - что взять следующим, решает [next] при каждом выборе (очередь идёт за пальцем и за выбранным слоем);
 *  - [allowed] проверяется перед каждым кадром (пошла анимация, пропал Wi-Fi: очередь останавливается между кадрами).
 *
 * Не загрузившиеся кадры после всех повторов возвращает [run]; отмену (уход с карты, смена слоя) очередь пропускает
 * наверх, как положено корутинам.
 */
class WarmQueue<K : Any>(
    private val parallel: Int,
    private val pauses: List<Duration>,
    private val next: (Collection<K>) -> K?,
    private val allowed: () -> Boolean,
    private val load: suspend (K) -> Boolean,
    private val settled: (K) -> Unit = {},
    private val log: (String) -> Unit = {},
) {
    /** Прогоняет [keys] через очередь с повторами; возвращает кадры, которые так и не загрузились. */
    suspend fun run(keys: Collection<K>): Set<K> {
        var pending: Set<K> = keys.toSet()
        for (pause in listOf(Duration.ZERO) + pauses) {
            if (pending.isEmpty() || !allowed()) break
            delay(pause.toMillis())
            pending = pass(pending)
        }
        return pending
    }

    /** Один проход; возвращает кадры, которые не загрузились или не дошли до загрузки. */
    private suspend fun pass(keys: Set<K>): Set<K> {
        val waiting = keys.toMutableSet()
        val failed = HashSet<K>()
        val streak = AtomicInteger()
        coroutineScope {
            repeat(parallel) {
                launch {
                    while (allowed() && streak.get() < BREAKER) {
                        val key = synchronized(waiting) { next(waiting)?.also { waiting.remove(it) } } ?: break
                        if (loaded(key)) {
                            streak.set(0)
                            settle(key)
                        } else {
                            streak.incrementAndGet()
                            synchronized(failed) { failed += key }
                        }
                    }
                }
            }
        }
        return failed + waiting
    }

    private suspend fun loaded(key: K): Boolean = try {
        load(key)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log("$key: ${e.message}")
        false
    }

    private fun settle(key: K) {
        try {
            settled(key)
        } catch (e: Exception) {
            log("$key: ${e.message}")
        }
    }

    private companion object {
        /** Сбоев подряд, после которых проход останавливается до следующей паузы. */
        const val BREAKER = 4
    }
}
