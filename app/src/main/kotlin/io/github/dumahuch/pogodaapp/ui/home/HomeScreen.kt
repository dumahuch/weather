package io.github.dumahuch.pogodaapp.ui.home

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.Metric
import io.github.dumahuch.pogodaapp.home.HomeUiState
import io.github.dumahuch.pogodaapp.home.temperatureText
import io.github.dumahuch.pogodaapp.ui.CapsuleShape
import io.github.dumahuch.pogodaapp.ui.ExtremeTints
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.PogodaPalette
import io.github.dumahuch.pogodaapp.ui.QuietInk
import io.github.dumahuch.pogodaapp.ui.components.HeroSkeleton
import io.github.dumahuch.pogodaapp.ui.components.HourlySkeleton
import io.github.dumahuch.pogodaapp.ui.components.LineIcon
import io.github.dumahuch.pogodaapp.ui.components.LineIconView
import io.github.dumahuch.pogodaapp.ui.components.LineIcons
import io.github.dumahuch.pogodaapp.ui.components.LocalGlass
import io.github.dumahuch.pogodaapp.ui.components.OnGlass
import io.github.dumahuch.pogodaapp.ui.components.PullRefreshIndicator
import io.github.dumahuch.pogodaapp.ui.components.bottomContentPadding
import io.github.dumahuch.pogodaapp.ui.components.glassButton
import io.github.dumahuch.pogodaapp.ui.components.rememberPullRefreshState
import io.github.dumahuch.pogodaapp.ui.components.scrollEdgeFade
import io.github.dumahuch.pogodaapp.ui.components.systemButtonsHeight
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.hourGlyphWindowScale
import io.github.dumahuch.pogodaapp.ui.hourStripWindowScale
import io.github.dumahuch.pogodaapp.ui.pages.DetailPage
import io.github.dumahuch.pogodaapp.ui.pogodaText
import io.github.dumahuch.pogodaapp.ui.sky.ReportSkyScroll
import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.HourSnow
import kotlinx.coroutines.delay

/**
 * Действия экрана: что делать по нажатиям кнопок и по протягиванию вниз. [onOpenPlaces] открывает список мест (плашка
 * места), [onFindCity] открывает сразу поиск города (вторая кнопка карточек «нет доступа» и «место не определено»).
 * Оба задаёт [io.github.dumahuch.pogodaapp.ui.PogodaApp], потому что экран мест живёт в нём.
 */
data class HomeActions(
    val onAllow: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onRetry: () -> Unit,
    val onRefresh: () -> Unit,
    val onOpenPlaces: () -> Unit = {},
    val onFindCity: () -> Unit = {},
    /** Кнопка «Закрепить» рядом с названием города, открытого для просмотра. */
    val onPinPreview: () -> Unit = {},
    /** Шестерёнка вверху справа: открывает экран настроек приложения (не системные настройки доступа, их открывает [onOpenSettings]). */
    val onOpenPreferences: () -> Unit = {},
    /** Плашка предупреждения (по идентификатору) раскрывается на месте (повторное нажатие сворачивает), «Ещё N» раскрывает весь список, «Свернуть» убирает его. */
    val onOpenAlert: (String) -> Unit = {},
    val onOpenAlerts: () -> Unit = {},
    val onCollapseAlerts: () -> Unit = {},
    /** Показатель под температурой (влажность, ветер, осадки) открывает свою страницу подробностей. */
    val onOpenMetric: (Metric) -> Unit = {},
    /** Нажата плитка на «Подробно»: открыть её страницу. */
    val onOpenPage: (DetailPage) -> Unit = {},
)

/**
 * Вкладка «Главная». Фон (небо) рисует хозяин неба [io.github.dumahuch.pogodaapp.ui.sky.SkyHost] под этим экраном,
 * цвета текста и стекла приходят из [LocalPogodaPalette]. Содержимое прокручивается, если не помещается (крупный шрифт системы); лента «По часам» прижата вниз.
 * Протягивание вниз сдвигает верхнюю часть (плашку места и текущую погоду) и запускает обновление;
 * лента «По часам» и нижняя часть окна (панель вкладок и строка источника, см. [io.github.dumahuch.pogodaapp.ui.PogodaApp]) остаются на месте.
 */
