package io.github.dumahuch.pogodaapp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlinx.coroutines.delay
import java.time.Instant

/**
 * Часы экранов: в приложении идут по минутам ([rememberScreenClock]), в проверке вёрстки время задано, чтобы её итог не
 * зависел от того, когда она запущена (22.12.2026 подпись «Главной» обрезалась только после полудня, и сборка падала
 * через раз). Экран зовёт их прямо в композиции, тогда каждую минуту он пересчитывает «сейчас» сам.
 */
val LocalScreenClock = staticCompositionLocalOf<() -> Instant> { { Instant.now() } }

/** Часы приложения: новая минута каждую минуту и сразу при возвращении на экран; в фоне стоят. */
@Composable
internal fun rememberScreenClock(): () -> Instant {
    var started by remember { mutableStateOf(true) }
    LifecycleStartEffect(Unit) {
        started = true
        onStopOrDispose { started = false }
    }
    val minute = rememberMinute(started)
    return remember(minute) { { minute.value } }
}

/** Текущий момент, обновляется в начале каждой минуты, пока [running], и сразу, когда [running] возвращается. */
@Composable
internal fun rememberMinute(running: Boolean): State<Instant> = produceState(Instant.now(), running) {
    while (running) {
        val moment = Instant.now()
        value = moment
        delay(MILLIS_PER_MINUTE - moment.toEpochMilli() % MILLIS_PER_MINUTE + AFTER_MINUTE_MILLIS)
    }
}

private const val MILLIS_PER_MINUTE = 60_000L

/** Запас, чтобы проснуться уже в новой минуте. */
private const val AFTER_MINUTE_MILLIS = 50L
