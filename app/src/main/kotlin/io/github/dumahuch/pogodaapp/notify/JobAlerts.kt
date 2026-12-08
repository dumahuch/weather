package io.github.dumahuch.pogodaapp.notify

import io.github.dumahuch.pogodaapp.data.AlertsSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Один запрос предупреждений DWD на один запуск фоновой задачи (08.12.2026), как [JobForecast] для прогноза: виджет и
 * уведомления о предупреждениях берут общий ответ. Первый, кому он нужен, делает запрос, остальные получают тот же ответ
 * или ту же ошибку. Для другого места запрос делается заново. Экземпляр живёт один запуск задачи.
 */
class JobAlerts(private val source: AlertsSource) {
    private val lock = Mutex()
    private var key: Pair<Double, Double>? = null
    private var result: Result<String>? = null

    /** Сырой ответ для места; при сбое бросает ту же ошибку, что и источник. */
    suspend fun raw(latitude: Double, longitude: Double): String = lock.withLock {
        val wanted = latitude to longitude
        val known = result
        if (known != null && key == wanted) return@withLock known.getOrThrow()
        val fresh = try {
            Result.success(source.fetchRaw(latitude, longitude))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
        key = wanted
        result = fresh
        fresh.getOrThrow()
    }
}