@Composable
fun HomeScreen(
    state: HomeUiState,
    refreshing: Boolean,
    permanentlyDenied: Boolean,
    actions: HomeActions,
    modifier: Modifier = Modifier,
    pinnedName: String? = null,
    preview: Boolean = false,
    expandedAlert: String? = null,
    alertsAll: Boolean = false,
    days: PagerState = rememberHomeDays(state),
) {
    val pull = rememberPullRefreshState(
        refreshing = refreshing,
        // Пока идёт первая загрузка или нет разрешения, тянуть нечего.
        enabled = state is HomeUiState.Content ||
            state == HomeUiState.NoData ||
            state == HomeUiState.LocationUnavailable,
        onRefresh = actions.onRefresh,
    )
    val layout = remember { HomeLayout() }
    val scroll = rememberScrollState()
    FollowHourPanel(layout, scroll)
    // Прокрутка и протягивание вниз двигают гряды фона «Ди».
    ReportSkyScroll(scroll) { pull.offset }
    Box(modifier.fillMaxSize()) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .nestedScroll(pull.connection),
        ) {
            val viewport = maxHeight // внутри колонки область BoxWithConstraints уже не видна
            val viewportWidth = maxWidth
            Column(
                Modifier
                    .fillMaxWidth()
                    .scrollEdgeFade(scroll, under = systemButtonsHeight())
                    .verticalScroll(scroll)
                    .heightIn(min = maxHeight)
                    .onSizeChanged { layout.column = it.height },
            ) {
                val pulled = Modifier.graphicsLayer { translationY = pull.offset }
                Column(Modifier.fillMaxWidth().then(pulled)) {
                    TopRow(
                        name = placeName(state, pinnedName),
                        pinned = pinnedName != null,
                        preview = preview,
                        onClick = actions.onOpenPlaces,
                        onPin = actions.onPinPreview,
                        onPreferences = actions.onOpenPreferences,
                        modifier = Modifier.padding(start = 20.dp, top = 10.dp, end = 20.dp),
                    )
                }
                when (state) {
                    // Заглушка стоит посередине свободного места между плашкой места и лентой «По часам»: свободное место
                    // делится поровну над блоком и под ним (ограничение снизу и сверху 12 dp).
                    HomeUiState.Loading -> {
                        Spacer(Modifier.height(CENTER_EDGE))
                        Spacer(Modifier.weight(1f))
                        Column(Modifier.fillMaxWidth().then(pulled)) { LoadingTop() }
                        Spacer(Modifier.weight(1f))
                        Spacer(Modifier.height(CENTER_EDGE))
                    }
                    // С данными: блок погоды, под ним предупреждения; как делится свободное место, решает [HeroFit].
                    is HomeUiState.Content -> ContentMiddle(state, layout, viewport, viewportWidth, pulled, actions, expandedAlert, alertsAll, days)
                    // Карточки состояний остаются наверху, как были.
                    else -> {
                        Column(Modifier.fillMaxWidth().then(pulled)) {
                            when (state) {
                                HomeUiState.NoPermission -> NoPermissionTop(permanentlyDenied, actions)
                                HomeUiState.LocationUnavailable -> StateTop(
                                    icon = LineIcons.NavigationOff,
                                    title = stringResource(R.string.locfail_title),
                                    text = stringResource(R.string.locfail_text),
                                    buttonLabel = stringResource(R.string.retry),
                                    onButton = actions.onRetry,
                                    secondaryLabel = stringResource(R.string.places_find),
                                    onSecondary = actions.onFindCity,
                                )
                                else -> StateTop(
                                    icon = LineIcons.CloudOff,
                                    title = stringResource(R.string.nodata_title),
                                    text = stringResource(R.string.nodata_text),
                                    buttonLabel = stringResource(R.string.retry),
                                    onButton = actions.onRetry,
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Spacer(Modifier.weight(1f))
                    }
                }
                when (state) {
                    HomeUiState.Loading -> HourlyFrame(
                        modifier = Modifier.padding(horizontal = 20.dp),
                    ) { HourlySkeleton() }
                    is HomeUiState.Content -> {
                        // Экран проверки со снегом: лента показывает подставленный снегопад, а не настоящий прогноз.
                        val checkSnow = LocalHeroConditionOverride.current == Condition.Snow
                        val strip = remember(state.strip, checkSnow) {
                            if (checkSnow) HourSnow.checkStrip(state.strip) else state.strip
                        }
                        HourlyFrame(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            note = rainAheadText(strip, state.forecast.zone),
                        ) {
                            val report = remember(layout) {
                                HourPanelReport(
                                    now = { layout.panelNow = it },
                                    target = { layout.panelTarget = it },
                                    stripLag = { layout.stripLag = it },
                                )
                            }
                            CompositionLocalProvider(LocalHourPanelReport provides report) {
                                HourlyStrip(
                                    points = strip,
                                    zone = state.forecast.zone,
                                    details = state.forecast.hourDetails,
                                    windowScale = hourStripWindowScale(viewportWidth.value),
                                    glyphScale = hourGlyphWindowScale(viewportWidth.value),
                                )
                            }
                        }
                    }
                    HomeUiState.NoPermission, HomeUiState.LocationUnavailable, HomeUiState.NoData -> Unit
                }
                // Между лентой и нижней панелью 24 dp просвета при открытой панели (Дима 29.11, 01.12: «прилипла»).
                Spacer(Modifier.height(bottomContentPadding() + 16.dp))
            }
        }
        // Индикатор лежит там, где стояла плашка места: плашка при протягивании сдвигается вниз и освобождает его.
        PullRefreshIndicator(
            state = pull,
            refreshing = refreshing,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 14.dp),
        )
    }
}

