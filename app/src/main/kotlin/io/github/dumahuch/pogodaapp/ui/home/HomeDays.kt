package io.github.dumahuch.pogodaapp.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.Metric
import io.github.dumahuch.pogodaapp.forecast.Tomorrow
import io.github.dumahuch.pogodaapp.forecast.tomorrowOf
import io.github.dumahuch.pogodaapp.home.HomeUiState
import io.github.dumahuch.pogodaapp.tour.TourTarget
import io.github.dumahuch.pogodaapp.ui.CapsuleShape
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.LocalScreenClock
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.tour.tourAnchor
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

// Блок погоды «Главной» листается в сторону один раз: сегодня и завтра (Дима 22.12.2026). Место, предупреждения, лента
// «По часам» и небо стоят на месте.

/** Номера страниц блока погоды. */
internal const val TODAY_PAGE = 0
internal const val TOMORROW_PAGE = 1

/** Завтрашние сутки из данных экрана; null, если показывать нечего. */
@Composable
private fun rememberTomorrow(state: HomeUiState): Tomorrow? {
    val forecast = (state as? HomeUiState.Content)?.forecast
    val now = LocalScreenClock.current()
    return remember(forecast, now) { forecast?.let { tomorrowOf(it, now) } }
}

/** Какая страница открыта. Без завтрашних данных страница одна. Приложение ушло с экрана: снова «сегодня». */
@Composable
internal fun rememberHomeDays(state: HomeUiState): PagerState {
    val pages = if (rememberTomorrow(state) == null) 1 else 2
    val days = rememberPagerState { pages }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { days.requestScrollToPage(TODAY_PAGE) }
    return days
}

/**
 * Страницы «сегодня» и «завтра», точки под ними и плашка «Нет сети». Обе страницы собраны всегда, поэтому высота равна
 * большей из них и при листании ничего ниже не сдвигается. [tomorrowMaxScale] не даёт завтрашним цифрам шире сегодняшних
 * («−12» рядом с «8») вылезти за край; строки под ними при этом остаются на той же высоте.
 */
@Composable
internal fun HomeDays(
    state: HomeUiState.Content,
    days: PagerState,
    heroScale: Float,
    tomorrowMaxScale: Float,
    frame: DayFrame,
    layout: HomeLayout,
    onOpenMetric: (Metric) -> Unit,
) {
    val tomorrow = rememberTomorrow(state)
    val heroSize = Modifier.onSizeChanged { layout.hero = it.height }
    Column(Modifier.fillMaxWidth().tourAnchor(TourTarget.Weather), horizontalAlignment = Alignment.CenterHorizontally) {
        val captions = remember { CaptionsShare() }
        CompositionLocalProvider(LocalCaptionsShare provides captions) {
            HorizontalPager(
                state = days,
                // В две колонки высоту задаёт бóльшая из страниц, поэтому мерится весь ряд.
                modifier = Modifier.fillMaxWidth().then(if (frame.twoColumns) heroSize else Modifier),
                beyondViewportPageCount = 1,
                verticalAlignment = Alignment.Top,
            ) { page ->
                if (page == TODAY_PAGE || tomorrow == null) {
                    TodayBlock(
                        state,
                        heroScale,
                        frame,
                        heroModifier = if (frame.twoColumns) Modifier else heroSize,
                        sideModifier = Modifier.onSizeChanged { layout.sideToday = it.height },
                        onOpenMetric = onOpenMetric,
                    )
                } else {
                    val scale = minOf(heroScale, tomorrowMaxScale)
                    Box(Modifier.heroSlot(if (frame.twoColumns) 0f else heroScale - scale)) {
                        TomorrowBlock(
                            tomorrow,
                            night = !state.forecast.current.isDay,
                            scale,
                            frame,
                            sideModifier = Modifier.onSizeChanged { layout.sideTomorrow = it.height },
                        )
                    }
                }
            }
        }
        if (tomorrow != null) DayDots(days)
        if (state.offline) {
            OfflinePill(
                title = stringResource(R.string.offline_title),
                age = if (state.staleHours < 1) {
                    stringResource(R.string.data_age_under_hour)
                } else {
                    pluralStringResource(R.plurals.data_age_hours, state.staleHours, state.staleHours)
                },
                modifier = Modifier.padding(top = if (tomorrow == null) 10.dp else 4.dp),
            )
        }
    }
}

/** Добавляет сверху столько, на сколько строка цифр ниже из-за меньшего масштаба ([missing] в долях масштаба). */
private fun Modifier.heroSlot(missing: Float): Modifier = layout { measurable, constraints ->
    val gap = (heroDigitsHeight() * missing).roundToInt().coerceAtLeast(0)
    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    layout(placeable.width, placeable.height + gap) { placeable.place(0, gap) }
}

/** Две точки: видно, что блок листается, а нажатие заменяет свайп (и для чтения с экрана). */
@Composable
private fun DayDots(days: PagerState) {
    val scope = rememberCoroutineScope()
    val ink = LocalPogodaPalette.current.ink
    val onToday = days.targetPage == TODAY_PAGE
    val label = stringResource(if (onToday) R.string.home_show_tomorrow else R.string.home_show_today)
    Row(
        Modifier
            .padding(top = 4.dp)
            .focusRing(CapsuleShape)
            .clickable(role = Role.Button) {
                scope.launch { days.animateScrollToPage(if (onToday) TOMORROW_PAGE else TODAY_PAGE) }
            }
            .semantics { contentDescription = label }
            .heightIn(min = 32.dp)
            .padding(horizontal = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (page in TODAY_PAGE..TOMORROW_PAGE) {
            val alpha = if (page == days.targetPage) DOT_ACTIVE_ALPHA else DOT_ALPHA
            Box(Modifier.size(6.dp).background(ink.copy(alpha = alpha), CircleShape).clearAndSetSemantics { })
        }
    }
}

private const val DOT_ACTIVE_ALPHA = 0.9f
private const val DOT_ALPHA = 0.4f
