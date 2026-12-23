package io.github.dumahuch.pogodaapp.ui

import androidx.compose.runtime.staticCompositionLocalOf
import java.time.Instant

/**
 * Часы экранов: в приложении настоящее время, в проверке вёрстки заданное, чтобы её итог не зависел от того, когда
 * она запущена (22.12.2026 подпись «Главной» обрезалась только после полудня, и сборка падала через раз).
 */
val LocalScreenClock = staticCompositionLocalOf<() -> Instant> { { Instant.now() } }
