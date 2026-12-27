package io.github.dumahuch.pogodaapp.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.home.HeroFit
import io.github.dumahuch.pogodaapp.home.HeroWidth
import io.github.dumahuch.pogodaapp.home.HomeUiState
import io.github.dumahuch.pogodaapp.home.heroDigitsSize
import io.github.dumahuch.pogodaapp.home.temperatureDigits
import io.github.dumahuch.pogodaapp.ui.LocalScreenClock
import io.github.dumahuch.pogodaapp.ui.isExpandedWindow
import io.github.dumahuch.pogodaapp.ui.largeFont
import io.github.dumahuch.pogodaapp.ui.usesTwoColumns
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Наименьший промежуток над и под текущей погодой, когда свободного места почти нет (крупный шрифт системы). */
internal val CENTER_EDGE = 12.dp

/** Промежуток между строками под температурой и первой плашкой предупреждения. */
private val ALERTS_LEAD = 16.dp

/** Сколько длится рост блока и сдвиг при появлении или исчезновении предупреждения. */
private const val GROW_MS = 300

/** Свободная высота меняется меньше чем на столько пикселей: не пересчитываем (иначе округление качало бы план). */
private const val FREE_HYSTERESIS_PX = 3

/**
 * Замеры «Главной» с прошлой раскладки (пиксели): по ним считается свободная высота без предупреждений и без роста
 * блока. Высоты меняются, пока идёт анимация, но свободная высота от этого не зависит: что прибавилось одному,
 * ушло у другого, поэтому план не качается.
 */
internal class HomeLayout {
    var column by mutableIntStateOf(-1)
    var top by mutableIntStateOf(-1)
    var middle by mutableIntStateOf(0)
    var bottom by mutableIntStateOf(-1)
    var alerts by mutableIntStateOf(-1)
    var hero by mutableIntStateOf(-1)
    var row by mutableIntStateOf(-1)

    /** Высота правой колонки (слова и показатели) на широком окне, пиксели, большая из страниц «сегодня» и «завтра»; -1: колонки нет или она ещё не измерена. */
    val side: Int get() = if (sideToday < 0) -1 else maxOf(sideToday, sideTomorrow)
    var sideToday by mutableIntStateOf(-1)
    var sideTomorrow by mutableIntStateOf(-1)
    var more by mutableIntStateOf(-1)

    /** Высота раскрытой части предупреждения (пиксели): входит в план, пока оно раскрыто. */
    var open by mutableIntStateOf(0)

    /** Высота панели под лентой часов сейчас и после раскрытия (пиксели), см. [HourPanelReport]. */
    var panelNow by mutableIntStateOf(0)
    var panelTarget by mutableIntStateOf(0)

    /** На сколько пикселей лента часов ещё отличается от своей конечной высоты, пока карточка подрастает под воду. */
    var stripLag by mutableIntStateOf(0)

    private var lastFree = Int.MIN_VALUE

    /** Замеры середины забываются, когда она уходит с экрана (загрузка, другое место): иначе первый кадр взял бы чужие. */
    fun forgetMiddle() {
        top = -1
        middle = 0
        bottom = -1
        alerts = -1
        hero = -1
        sideToday = -1
        sideTomorrow = -1
        lastFree = Int.MIN_VALUE
    }

    /**
     * Свободная высота при обычном размере блока и без предупреждений, вместе с двумя наименьшими промежутками:
     * высота окна минус всё, что не промежутки, не предупреждения и не рост блока. Пусто, пока замеров нет.
     */
    fun free(viewport: Int, heroBase: Float, edge: Int): Int? {
        if (column < 0 || top < 0 || bottom < 0 || alerts < 0 || hero < 0) return null
        // Панель раскрывается вниз по высоте, а план блока нужен сразу на конец раскрытия: прибавляем то, что она
        // занимает сейчас, и вычитаем то, что займёт. Так же с лентой, которая подрастает под воду.
        val measured = viewport - column + top + middle + bottom + edge + alerts + (hero - heroBase).roundToInt() +
            panelNow - panelTarget + stripLag
        if (lastFree == Int.MIN_VALUE || abs(measured - lastFree) >= FREE_HYSTERESIS_PX) lastFree = measured
        return lastFree
    }
}