/**
 * Панель часа не помещается даже без предупреждений (маленький экран, крупный шрифт): после раскрытия страница сама
 * прокручивается вниз, чтобы низ панели не прятался под нижней панелью, а после закрытия возвращается (Дима 23.12.2026).
 */
@Composable
private fun FollowHourPanel(layout: HomeLayout, scroll: ScrollState) {
    val from = remember { ScrolledFrom() }
    val panel = layout.panelTarget
    LaunchedEffect(panel) {
        if (panel > 0) {
            delay(PANEL_MS.toLong())
            if (scroll.maxValue > scroll.value) {
                from.value = from.value ?: scroll.value
                scroll.animateScrollTo(scroll.maxValue)
            }
        } else {
            val back = from.value ?: return@LaunchedEffect
            from.value = null
            scroll.animateScrollTo(back)
        }
    }
}

/** Где стояла страница до того, как сама прокрутилась к панели часа; пусто, пока не прокручивалась. */
private class ScrolledFrom(var value: Int? = null)

@Composable
internal fun placeName(state: HomeUiState, pinnedName: String? = null): String = when (state) {
    // У закреплённого места название известно сразу, ждать определения не нужно.
    HomeUiState.Loading -> pinnedName ?: stringResource(R.string.place_locating)
    is HomeUiState.Content -> state.place.name ?: stringResource(R.string.place_current)
    HomeUiState.NoPermission, HomeUiState.LocationUnavailable, HomeUiState.NoData ->
        pinnedName ?: stringResource(R.string.place_none)
}

/**
 * Плашка с названием места. Нажатие открывает список мест; у закреплённого места вместо стрелки навигации значок метки,
 * у города, открытого для просмотра, значок поиска и рядом кнопка «Закрепить» ([onPin]).
 */
@Composable
private fun TopRow(
    name: String,
    pinned: Boolean,
    preview: Boolean,
    onClick: () -> Unit,
    onPin: () -> Unit,
    onPreferences: () -> Unit,
    modifier: Modifier = Modifier,
) = OnGlass(LocalGlass.current) {
    val palette = LocalPogodaPalette.current
    val glass = LocalGlass.current
    val label = stringResource(R.string.places_open)
    val previewLabel = stringResource(R.string.places_preview)
    val settingsLabel = stringResource(R.string.settings_title)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        // Слева плашка места (и «Закрепить»), справа шестерёнка; длинное название обрезается раньше, чем шестерёнка уйдёт.
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Кнопки рисуются 44 dp, а нажимаются областью не меньше 48 dp (как «ActionButton» в StateCards.kt).
            Box(
                Modifier
                    .heightIn(min = 48.dp)
                    .weight(1f, fill = false)
                    .focusRing(CapsuleShape)
                    .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
                    .semantics { if (preview) stateDescription = previewLabel },
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    Modifier
                        .heightIn(min = 44.dp)
                        .glassButton(CapsuleShape, glass)
                        .padding(start = 16.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val icon = when {
                        preview -> LineIcons.Search
                        pinned -> LineIcons.Pin
                        else -> LineIcons.Navigation
                    }
                    LineIconView(icon, 18.dp, palette.ink)
                    Text(
                        name,
                        style = pogodaText(15f, 600),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    LineIconView(LineIcons.ChevronDown, 18.dp, palette.ink2)
                }
            }
            if (preview) {
                Box(
                    Modifier
                        .heightIn(min = 48.dp)
                        .focusRing(CapsuleShape)
                        .clickable(role = Role.Button, onClick = onPin),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        Modifier
                            .heightIn(min = 44.dp)
                            .glassButton(CapsuleShape, glass)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        LineIconView(LineIcons.Pin, 18.dp, palette.ink)
                        Text(stringResource(R.string.places_pin), style = pogodaText(15f, 600), maxLines = 1)
                    }
                }
            }
        }
        Box(
            Modifier
                .size(48.dp)
                .focusRing(CapsuleShape)
                .clickable(role = Role.Button, onClick = onPreferences)
                .semantics { contentDescription = settingsLabel },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(44.dp).glassButton(CircleShape, glass), contentAlignment = Alignment.Center) {
                LineIconView(LineIcons.Gear, 22.dp, palette.ink)
            }
        }
    }
}

