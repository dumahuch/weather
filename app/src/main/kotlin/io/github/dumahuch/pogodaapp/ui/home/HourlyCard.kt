package io.github.dumahuch.pogodaapp.ui.home

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.PrecipitationKind
import io.github.dumahuch.pogodaapp.home.HourWater
import io.github.dumahuch.pogodaapp.home.HourlyGeometry
import io.github.dumahuch.pogodaapp.home.RainAhead
import io.github.dumahuch.pogodaapp.home.hourLabel
import io.github.dumahuch.pogodaapp.home.hourPanelOf
import io.github.dumahuch.pogodaapp.home.isStormWet
import io.github.dumahuch.pogodaapp.home.roundTemperature
import io.github.dumahuch.pogodaapp.home.temperatureText
import io.github.dumahuch.pogodaapp.tour.TourTarget
import io.github.dumahuch.pogodaapp.ui.DataHue
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.components.LocalGlass
import io.github.dumahuch.pogodaapp.ui.components.OnGlass
import io.github.dumahuch.pogodaapp.ui.components.glassCard
import io.github.dumahuch.pogodaapp.ui.drawGlowPath
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.forecast.clockText
import io.github.dumahuch.pogodaapp.ui.hourStripScale
import io.github.dumahuch.pogodaapp.ui.hue
import io.github.dumahuch.pogodaapp.ui.hueEdge
import io.github.dumahuch.pogodaapp.ui.isLargeFont
import io.github.dumahuch.pogodaapp.ui.pogodaText
import io.github.dumahuch.pogodaapp.ui.sunmoon.CardTitle
import io.github.dumahuch.pogodaapp.ui.surfaceSelected
import io.github.dumahuch.pogodaapp.ui.surfaceSelectedLine
import io.github.dumahuch.pogodaapp.ui.tour.FollowTourHours
import io.github.dumahuch.pogodaapp.ui.tour.tourAnchor
import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.HourDetails
import io.github.dumahuch.pogodaapp.weather.HourPoint
import java.time.ZoneId

internal val HourColumnWidth = HourlyGeometry.COLUMN_WIDTH.dp

/** Отступ ленты часов от краёв карточки; от него считается и тёмная фигура выбранного часа. */
private val StripInset = 16.dp

/** Последний выбранный час (колонка): фигура держится за ним, пока панель сворачивается. */
private class LastIndex {
    var value = 0
}

/**
 * Насколько верх подписи температуры выше точки кривой: 22 в макете минус 2,5, потому что Compose ставит
 * базовую линию строки высотой в 1 em ниже, чем браузер (там строка обрезается поровну сверху и снизу).
 */
internal const val TEMPERATURE_LABEL_RISE = 24.5f

/**
 * Карточка «По часам»: заголовок и своё содержимое (лента или заглушки). [note] справа в заголовке говорит, когда ждать
 * осадков ([rainAheadText]); не помещается рядом, так встаёт под заголовком. Нижнего поля у карточки нет: вода лежит на
 * самом её дне, поле держит содержимое.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HourlyFrame(modifier: Modifier = Modifier, note: String? = null, content: @Composable () -> Unit) = OnGlass(LocalGlass.current) {
    val glass = LocalGlass.current
    Column(
        modifier
            .fillMaxWidth()
            .glassCard(RoundedCornerShape(Radius.Large), glass)
            .padding(top = 14.dp),
    ) {
        // Подпись «Осадки, мм» в углу убрана (22.11.2026): единица стоит у самого количества над водой.
        FlowRow(
            Modifier.fillMaxWidth().padding(start = StripInset, end = StripInset, bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            CardTitle(stringResource(R.string.hourly_title), Modifier.padding(end = 12.dp))
            if (note != null) Text(note, style = TextRole.captionStrong(LocalPogodaPalette.current.ink))
        }
        content()
    }
}

/**
 * Лента часов: время, значок, температура на плавной линии, осадки водой у дна карточки ([WaterLayer]).
 * На «Главной» это 48 часов с первой колонкой «Сейчас» и подписью дня в полночь. В подробностях дня ([markNow] и
 * [dayBreaks] выключены) это сутки: подписи только часы, без отметки «Сейчас» и без границы суток, а лента
 * сразу прокручена на [initialColumn]-ю колонку (для сегодняшнего дня это текущий час).
 * Нажатие на час, для которого в [details] есть значения, подсвечивает его и раскрывает под лентой панель
 * (давление, ощущается как, влажность, ветер); нажатие на другой час переносит выбор, на тот же сворачивает панель.
 */