/**
 * Середина «Главной» с данными: промежуток сверху, блок погоды (значок, температура, строки под ней), всё оставшееся место и
 * предупреждения с равными промежутками между ними. Сколько плашек видно и насколько вырастет или сожмётся блок, считает [HeroFit];
 * изменения идут плавно ([GROW_MS]). На первой раскладке, пока замеров нет, блок стоит посередине, как в 0.5.4.
 */
@Composable
internal fun ColumnScope.ContentMiddle(
    state: HomeUiState.Content,
    layout: HomeLayout,
    viewport: Dp,
    viewportWidth: Dp,
    pulled: Modifier,
    actions: HomeActions,
    expandedAlert: String?,
    alertsAll: Boolean,
    days: PagerState,
) {
    val density = LocalDensity.current
    val now = LocalScreenClock.current()
    val alerts = remember(state.alerts, now) { state.alerts?.shownAt(now).orEmpty() }
    val heroBase = remember(density) { density.heroBaseHeight() }
    // Растёт только строка цифр, зазор над ней фиксированный; по ширине рост ограничен (крупный шрифт, узкий экран).
    val digitsBase = remember(density) { density.heroDigitsHeight() }
    val temperature = state.forecast.current.temperature
    // Широкое окно: блок цифр занимает левую колонку, ширина для роста считается по ней (вариант 2, Дима 20.12.2026).
    val twoColumns = usesTwoColumns(viewportWidth.value, density.fontScale)
    val heroWidth = if (twoColumns) (viewportWidth.value - 2 * HOME_SIDE_PADDING.value) * HERO_COLUMN_SHARE else viewportWidth.value
    fun maxScaleOf(value: Double) = HeroWidth.maxScale(temperatureDigits(value), heroDigitsSize(value), heroWidth, density.fontScale)
    val maxScale = maxScaleOf(temperature)
    // В две колонки цифры не меньше, чем помещается по высоте правой колонки: место рядом с ней всё равно пустое, а
    // предупреждения сжимали их до половины (окно 600 dp, стенд 22.12.2026).
    val sideScale = minOf((layout.side - (heroBase - digitsBase)) / digitsBase, maxScale, HeroFit.MAX_SCALE)
    val edge = with(density) { CENTER_EDGE.roundToPx() }
    val rows = with(density) {
        HeroFit.Rows(
            row = layout.row.takeIf { it > 0 }?.toFloat() ?: AlertRowHeight.toPx(),
            more = layout.more.takeIf { it > 0 }?.toFloat() ?: AlertMoreHeight.toPx(),
            gap = AlertGap.toPx(),
            lead = ALERTS_LEAD.toPx(),
        )
    }
    // В две колонки высоту блока задаёт большее из левой и правой: пока цифры ниже правой колонки, рост им ничего не стоит.
    val rowBase = if (twoColumns) maxOf(heroBase, layout.side.toFloat()) else heroBase
    val free = layout.free(with(density) { viewport.roundToPx() }, rowBase, edge)
        ?.takeIf { !twoColumns || layout.side >= 0 }
        ?.let { it + (rowBase - heroBase).roundToInt() }
    val expandedIndex = alerts.indexOfFirst { it.id == expandedAlert }
    val open = if (expandedIndex >= 0) layout.open.toFloat() else 0f
    // Пока открыт час, предупреждений на странице нет: вместе с ними панель часа уходила под нижнюю панель (Дима
    // 23.12.2026). Если предупреждение открыли уже при открытом часе (нажатием на уведомление), список остаётся.
    val hourOpen = layout.panelTarget > 0
    val alertsAtHourOpen = remember(hourOpen) { expandedAlert to alertsAll }
    val alertsHidden = hourOpen && alertsAtHourOpen == expandedAlert to alertsAll
    // Спрятанный список не пересчитывается: сколько в нём строк, считается по месту без панели часа.
    val listPlan = free?.let {
        HeroFit.plan(
            (it + if (alertsHidden) layout.panelTarget else 0).toFloat(), alerts.size, rows, edge.toFloat(), digitsBase,
            maxScale, open = open, all = alertsAll, expanded = expandedIndex,
        )
    }
    val plan = if (alertsHidden) {
        free?.let { HeroFit.plan(it.toFloat(), 0, rows, edge.toFloat(), digitsBase, maxScale) }
    } else {
        listPlan
    }

    DisposableEffect(layout) { onDispose { layout.forgetMiddle() } }
    val scale = remember { Animatable(1f) }
    val top = remember { Animatable(-1f) }
    val mid = remember { Animatable(0f) }
    LaunchedEffect(plan?.scale, plan?.top, plan?.mid) {
        if (plan == null) return@LaunchedEffect
        if (top.value < 0f) {
            scale.snapTo(plan.scale)
            mid.snapTo(plan.mid)
            top.snapTo(plan.top)
        } else {
            launch { scale.animateTo(plan.scale, tween(GROW_MS)) }
            launch { mid.animateTo(plan.mid, tween(GROW_MS)) }
            top.animateTo(plan.top, tween(GROW_MS))
        }
    }

    val topModifier = Modifier.onSizeChanged { layout.top = it.height }
    if (top.value < 0f) {
        // Первая раскладка: промежуток растягивается, как нижний; замер даёт свободную высоту, дальше он задан планом.
        Spacer(Modifier.weight(1f).heightIn(min = CENTER_EDGE).then(topModifier))
    } else {
        Spacer(Modifier.height(with(density) { top.value.toDp() }).then(topModifier))
    }
    Column(Modifier.fillMaxWidth().then(pulled)) {
        // Подложки неба идут за настоящими границами блока цифр и строк под ним (step-40).
        HomeDays(
            state,
            days,
            heroScale = if (twoColumns) maxOf(scale.value, sideScale) else scale.value,
            tomorrowMaxScale = state.forecast.days.getOrNull(1)?.let { maxScaleOf(it.max) } ?: maxScale,
            frame = DayFrame(twoColumns, isExpandedWindow(viewportWidth.value)),
            layout = layout,
            onOpenMetric = actions.onOpenMetric,
        )
    }
    // Между блоком и плашками промежуток задан планом (в нём же отступ списка), чтобы три промежутка были равны.
    Spacer(Modifier.height(with(density) { mid.value.toDp() }).onSizeChanged { layout.middle = it.height })
    // Крупный шрифт: страница прокручивается, плашек столько же, сколько при обычном шрифте (а не одна, как давал расчёт).
    val large = largeFont()
    val shown = if (large) minOf(alerts.size, HeroFit.MAX_SHOWN) else listPlan?.shown ?: alerts.size
    Column(
        Modifier
            .fillMaxWidth()
            .then(pulled)
            .onSizeChanged { layout.alerts = it.height },
    ) {
        if (alerts.isNotEmpty()) {
            AnimatedVisibility(!alertsHidden, enter = ExpandIn, exit = ExpandOut) {
                Column {
                    Spacer(Modifier.height(ALERTS_LEAD))
                AlertsList(
                    alerts = alerts,
                    shown = shown,
                    more = if (large) alerts.size > HeroFit.MAX_SHOWN else listPlan?.more ?: false,
                    expandedId = expandedAlert,
                    all = alertsAll,
                    area = state.alerts?.area,
                    now = now,
                    zone = state.forecast.zone,
                    onToggle = actions.onOpenAlert,
                    onAll = actions.onOpenAlerts,
                    onCollapse = actions.onCollapseAlerts,
                    onRowHeight = { layout.row = it },
                    onMoreHeight = { layout.more = it },
                    onOpenHeight = { layout.open = it },
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                }
            }
        }
    }
    // Под плашками остаётся всё, что не взяли верх и середина, и наименьший промежуток над лентой «По часам».
    Spacer(Modifier.weight(1f).onSizeChanged { layout.bottom = it.height })
    Spacer(Modifier.height(CENTER_EDGE))
}
