package io.github.dumahuch.pogodaapp.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.home.HourlyGeometry
import io.github.dumahuch.pogodaapp.home.hourLabel
import io.github.dumahuch.pogodaapp.home.hourPanelOf
import io.github.dumahuch.pogodaapp.home.isStormWet
import io.github.dumahuch.pogodaapp.home.precipitationText
import io.github.dumahuch.pogodaapp.home.roundTemperature
import io.github.dumahuch.pogodaapp.home.temperatureText
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.components.LocalGlass
import io.github.dumahuch.pogodaapp.ui.components.OnGlass
import io.github.dumahuch.pogodaapp.ui.components.glassCard
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.hourStripScale
import io.github.dumahuch.pogodaapp.ui.isLargeFont
import io.github.dumahuch.pogodaapp.ui.pogodaText
import io.github.dumahuch.pogodaapp.ui.surfaceSelected
import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.HourDetails
import io.github.dumahuch.pogodaapp.weather.HourPoint
import io.github.dumahuch.pogodaapp.weather.HourSnow
import java.time.ZoneId
import java.util.Locale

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

/** Карточка «По часам»: заголовок и своё содержимое (лента или заглушки). */
@Composable
fun HourlyFrame(modifier: Modifier = Modifier, content: @Composable () -> Unit) = OnGlass(LocalGlass.current) {
    val glass = LocalGlass.current
    Column(
        modifier
            .fillMaxWidth()
            .glassCard(RoundedCornerShape(26.dp), glass)
            .padding(top = 14.dp, bottom = 10.dp),
    ) {
        // Подпись «Осадки, мм» в углу убрана (22.11.2026): единица стоит у самого количества над водой.
        Text(
            stringResource(R.string.hourly_title),
            style = pogodaText(13f, 700),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp).semantics { heading() },
        )
        content()
    }
}

/**
 * Лента часов: время, значок, температура на плавной линии, осадки водой снизу (вариант В1, 22.11.2026).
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
) {
    if (points.isEmpty()) return
    val nowLabel = stringResource(R.string.now)
    val locale = LocalLocale.current.platformLocale
    val rounded = remember(points) { points.map { roundTemperature(it.temperature) } }
    val extra = mockStripExtra
    val curve = remember(rounded, extra) {
        HourlyGeometry.curveY(rounded).map { val e = extra / 1.5f; 82f + e * 0.25f + (it - 82f) * (28f + e * 0.6f) / 28f }
    }
    val precipitation = remember(points) { points.map { it.precipitationMm } }
    val snow = remember(points) { points.map { it.snowfallCm } }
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
    val nowStyle = remember(textScale) { hourLabelStyle(textScale, 700) }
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
    // Тёмная фигура часа и панели исчезает плавно, пока панель сворачивается: колонку она помнит.
    val lastIndex = remember { LastIndex() }
    if (selectedIndex != null) lastIndex.value = selectedIndex
    val blockAlpha by animateFloatAsState(if (selectedIndex != null) 1f else 0f, tween(PANEL_MS), label = "hourBlock")
    val palette = LocalPogodaPalette.current
    // Без дождя в ближайшие сутки зоны воды нет, лента ниже (макет 01.12.2026).
    val wet = remember(precipitation) { HourlyGeometry.needsWater(precipitation) }
    val stripHeight = (if (wet) HourlyGeometry.HEIGHT else HourlyGeometry.HEIGHT_DRY).dp * k + glyphShift + extra.dp
    val spec = remember(stripHeight, column) { HourBlockSpec(column, stripHeight, StripInset) }

    Column(modifier.fillMaxWidth().hourBlock(palette.surfaceSelected(), spec, { lastIndex.value }, { scroll.value }, { blockAlpha })) {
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
                if (wet) WaterLayer(precipitation, snow, locale, Modifier.matchParentSize(), k, textScale, column)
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
                            locale = locale,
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
 * Осадки водой снизу ленты (вариант В1, решение Димы 22.11.2026): плавная заливка по часам, тёмная кромка того же тона
 * (не белая: белого свечения на графиках нет), пунктир на 1 мм/ч и над самым сильным часом каждого дождя количество
 * «0,6 мм». В сухие часы ничего (раньше черта и «–» в каждом часе). Высоты: [HourlyGeometry.waterHeight].
 */