@Composable
private fun LoadingTop() {
    HeroSkeleton(Modifier.padding(top = 6.dp))
}

/**
 * Максимум и минимум календарного дня: тёплый оттенок со стрелкой вверх и холодный со стрелкой вниз (правила надписей,
 * раздел 4). Слов «Макс» и «Мин» на экране нет, они в описании для чтения экрана. Оттенок ослабляется там, где небо под
 * строкой не оставляет запаса контраста ([ExtremeTints]); число дополнительно приглушено ([QuietInk]).
 */
@Composable
internal fun HighLowRow(max: Double, min: Double, modifier: Modifier = Modifier, textScale: Float = 1f) {
    val palette = LocalPogodaPalette.current
    val description = "${stringResource(R.string.temp_high)} ${temperatureText(max)}, " +
        "${stringResource(R.string.temp_low)} ${temperatureText(min)}"
    Row(
        modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(20.dp * textScale),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExtremeValue(LineIcons.ArrowUp, temperatureText(max), palette, warm = true, textScale)
        ExtremeValue(LineIcons.ArrowDown, temperatureText(min), palette, warm = false, textScale)
    }
}

@Composable
private fun ExtremeValue(icon: LineIcon, text: String, palette: PogodaPalette, warm: Boolean, textScale: Float) {
    val arrow = ExtremeTints.arrow(palette.ink, palette.smoke, warm, palette.infoBackdrop)
    // Число бледнее основного текста, как остальные второстепенные надписи, но с оттенком; ореола у него нет.
    val number = QuietInk.text(ExtremeTints.text(palette.ink, palette.smoke, warm, palette.infoBackdrop), palette.infoBackdrop)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        LineIconView(icon, 16.dp * textScale, arrow, strokeWidth = 2f)
        Text(text, style = pogodaText(17f * textScale, 600, color = number, tabular = true), maxLines = 1)
    }
}

@Composable
internal fun conditionName(condition: Condition): String = stringResource(conditionNameRes(condition))

/** Строка с названием погоды; общая для «Главной» и уведомления (один словарь состояний, правила подписей). */
internal fun conditionNameRes(condition: Condition): Int = when (condition) {
    Condition.Clear -> R.string.wx_clear
    Condition.Partly -> R.string.wx_partly
    Condition.Cloudy -> R.string.wx_cloudy
    Condition.Rain -> R.string.wx_rain
    Condition.Storm -> R.string.wx_storm
    Condition.Snow -> R.string.wx_snow
    Condition.Fog -> R.string.wx_fog
}

@Composable
internal fun NoPermissionTop(permanentlyDenied: Boolean, actions: HomeActions) {
    // После отказа с галочкой «больше не спрашивать» системное окно уже не появится: ведём в настройки.
    StateTop(
        icon = LineIcons.NavigationOff,
        title = stringResource(R.string.noloc_title),
        text = stringResource(R.string.noloc_text),
        buttonLabel = stringResource(if (permanentlyDenied) R.string.noloc_settings else R.string.noloc_allow),
        onButton = if (permanentlyDenied) actions.onOpenSettings else actions.onAllow,
        secondaryLabel = stringResource(R.string.places_find),
        onSecondary = actions.onFindCity,
    )
}

@Composable
internal fun StateTop(
    icon: LineIcon,
    title: String,
    text: String,
    buttonLabel: String,
    onButton: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    StateCard(
        icon = icon,
        title = title,
        text = text,
        buttonLabel = buttonLabel,
        onButton = onButton,
        modifier = Modifier.padding(start = 24.dp, top = 38.dp, end = 24.dp),
        secondaryLabel = secondaryLabel,
        onSecondary = onSecondary,
    )
}

/** Отступ «Главной» слева и справа и доля ширины, которую занимает блок температуры в две колонки (остальное справа). */
internal val HOME_SIDE_PADDING = 24.dp
internal const val HERO_COLUMN_SHARE = 0.54f
