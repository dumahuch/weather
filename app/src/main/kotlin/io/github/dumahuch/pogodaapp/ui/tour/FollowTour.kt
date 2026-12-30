package io.github.dumahuch.pogodaapp.ui.tour

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import io.github.dumahuch.pogodaapp.home.HourWater
import io.github.dumahuch.pogodaapp.tour.TourScene
import io.github.dumahuch.pogodaapp.weather.HourPoint

/** Открывает экран, о котором говорит подсказка, а после показа «Главную»: [onScene] ведёт приложение. */
@Composable
internal fun FollowTour(tour: TourModel?, onScene: suspend (TourScene) -> Unit) {
    val go by rememberUpdatedState(onScene)
    LaunchedEffect(tour?.scene, tour?.returning) {
        val scene = tour?.scene ?: return@LaunchedEffect
        // Закрыли посреди перехода: прежний заход обрывается, а на «Главную» возвращает уже следующий.
        val ending = tour.returning
        try {
            go(scene)
        } finally {
            if (ending) tour.returned()
        }
    }
}

/** Лента часов в показе: открывает час, доматывает до дождя, а потом возвращает всё как было. [onSelect] время часа. */
@Composable
internal fun FollowTourHours(points: List<HourPoint>, openable: (Int) -> Boolean, scroll: ScrollState, column: Dp, onSelect: (Long?) -> Unit) {
    val scene = LocalTour.current?.scene
    val width = with(LocalDensity.current) { column.toPx() }
    LaunchedEffect(scene) {
        when (scene) {
            null -> Unit
            TourScene.HomeHour -> {
                scroll.animateScrollTo(0)
                val index = if (points.size > SHOWN_HOUR && openable(SHOWN_HOUR)) SHOWN_HOUR else points.indices.firstOrNull(openable)
                onSelect(index?.let { points[it].time.epochSecond })
            }
            TourScene.HomeRain -> {
                onSelect(null)
                val rain = HourWater.telling(points) ?: return@LaunchedEffect
                // Начало дождя уже на виду: лента стоит. Иначе перед ним остаётся сухой час.
                val seen = (minOf(rain.last, rain.first + 1) + 1) * width <= scroll.viewportSize
                scroll.animateScrollTo(if (seen) 0 else ((rain.first - 1) * width).toInt())
            }
            else -> {
                onSelect(null)
                scroll.animateScrollTo(0)
            }
        }
    }
}

/** Какой час открывает показ: не первый, чтобы было видно, что нажать можно любой. */
private const val SHOWN_HOUR = 2