@Composable
internal fun WaterLayer(
    values: List<Double>,
    snowCm: List<Double>,
    locale: Locale,
    modifier: Modifier,
    stretch: Float = 1f,
    textScale: Float = 1f,
    columnWidth: Dp = HourColumnWidth * stretch,
) {
    if (values.none { it > 0.0 }) return
    val palette = LocalPogodaPalette.current
    val measurer = rememberTextMeasurer()
    val mm = stringResource(R.string.mm_unit)
    val cm = stringResource(R.string.cm_unit)
    val scale = stringResource(R.string.hourly_water_scale)
    val labelStyle = remember(palette, textScale) {
        pogodaText(12f * textScale, 600, color = palette.ink, lineHeight = 1f, tabular = true)
    }
    val scaleStyle = remember(palette, textScale) { pogodaText(11f * textScale, 600, color = palette.ink2, lineHeight = 1f) }
    val heights = remember(values) { values.map { HourlyGeometry.waterHeight(it) } }
    // Вода дождя и снега: снег лилового цвета лежит над дождём, как слои; час только со снегом целиком лиловый.
    val shares = remember(values, snowCm) { values.indices.map { HourSnow.share(values[it], snowCm.getOrElse(it) { 0.0 }) } }
    val rainHeights = remember(values, snowCm) {
        values.indices.map {
            val rain = HourSnow.rainMm(values[it], snowCm.getOrElse(it) { 0.0 })
            if (rain < MIN_RAIN_MM) 0f else minOf(HourlyGeometry.waterHeight(rain), heights[it])
        }
    }
    val hasSnow = shares.any { it > 0.0 }
    val peaks = remember(values) { HourlyGeometry.waterPeaks(values) }
    val edge = if (palette.darkInk) WaterEdgeOnLight else WaterEdgeOnDark
    val snowFill = if (palette.darkInk) SnowFillOnLight else SnowFillOnDark
    val snowEdge = if (palette.darkInk) SnowEdgeOnLight else SnowEdgeOnDark
    Canvas(modifier) {
        val unit = density * stretch
        val width = columnWidth.toPx()
        val bottom = size.height
        fun x(index: Int) = index * width + width / 2
        fun y(h: List<Float>, index: Int) = bottom - h[index] * unit
        fun surface(h: List<Float>) = Path().apply {
            moveTo(0f, y(h, 0))
            lineTo(x(0), y(h, 0))
            for (i in 1 until h.size) {
                val middle = (x(i - 1) + x(i)) / 2
                cubicTo(middle, y(h, i - 1), middle, y(h, i), x(i), y(h, i))
            }
            lineTo(size.width, y(h, h.lastIndex))
        }
        fun filled(h: List<Float>) = Path().apply {
            addPath(surface(h))
            lineTo(size.width, bottom)
            lineTo(0f, bottom)
            close()
        }
        val last = heights.lastIndex
        val oneMm = bottom - HourlyGeometry.WATER_ONE_MM * unit
        drawLine(
            palette.ink.copy(alpha = 0.35f),
            Offset(0f, oneMm),
            Offset(size.width, oneMm),
            strokeWidth = 1f * unit,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f * unit, 4f * unit)),
        )
        // Подписи пиков считаем заранее: подпись шкалы «1 мм/ч» сдвигается вправо, если налезает на одну из них.
        // Час, где в основном снег, подписан сантиметрами снега, остальные миллиметрами воды.
        val peakLabels = peaks.map { peak ->
            val snowy = HourSnow.showsSnow(values[peak], snowCm.getOrElse(peak) { 0.0 })
            val label = if (snowy) "${precipitationText(snowCm[peak], locale)} $cm" else "${precipitationText(values[peak], locale)} $mm"
            val text = measurer.measure(label, labelStyle)
            text to Offset(x(peak) - text.size.width / 2f, y(heights, peak) - text.size.height - 4f * unit)
        }
        val scaleText = measurer.measure(scale, scaleStyle)
        val scaleTop = oneMm - scaleText.size.height - 2f * unit
        var scaleLeft = 4f * unit
        var moved = true
        while (moved) {
            moved = false
            for ((text, at) in peakLabels) {
                val overlapsX = scaleLeft < at.x + text.size.width + 4f * unit && at.x < scaleLeft + scaleText.size.width + 4f * unit
                val overlapsY = scaleTop < at.y + text.size.height && at.y < scaleTop + scaleText.size.height
                if (overlapsX && overlapsY) {
                    scaleLeft = at.x + text.size.width + 8f * unit
                    moved = true
                }
            }
        }
        if (scaleLeft + scaleText.size.width <= size.width) drawText(scaleText, topLeft = Offset(scaleLeft, scaleTop))
        // Заливка и кромка гаснут к дну и к краям ленты (Дима 16.12.2026): без этого у открытой плашки часа и у первого часа
        // синее резалось прямыми краями. Слой нужен, чтобы маска краёв легла на всё нарисованное вместе.
        val fadeEdge = (width * EDGE_FADE_COLUMNS).coerceAtMost(size.width / 2) / size.width
        drawContext.canvas.saveLayer(Rect(0f, 0f, size.width, size.height), Paint())
        if (hasSnow) {
            // Слой снега: между поверхностью дождя и общей поверхностью (у часа без дождя от самого дна).
            val band = Path().apply {
                addPath(surface(heights))
                lineTo(size.width, y(rainHeights, last))
                lineTo(x(last), y(rainHeights, last))
                for (i in last downTo 1) {
                    val middle = (x(i - 1) + x(i)) / 2
                    cubicTo(middle, y(rainHeights, i), middle, y(rainHeights, i - 1), x(i - 1), y(rainHeights, i - 1))
                }
                lineTo(0f, y(rainHeights, 0))
                close()
            }
            drawPath(band, snowFill)
        }
        val fillTop = (bottom - (rainHeights.maxOrNull() ?: 0f) * unit).coerceAtMost(bottom - 1f)
        drawPath(
            filled(rainHeights),
            Brush.verticalGradient(
                0f to WaterFill,
                WATER_FILL_MIDDLE_AT to WaterFill.copy(alpha = WaterFill.alpha * WATER_FILL_MIDDLE),
                1f to WaterFill.copy(alpha = 0f),
                startY = fillTop,
                endY = bottom,
            ),
        )
        // Кромка только над водой: у дна (сухие часы) линия не нужна.
        clipRect(bottom = bottom - 1.5f * unit) {
            drawPath(surface(rainHeights), edge, style = Stroke(width = 2f * unit, cap = StrokeCap.Round))
            if (hasSnow) {
                // Кромка снега видна только там, где есть снег: между часами цвет плавно появляется и гаснет.
                val total = size.width
                val clear = snowEdge.copy(alpha = 0f)
                // Внутри buildList «size» это размер списка, поэтому ширина холста взята заранее.
                val stops = buildList {
                    add(0f to (if (shares[0] > 0.0) snowEdge else clear))
                    for (i in shares.indices) add((x(i) / total).coerceIn(0f, 1f) to (if (shares[i] > 0.0) snowEdge else clear))
                    add(1f to (if (shares[last] > 0.0) snowEdge else clear))
                }
                drawPath(
                    surface(heights),
                    Brush.horizontalGradient(colorStops = stops.toTypedArray(), startX = 0f, endX = size.width),
                    style = Stroke(width = 2f * unit, cap = StrokeCap.Round),
                )
            }
        }
        drawRect(
            Brush.horizontalGradient(
                0f to Color.Transparent,
                fadeEdge to Color.Black,
                1f - fadeEdge to Color.Black,
                1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
        drawContext.canvas.restore()
        for ((text, at) in peakLabels) drawText(text, topLeft = at)
    }
}