@Composable
fun HourlyStrip(
    points: List<HourPoint>,
    zone: ZoneId,
    modifier: Modifier = Modifier,
    markNow: Boolean = true,
    dayBreaks: Boolean = true,
    initialColumn: Int = 0,
    details: List<HourDetails> = emptyList(),
    windowScale: Float = 1f,
    glyphScale: Float = 1f,
    /** Лента «Главной»: её показывает знакомство с приложением. */
    guided: Boolean = false,
) {
    if (points.isEmpty()) return
    val nowLabel = stringResource(R.string.now)
    val rounded = remember(points) { points.map { roundTemperature(it.temperature) } }
    val curve = remember(rounded) { HourlyGeometry.curveY(rounded) }
    val density = LocalDensity.current
    // Крупный шрифт: колонки и высоты ленты в [LARGE_STRIP_SCALE] раз больше, текст растёт полностью (Дима 11.12.2026).
    // Широкое окно (книжка, планшет): лента крупнее, чтобы не тонуть в карточке на всю ширину (Дима 20.12.2026, вариант 2).
    val k = maxOf(hourStripScale(density.fontScale), windowScale)
    // На широком окне подписи и значки растут вместе с лентой (макет варианта 2); при крупном шрифте текст и так крупный.
    val textScale = if (isLargeFont(density.fontScale)) 1f else windowScale
    // Значки на широком окне по макету (40 и 52 dp): насколько они выше обычных, настолько ниже график и выше лента.
    val glyph = 24.dp * if (textScale > 1f) glyphScale else minOf(k, GLYPH_MAX_SCALE)
    val glyphShift = (glyph - 24.dp * k).coerceAtLeast(0.dp)
    // Колонка не уже подписи «Сейчас»: иначе русское слово вылезало за подсветку выбранного часа (шрифт 1,3 и 2,0).
    val nowStyle = remember(textScale) { hourLabelStyle(textScale, 600) }
    val measurer = rememberTextMeasurer()
    val nowWidth = if (markNow) with(density) { measurer.measure(nowLabel, nowStyle).size.width.toDp() } else 0.dp
    val column = HourlyGeometry.columnWidth((HourColumnWidth * k).value, nowWidth.value).dp
    val scroll = rememberScrollState(with(density) { (column * initialColumn).roundToPx() })
    val panels = remember(points, details) {
        val byTime = details.associateBy { it.time }
        points.map { hourPanelOf(byTime[it.time]) }
    }
    // Выбор хранится по времени часа: когда лента сдвинется, он останется на том же часе или пропадёт вместе с ним.
    var selectedTime by rememberSaveable { mutableStateOf<Long?>(null) }
    val selectedIndex = selectedTime?.let { key -> points.indexOfFirst { it.time.epochSecond == key } }
        ?.takeIf { it >= 0 && panels[it] != null }
    if (guided) FollowTourHours(points, { panels[it] != null }, scroll, column) { selectedTime = it }
    // Тёмная фигура часа и панели исчезает плавно, пока панель сворачивается: колонку она помнит.
    val lastIndex = remember { LastIndex() }
    if (selectedIndex != null) lastIndex.value = selectedIndex
    val blockAlpha by animateFloatAsState(if (selectedIndex != null) 1f else 0f, tween(PANEL_MS), label = "hourBlock")
    val palette = LocalPogodaPalette.current
    val wet = rainInSight(points, scroll, with(density) { column.toPx() }, with(density) { StripMargins.toPx() })
    val target = (if (wet) HourlyGeometry.HEIGHT else HourlyGeometry.HEIGHT_DRY).dp * k + glyphShift
    val stripHeight by animateDpAsState(target, tween(PANEL_MS), label = "stripHeight")
    val report = LocalHourPanelReport.current
    SideEffect { report?.stripLag?.invoke(with(density) { (stripHeight - target).roundToPx() }) }
    DisposableEffect(report) { onDispose { report?.stripLag?.invoke(0) } }
    val spec = remember(stripHeight, column) { HourBlockSpec(column, stripHeight, StripInset) }

    Column(modifier.fillMaxWidth().hourBlock(palette.surfaceSelected(), palette.surfaceSelectedLine(), spec, { lastIndex.value }, { scroll.value }, { blockAlpha })) {
        Box(
            Modifier
                .fillMaxWidth()
                .edgeFade(18.dp)
                .horizontalScroll(scroll)
                .padding(horizontal = StripInset),
        ) {
            Box(
                Modifier
                    .width(column * points.size)
                    .height(stripHeight),
            ) {
                if (wet) {
                    val amounts = points.mapIndexed { index, point -> hourAmountText(point, unit = HourWater.showsUnit(points, index)) }
                    WaterLayer(points, amounts, StripInset, Modifier.matchParentSize(), k, textScale, column)
                    val rain = HourWater.telling(points)
                    if (guided && rain != null) {
                        Box(
                            Modifier
                                .align(Alignment.BottomStart)
                                .offset(x = column * rain.first)
                                .size(column * rain.count(), RainZone * k)
                                .tourAnchor(TourTarget.Rain),
                        )
                    }
                }
                CurveLayer(curve, Modifier.matchParentSize(), k, glyphShift, column)
                Row(Modifier.matchParentSize()) {
                    points.forEachIndexed { index, point ->
                        val local = point.time.atZone(zone)
                        HourColumn(
                            label = if (index == 0 && markNow) nowLabel else hourLabel(point.time, zone),
                            isNow = index == 0 && markNow,
                            isMidnight = dayBreaks && index > 0 && local.hour == 0,
                            point = point,
                            curveY = curve[index],
                            openable = panels[index] != null,
                            scale = k,
                            width = column,
                            textScale = textScale,
                            glyph = glyph,
                            curveShift = glyphShift,
                            selected = index == selectedIndex,
                            onToggle = {
                                selectedTime = if (index == selectedIndex) null else point.time.epochSecond
                            },
                        )
                    }
                }
            }
        }
        HourPanelHost(
            selection = selectedIndex?.let { HourSelection(points[it], panels[it]!!) },
            zone = zone,
        )
    }
}

/**
 * Линия температуры: светится, цвет плавно ходит внутри синего. Переход занимает ширину окна [span] и повторяется
 * зеркально: на всю ленту в двое суток он растянулся бы так, что на экране линия выглядела бы одноцветной.
 */
@Composable
internal fun CurveLayer(
    curve: List<Float>,
    modifier: Modifier,
    stretch: Float = 1f,
    shift: Dp = 0.dp,
    columnWidth: Dp = HourColumnWidth * stretch,
    span: Dp = columnWidth * VISIBLE_COLUMNS,
) {
    val palette = LocalPogodaPalette.current
    val hue = palette.hue(DataHue.Temperature)
    Canvas(modifier) {
        if (curve.isEmpty()) return@Canvas
        val unit = density * stretch
        val width = columnWidth.toPx()
        fun x(index: Int) = index * width + width / 2
        val top = shift.toPx()
        fun y(index: Int) = curve[index] * unit + top
        val path = Path()
        path.moveTo(x(0), y(0))
        for (i in 1 until curve.size) {
            val middle = (x(i - 1) + x(i)) / 2
            path.cubicTo(middle, y(i - 1), middle, y(i), x(i), y(i))
        }
        val brush = Brush.horizontalGradient(listOf(hue.from, hue.to), startX = 0f, endX = span.toPx(), tileMode = TileMode.Mirror)
        drawGlowPath(path, brush, CURVE_WIDTH * unit, edge = palette.hueEdge(hue))
        for (i in curve.indices) drawCircle(brush, radius = CURVE_DOT * unit, center = Offset(x(i), y(i)))
    }
}

/** Вода с подписями над ней: это место показывает знакомство. */
private val RainZone = 56.dp