/** На какой доле высоты заливки (от верхней кромки к дну) вода вдвое прозрачнее, и во сколько раз: дальше она гаснет до нуля у дна. */
private const val WATER_FILL_MIDDLE_AT = 0.6f
private const val WATER_FILL_MIDDLE = 0.36f

/** Ширина затухания заливки у краёв ленты, в колонках: до центра первого часа. */
private const val EDGE_FADE_COLUMNS = 0.5f

/** Дождь в смешанном часе меньше этого (мм) не рисуется отдельно от снега: иначе тонкая синяя полоска мешала бы снегу. */
private const val MIN_RAIN_MM = 0.05

private val WaterFill = Color(0xFF2A8FE0).copy(alpha = 0.62f)
/** Снег на ленте: светлый лилово-белый на тёмном небе, насыщенный лиловый на светлом, чтобы не сливался с водой и стеклом. */
private val SnowFillOnDark = Color(0xFFE6EAFF).copy(alpha = 0.78f)
private val SnowFillOnLight = Color(0xFF8C97D6).copy(alpha = 0.74f)
private val SnowEdgeOnDark = Color.White
private val SnowEdgeOnLight = Color(0xFF3E4A9A)
private val WaterEdgeOnLight = Color(0xFF0F4C9A)
private val WaterEdgeOnDark = Color(0xFF8FC3F5)