/** Толщина линии температуры и точка часа на ней, единицы колонки. */
private const val CURVE_WIDTH = 2.4f
private const val CURVE_DOT = 3.6f

/** Сколько часов видно на обычном телефоне сразу. */
private const val VISIBLE_COLUMNS = 6

@Composable
private fun HourColumn(
    label: String,
    isNow: Boolean,
    isMidnight: Boolean,
    point: HourPoint,
    curveY: Float,
    openable: Boolean,
    selected: Boolean,
    onToggle: () -> Unit,
    scale: Float = 1f,
    textScale: Float = 1f,
    glyph: Dp = 24.dp,
    curveShift: Dp = 0.dp,
    width: Dp = HourColumnWidth * scale,
) {
    val palette = LocalPogodaPalette.current
    val showDetails = stringResource(R.string.hour_show_details)
    val amount = hourAmountText(point)
    // Час мороси: значок с точками и название «Морось» для чтения с экрана.
    val drizzleHour = point.drizzle && point.condition == Condition.Rain
    Box(
        Modifier
            .testTag(HOUR_COLUMN_TAG)
            .width(width)
            .fillMaxHeight()
            .then(if (isMidnight) Modifier.dayDivider(palette.ink) else Modifier)
            .then(
                if (openable) {
                    Modifier.focusRing(RoundedCornerShape(Radius.Medium)).clickable(
                        interactionSource = null,
                        indication = null,
                        onClickLabel = showDetails,
                        onClick = onToggle,
                    )
                } else {
                    Modifier
                },
            )
            .semantics(mergeDescendants = true) {
                this.selected = selected
                // Количество осадков нарисовано водой на общем слое; для чтения с экрана оно здесь, у своего часа.
                if (amount != null) stateDescription = amount
            },
    ) {
        val labelStyle = hourLabelStyle(
            textScale,
            weight = if (isMidnight || isNow || selected) 600 else 500,
            color = if (isNow || isMidnight || selected) palette.ink else palette.ink2,
        )
        val labelModifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 3.dp * scale)
            .wrapContentWidth(Alignment.CenterHorizontally, unbounded = true)
        // «Сейчас» без плашки и без кромки (Дима 01.12.2026): отличается тем, что подпись цвета текста; выбранный час отмечает
        // светлая колонка (HourBlock).
        // «17» диктор читает числом; час читается как время («17:00»).
        val labelSpoken = if (label.isNotEmpty() && label.all { it.isDigit() }) "$label:00" else label
        Text(
            label,
            style = labelStyle,
            maxLines = 1,
            softWrap = false,
            modifier = labelModifier.semantics { contentDescription = labelSpoken },
        )

        SmallWeatherGlyph(
            condition = point.condition,
            isDay = point.isDay,
            wet = isStormWet(point.precipitationMm),
            // Значки растут не больше чем в 1,3 раза от крупного шрифта (design-system-details §4); на широком окне по макету.
            size = glyph,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 24.dp * scale),
            description = if (drizzleHour) stringResource(R.string.wx_drizzle) else conditionName(point.condition),
            drizzle = drizzleHour,
        )

        Text(
            temperatureText(point.temperature),
            style = pogodaText(14f * textScale, 600, lineHeight = 1f, tabular = true),
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = (curveY - TEMPERATURE_LABEL_RISE).dp * scale + curveShift)
                .wrapContentWidth(Alignment.CenterHorizontally, unbounded = true),
        )
    }
}

/**
 * Видны ли сейчас на ленте мокрые часы. Пока их не видно, зоны воды нет и карточка ниже: когда ждать дождя, говорит
 * заголовок (макет, доска 1). Дошли до дождя прокруткой, и карточка один раз плавно подрастает; пока прогноз тот же,
 * обратно не сжимается, чтобы страница не прыгала. [columnPx] ширина часа, [marginsPx] поля вокруг ленты: до первой раскладки ширина
 * ленты считается по окну.
 */