@Composable
internal fun CurveLayer(
    curve: List<Float>,
    modifier: Modifier,
    stretch: Float = 1f,
    shift: Dp = 0.dp,
    columnWidth: Dp = HourColumnWidth * stretch,
) {
    val palette = LocalPogodaPalette.current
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
        drawPath(path, palette.accent, style = Stroke(width = 1.8f * unit, cap = StrokeCap.Round))
        for (i in curve.indices) {
            val center = Offset(x(i), y(i))
            drawCircle(palette.ink, radius = 3.2f * unit, center = center)
            drawCircle(palette.accent, radius = 3.2f * unit, center = center, style = Stroke(width = 1.6f * unit))
        }
    }
}

@Composable
private fun HourColumn(
    label: String,
    isNow: Boolean,
    isMidnight: Boolean,
    point: HourPoint,
    curveY: Float,
    locale: Locale,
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
    val mmUnit = stringResource(R.string.mm_unit)
    val cmUnit = stringResource(R.string.cm_unit)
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
                if (point.precipitationMm > 0) {
                    stateDescription = if (HourSnow.showsSnow(point.precipitationMm, point.snowfallCm)) {
                        "${precipitationText(point.snowfallCm, locale)} $cmUnit"
                    } else {
                        "${precipitationText(point.precipitationMm, locale)} $mmUnit"
                    }
                }
            },
    ) {
        val labelStyle = hourLabelStyle(
            textScale,
            weight = if (isMidnight || isNow) 700 else 500,
            color = if (isNow || isMidnight || selected) palette.ink else palette.ink2,
        )
        val labelModifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 2.dp * scale)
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
            style = pogodaText(14f * textScale, 500, lineHeight = 1f, tabular = true),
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

var mockStripExtra = 0f

/** Метка колонки часа для проверки вёрстки: подписи должны входить в неё с запасом. */
internal const val HOUR_COLUMN_TAG = "hourColumn"

/** Подпись часа над значком; по ней же считается ширина колонки под «Сейчас». */
private fun hourLabelStyle(textScale: Float, weight: Int, color: Color = Color.Unspecified) =
    pogodaText(12f * textScale, weight, color = color, lineHeight = 20f / 12f, tabular = true)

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