@Composable
private fun rainInSight(points: List<HourPoint>, scroll: ScrollState, columnPx: Float, marginsPx: Float): Boolean {
    val wet = remember(points) { points.map(HourWater::isWet) }
    val window = LocalWindowInfo.current.containerSize.width
    val seen by remember(wet, columnPx, marginsPx, window) {
        derivedStateOf {
            val viewport = if (scroll.viewportSize > 0) scroll.viewportSize.toFloat() else window - marginsPx
            val first = (scroll.value / columnPx).toInt()
            val last = ((scroll.value + viewport) / columnPx).toInt() - 1
            (first..last).any { wet.getOrElse(it) { false } }
        }
    }
    // Новый прогноз начинает заново: дождь из сохранённого вчера не должен держать карточку высокой.
    var opened by rememberSaveable(wet) { mutableStateOf(false) }
    LaunchedEffect(seen, wet) { if (seen) opened = true }
    return wet.any { it } && (seen || opened)
}

/** Поля страницы и ленты по обе стороны от часов. */
private val StripMargins = 20.dp * 2 + StripInset

/** Количество осадков часа словами «0,3 мм», «<0,1 мм», «1,2 см»; без [unit] одно число; пусто, если час сухой. */
@Composable
internal fun hourAmountText(hour: HourPoint, unit: Boolean = true): String? {
    if (!HourWater.isWet(hour)) return null
    val amount = HourWater.amount(hour, LocalLocale.current.platformLocale)
    if (!unit) return amount
    return "$amount\u00A0${stringResource(if (HourWater.inCentimetres(hour)) R.string.cm_unit else R.string.mm_unit)}"
}

/** «Дождь с 20:00, слабый», «Снег в 17:00, сильный»; пусто, если ждать нечего ([RainAhead]). */
@Composable
internal fun rainAheadText(points: List<HourPoint>, zone: ZoneId): String? {
    val ahead = remember(points) { RainAhead.of(points) } ?: return null
    val kind = when (ahead.kind) {
        PrecipitationKind.Rain -> R.string.kind_rain
        PrecipitationKind.Snow -> R.string.kind_snow
        PrecipitationKind.Storm -> R.string.notify_summary_kind_storm
        PrecipitationKind.Drizzle -> R.string.kind_drizzle
        PrecipitationKind.Generic -> R.string.kind_generic
    }
    val text = stringResource(if (ahead.singleHour) R.string.rain_ahead_at else R.string.rain_ahead_from, stringResource(kind), clockText(ahead.start, zone))
    // У мороси и грозы силы нет: морось всегда слабая, а у грозы дело не в дожде.
    val strength = if (ahead.kind == PrecipitationKind.Rain || ahead.kind == PrecipitationKind.Snow) {
        stringArrayResource(R.array.rain_strength)[ahead.intensity.ordinal]
    } else {
        null
    }
    return listOfNotNull(text, strength).joinToString(", ")
}

/** Метка колонки часа для проверки вёрстки: подписи должны входить в неё с запасом. */
internal const val HOUR_COLUMN_TAG = "hourColumn"

/** Подпись часа над значком; по ней же считается ширина колонки под «Сейчас». */
private fun hourLabelStyle(textScale: Float, weight: Int, color: Color = Color.Unspecified) =
    pogodaText(14f * textScale, weight, color = color, lineHeight = 16f / 14f, tabular = true)

/** Предел роста значков ленты при крупном шрифте. */
private const val GLYPH_MAX_SCALE = 1.3f

/** Пунктир слева от первого часа нового дня. */
private fun Modifier.dayDivider(ink: Color): Modifier = drawBehind {
    drawLine(
        color = ink.copy(alpha = 0.30f),
        start = Offset(0f, 2.dp.toPx()),
        end = Offset(0f, size.height - 6.dp.toPx()),
        strokeWidth = 1.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
    )
}

/** Края ленты плавно гаснут, показывая, что её можно листать. */
internal fun Modifier.edgeFade(width: Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fade = minOf(width.toPx(), size.width / 2)
        drawRect(
            brush = Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = 0f, endX = fade),
            blendMode = BlendMode.DstIn,
        )
        drawRect(
            brush = Brush.horizontalGradient(
                0f to Color.Black,
                1f to Color.Transparent,
                startX = size.width - fade,
                endX = size.width,
            ),
            blendMode = BlendMode.DstIn,
        )
    }
