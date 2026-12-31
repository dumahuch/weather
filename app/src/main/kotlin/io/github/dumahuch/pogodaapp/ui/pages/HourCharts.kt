package io.github.dumahuch.pogodaapp.ui.pages

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.ui.HuePair
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.PogodaPalette
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.dataEdge
import io.github.dumahuch.pogodaapp.ui.dataTone
import io.github.dumahuch.pogodaapp.ui.drawGlowBar
import io.github.dumahuch.pogodaapp.ui.drawGlowPath
import io.github.dumahuch.pogodaapp.ui.drawHalo
import io.github.dumahuch.pogodaapp.ui.forecast.axisHourText
import io.github.dumahuch.pogodaapp.ui.forecast.hourClockText
import io.github.dumahuch.pogodaapp.ui.hueEdge
import io.github.dumahuch.pogodaapp.ui.metric.drawWindArrow
import kotlin.math.floor
import kotlin.math.roundToInt

/*
 * Графики по часам суток в едином виде (макет «Единый вид», доски 4 и 5): цвет показателя переходом, свечение, прошлое
 * сплошное, прогноз точками или контуром, наибольшее и наименьшее подписаны прямо на графике.
 */

/** Часов в сутках: значения графиков стоят по часу суток (0…23), ось от 00 до 24. */
internal const val HOURS = 24

/** Подпись точки на графике: час, значение (где стоит точка), текст и сторона (над точкой или под ней). */
internal class PointLabel(val hour: Int, val value: Double, val text: String, val above: Boolean = true)

/** Самое большое растяжение подписей на графике вместе со шрифтом системы: дальше они закрыли бы сам график. */
private const val MAX_CHART_FONT = 1.3f

/** Размер текста на холсте: растёт со шрифтом системы, но не больше [MAX_CHART_FONT]. */
@Composable
private fun chartSize(dp: Float): TextUnit {
    val density = LocalDensity.current
    return with(density) { (dp * density.fontScale.coerceIn(1f, MAX_CHART_FONT)).dp.toSp() }
}

@Composable
private fun axisStyle(): TextStyle = TextRole.caption(LocalPogodaPalette.current.ink2).copy(fontSize = chartSize(12f))

@Composable
private fun pointStyle(): TextStyle = TextRole.captionStrong(LocalPogodaPalette.current.ink).copy(fontSize = chartSize(12f))

/** Подписи часов под графиком: 00:00, 06:00, 12:00, 18:00, 24:00 (с минутами, чтобы не принять за дату). */
private fun DrawScope.hourAxis(measurer: TextMeasurer, style: TextStyle, y: Float) {
    listOf(0, 6, 12, 18, 24).forEach { hour ->
        val text = measurer.measure(axisHourText(hour), style)
        val left = (size.width * hour / HOURS - text.size.width / 2f).coerceIn(0f, size.width - text.size.width)
        drawText(text, topLeft = Offset(left, y))
    }
}

/** Ставит подписи по очереди; подпись, которая легла бы на уже поставленную, пропускается. */
private class LabelPlacer {
    private val taken = mutableListOf<Rect>()

    fun DrawScope.put(layout: TextLayoutResult, centerX: Float, top: Float) {
        val left = (centerX - layout.size.width / 2f).coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
        val at = Offset(left, top.coerceAtLeast(0f))
        val box = Rect(at, Size(layout.size.width.toFloat(), layout.size.height.toFloat()))
        if (taken.any { it.overlaps(box) }) return
        taken += box
        drawText(layout, topLeft = at)
    }
}

private fun linePath(points: List<Offset>) = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }

/** Прогноз рядом с прошлым: точки цвета линии, без свечения. */
private fun DrawScope.drawDotted(points: List<Offset>, color: Color, width: Float) {
    if (points.size < 2) return
    drawPath(
        linePath(points),
        color,
        style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, width * 2.4f))),
    )
}

/** Метка «сейчас»: ореол, белый круг и цвет линии в этой точке. */
private fun DrawScope.drawNowMark(at: Offset, color: Color, radius: Float) {
    drawHalo(at, color, radius * 2.4f)
    drawCircle(Color.White, radius * 1.4f, at)
    drawCircle(color, radius, at)
}

/**
 * Линия по часам суток ([values] по номеру часа 0…23, пусто где данных нет): до [nowIndex] сплошная, светится и с лёгкой
 * заливкой, дальше точками, на ней метка «сейчас». Без [nowIndex] (другой день) вся линия сплошная. [labels] подписи на
 * самой линии, сетки и подписей справа нет. [band] порывы над линией ветра, [arrows] куда дует под осью.
 */
@Composable
internal fun HourLine(
    values: List<Double?>,
    nowIndex: Int?,
    hue: HuePair,
    low: Double,
    high: Double,
    labels: List<PointLabel>,
    modifier: Modifier = Modifier,
    band: List<Double?>? = null,
    arrows: List<Int?>? = null,
    description: String = "",
) {
    val palette = LocalPogodaPalette.current
    val measurer = rememberTextMeasurer()
    val axis = axisStyle()
    val point = pointStyle()
    val edge = palette.hueEdge(hue)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(if (arrows != null) 184.dp else 156.dp)
            .then(if (description.isEmpty()) Modifier else Modifier.semantics { contentDescription = description }),
    ) {
        val arrowRow = if (arrows != null) 28.dp.toPx() else 0f
        val baseline = size.height - 20.dp.toPx() - arrowRow
        val top = 24.dp.toPx()
        // Под нижней точкой остаётся место на её подпись.
        val bottom = baseline - if (labels.any { !it.above }) 22.dp.toPx() else 4.dp.toPx()
        fun x(hour: Int) = size.width * hour / HOURS
        fun y(v: Double) = (bottom - (v - low) / (high - low) * (bottom - top)).toFloat()
        fun tone(px: Float) = lerp(hue.from, hue.to, (px / size.width).coerceIn(0f, 1f))
        val points = values.mapIndexedNotNull { i, v -> v?.let { Offset(x(i), y(it)) to i } }
        val brush = Brush.horizontalGradient(listOf(hue.from, hue.to), startX = 0f, endX = size.width)
        drawLine(palette.ink.copy(alpha = 0.2f), Offset(0f, baseline), Offset(size.width, baseline), 1.dp.toPx())
        if (band != null) drawGustBand(values, band, hue, ::x, ::y)
        arrows?.forEachIndexed { i, from ->
            if (from != null && i % ARROW_STEP == 1) {
                drawWindArrow(from, palette.ink, 16.dp.toPx(), Offset(x(i), size.height - 10.dp.toPx()))
            }
        }
        if (points.size >= 2) {
            val past = points.filter { nowIndex == null || it.second <= nowIndex }.map { it.first }
            if (nowIndex != null) drawDotted(points.filter { it.second >= nowIndex }.map { it.first }, hue.to, 2.dp.toPx())
            if (past.size >= 2) {
                if (nowIndex != null) {
                    val area = linePath(past).apply {
                        lineTo(past.last().x, baseline)
                        lineTo(past.first().x, baseline)
                        close()
                    }
                    drawPath(area, Brush.verticalGradient(listOf(hue.from.copy(alpha = 0.24f), hue.from.copy(alpha = 0f)), top, baseline))
                }
                drawGlowPath(linePath(past), brush, 2.4.dp.toPx(), edge)
            }
            if (nowIndex != null) {
                points.lastOrNull { it.second <= nowIndex }?.first?.let { drawNowMark(it, tone(it.x), 4.5.dp.toPx()) }
            }
        }
        val placer = LabelPlacer()
        labels.forEach { label ->
            val at = Offset(x(label.hour), y(label.value))
            drawCircle(palette.ink, 2.6.dp.toPx(), at)
            val layout = measurer.measure(label.text, point)
            val gap = 6.dp.toPx()
            with(placer) { put(layout, at.x, if (label.above) at.y - gap - layout.size.height else at.y + gap) }
        }
        hourAxis(measurer, axis, baseline + 4.dp.toPx())
    }
}

/** Полоса порывов: от линии до верхней кромки. */
private fun DrawScope.drawGustBand(values: List<Double?>, band: List<Double?>, hue: HuePair, x: (Int) -> Float, y: (Double) -> Float) {
    val pairs = values.indices.mapNotNull { i ->
        val v = values[i]
        val b = band.getOrNull(i)
        if (v != null && b != null) Triple(x(i), y(v), y(maxOf(b, v))) else null
    }
    if (pairs.size < 2) return
    val edge = pairs.map { Offset(it.first, it.third) }
    val area = linePath(edge).apply {
        pairs.asReversed().forEach { lineTo(it.first, it.second) }
        close()
    }
    drawPath(area, hue.from.copy(alpha = BAND_FILL))
    drawPath(linePath(edge), hue.from.copy(alpha = BAND_EDGE), style = Stroke(1.dp.toPx(), cap = StrokeCap.Round))
}

/** Заливка полосы порывов и её кромка. */
internal const val BAND_FILL = 0.18f
private const val BAND_EDGE = 0.55f

/** Стрелки «куда дует» под линией ветра: каждый третий час. */
private const val ARROW_STEP = 3

/** Столбик часа: прошедший заливкой с ореолом, прогноз контуром того же цвета. */
private fun DrawScope.drawHourBar(palette: PogodaPalette, color: Color, forecast: Boolean, at: Offset, bar: Size) {
    if (forecast) {
        val line = 1.5.dp.toPx()
        drawRoundRect(
            palette.dataTone(color),
            Offset(at.x + line / 2, at.y + line / 2),
            Size((bar.width - line).coerceAtLeast(line), (bar.height - line).coerceAtLeast(line)),
            CornerRadius(bar.width / 2),
            style = Stroke(line),
        )
    } else {
        val brush = Brush.verticalGradient(listOf(lerp(color, Color.White, BAR_LIGHT), color), startY = at.y, endY = at.y + bar.height)
        drawGlowBar(brush, color, palette.dataEdge(color), at, bar)
    }
}

/** Насколько верх столбика светлее его цвета. */
private const val BAR_LIGHT = 0.28f

/** Пунктир порога («защита с 3») и подпись над ним слева. */
private fun DrawScope.drawThreshold(palette: PogodaPalette, measurer: TextMeasurer, style: TextStyle, text: String, y: Float) {
    thresholdLine(palette, 0f, size.width, y)
    val layout = measurer.measure(text, style)
    drawText(layout, topLeft = Offset(0f, y - layout.size.height - 1.dp.toPx()))
}

/** Пунктир порога от [from] до [to]; им же рисуется образец в подписи плитки. */
private fun DrawScope.thresholdLine(palette: PogodaPalette, from: Float, to: Float, y: Float) {
    drawLine(
        palette.ink.copy(alpha = 0.45f),
        Offset(from, y),
        Offset(to, y),
        1.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
    )
}

/**
 * Столбики по часам суток цветом ступени: прошлые с ореолом, прогноз контуром, час «сейчас» шире; нулевые часы пустые.
 * Самый сильный час подписан над своим столбиком ([label]); нажатие или проведение пальцем выбирает другой час, и
 * подпись переходит к нему. [describe] значение часа со словом ступени для чтения с экрана. [scaleMax] наименьший верх
 * шкалы, чтобы слабые значения не выглядели большими. [threshold] порог пунктиром с подписью.
 */
@Composable
internal fun HourBars(
    values: List<Double?>,
    nowIndex: Int?,
    colorOf: (Double) -> Color,
    describe: (value: Double) -> String,
    label: (value: Double, hour: Int) -> String,
    noData: String,
    scaleMax: Double,
    modifier: Modifier = Modifier,
    threshold: Pair<Double, String>? = null,
) {
    val palette = LocalPogodaPalette.current
    val measurer = rememberTextMeasurer()
    val axis = axisStyle()
    val point = pointStyle()
    val peak = values.indices.filter { (values[it] ?: 0.0) > 0 }.maxByOrNull { values[it]!! }
    var picked by remember(values, nowIndex) { mutableStateOf<Int?>(null) }
    val spoken = picked ?: nowIndex ?: peak ?: HOURS / 2
    Canvas(
        modifier
            .fillMaxWidth()
            .height(150.dp)
            // Чтение с экрана: слайдер по часам (смахивание вверх и вниз меняет час), значение читается.
            .semantics {
                contentDescription = "${hourClockText(spoken)}, ${values.getOrNull(spoken)?.let(describe) ?: noData}"
                progressBarRangeInfo = ProgressBarRangeInfo(spoken.toFloat(), 0f..(HOURS - 1).toFloat(), HOURS - 2)
                setProgress { target ->
                    picked = target.roundToInt().coerceIn(0, HOURS - 1)
                    true
                }
            }
            .pointerInput(Unit) { detectTapGestures { picked = hourAt(it.x, size.width.toFloat()) } }
            .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> picked = hourAt(change.position.x, size.width.toFloat()) } },
    ) {
        val baseline = size.height - 20.dp.toPx()
        val top = 24.dp.toPx()
        val max = maxOf(scaleMax, values.filterNotNull().maxOrNull() ?: 0.0)
        fun y(v: Double) = (baseline - v / max * (baseline - top)).toFloat()
        drawLine(palette.ink.copy(alpha = 0.2f), Offset(0f, baseline), Offset(size.width, baseline), 1.dp.toPx())
        threshold?.let { (level, text) -> drawThreshold(palette, measurer, axis, text, y(level)) }
        val slot = size.width / HOURS
        val narrow = minOf(slot * 0.46f, 6.dp.toPx())
        val wide = minOf(slot * 0.8f, 10.dp.toPx())
        val chosen = picked ?: nowIndex
        values.forEachIndexed { i, v ->
            val value = v ?: 0.0
            if (value <= 0) return@forEachIndexed
            val w = if (i == chosen) wide else narrow
            val h = maxOf(w, baseline - y(value))
            drawHourBar(palette, colorOf(value), nowIndex != null && i > nowIndex, Offset((i + 0.5f) * slot - w / 2, baseline - h), Size(w, h))
        }
        val labelled = picked ?: peak
        val value = labelled?.let { values.getOrNull(it) }
        if (labelled != null && value != null) {
            val layout = measurer.measure(label(value, labelled), point)
            val h = if (value > 0) maxOf(wide, baseline - y(value)) else 0f
            with(LabelPlacer()) { put(layout, (labelled + 0.5f) * slot, baseline - h - 6.dp.toPx() - layout.size.height) }
        }
        hourAxis(measurer, axis, baseline + 4.dp.toPx())
    }
}

/** Час суток под точкой касания [x] на холсте шириной [width]. */
private fun hourAt(x: Float, width: Float): Int = floor(x / width * HOURS).toInt().coerceIn(0, HOURS - 1)

/**
 * Столбики на плитке: как на странице, но без подписи пика и выбора; ось 0, 12, 24. Подпись порога стоит над рисунком
 * с образцом пунктира: у самой линии на узкой плитке на неё наезжали столбики (31.12.2026).
 */
@Composable
internal fun MiniBars(
    values: List<Double?>,
    nowIndex: Int?,
    colorOf: (Double) -> Color,
    scaleMax: Double,
    threshold: Pair<Double, String>,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPogodaPalette.current
    val measurer = rememberTextMeasurer()
    val axis = axisStyle()
    Canvas(modifier.fillMaxWidth().height(64.dp)) {
        val baseline = size.height - 16.dp.toPx()
        val label = measurer.measure(threshold.second, axis)
        val top = label.size.height + 2.dp.toPx()
        val max = maxOf(scaleMax, values.filterNotNull().maxOrNull() ?: 0.0)
        fun y(v: Double) = (baseline - v / max * (baseline - top)).toFloat()
        drawLine(palette.ink.copy(alpha = 0.2f), Offset(0f, baseline), Offset(size.width, baseline), 1.dp.toPx())
        thresholdLine(palette, 0f, size.width, y(threshold.first))
        val sample = 12.dp.toPx()
        thresholdLine(palette, 0f, sample, label.size.height / 2f)
        drawText(label, topLeft = Offset(sample + 4.dp.toPx(), 0f))
        val slot = size.width / HOURS
        val w = minOf(slot * 0.6f, 4.dp.toPx())
        values.forEachIndexed { i, v ->
            val value = v ?: 0.0
            if (value <= 0) return@forEachIndexed
            val h = maxOf(w, baseline - y(value))
            drawHourBar(palette, colorOf(value), nowIndex != null && i > nowIndex, Offset((i + 0.5f) * slot - w / 2, baseline - h), Size(w, h))
        }
        dayAxis(measurer, axis, baseline + 2.dp.toPx())
    }
}

/** Короткая ось маленьких графиков: 0, 12, 24. */
private fun DrawScope.dayAxis(measurer: TextMeasurer, style: TextStyle, y: Float) {
    listOf(0, 12, 24).forEach { hour ->
        val text = measurer.measure(hour.toString(), style)
        val left = (size.width * hour / HOURS - text.size.width / 2f).coerceIn(0f, size.width - text.size.width)
        drawText(text, topLeft = Offset(left, y))
    }
}

/** Наименьший размах шкалы маленькой линии дня (мм или гПа), как у большого графика: ровный день остаётся ровным. */
private const val MIN_SPARK_SPAN = 6.0

/**
 * Маленькая линия дня (список давления, плитки), как большой график, только без подписей: у сегодняшнего дня пройденное
 * светится, дальше точки и метка «сейчас» ([nowIndex] текущий час); у других дней вся линия светится.
 * У каждого дня своя шкала с наименьшим размахом, чтобы по форме можно было сравнить с сегодняшним.
 */
@Composable
internal fun SparkLine(values: List<Double?>, nowIndex: Int?, hue: HuePair, modifier: Modifier, description: String = "") {
    val palette = LocalPogodaPalette.current
    val edge = palette.hueEdge(hue)
    val known = values.filterNotNull()
    Canvas(modifier.semantics { if (description.isNotEmpty()) contentDescription = description }) {
        if (known.size < 2) return@Canvas
        val mid = (known.min() + known.max()) / 2
        val span = maxOf(known.max() - known.min(), MIN_SPARK_SPAN)
        val pad = 5.dp.toPx()
        val points = values.mapIndexedNotNull { i, v ->
            v?.let {
                val y = size.height / 2 - ((it - mid) / span).toFloat() * (size.height - 2 * pad)
                Offset(pad + (size.width - 2 * pad) * i / (HOURS - 1), y) to i
            }
        }
        val brush = Brush.horizontalGradient(listOf(hue.from, hue.to), startX = 0f, endX = size.width)
        val past = points.filter { nowIndex == null || it.second <= nowIndex }.map { it.first }
        if (nowIndex != null) drawDotted(points.filter { it.second >= nowIndex }.map { it.first }, hue.to, 1.5.dp.toPx())
        if (past.size >= 2) drawGlowPath(linePath(past), brush, 2.dp.toPx(), edge)
        if (nowIndex != null) {
            points.lastOrNull { it.second <= nowIndex }?.first?.let { drawNowMark(it, lerp(hue.from, hue.to, it.x / size.width), 2.5.dp.toPx()) }
        }
    }
}

/**
 * Столбики осадков за сутки (строка дня, плитка дня): тонкая линия суток, часы с осадками поднимаются над ней
 * столбиками цвета дождя; сухой день это ровная линия. [axisHeight] место под подписи 0, 12, 24 (плитка дня).
 */
@Composable
internal fun DayBars(values: List<Double?>, hue: HuePair, description: String, modifier: Modifier, axisHeight: Dp = 0.dp) {
    val palette = LocalPogodaPalette.current
    val measurer = rememberTextMeasurer()
    val axis = axisStyle()
    val edge = palette.hueEdge(hue)
    Canvas(modifier.height(28.dp + axisHeight).semantics { contentDescription = description }) {
        val bottom = size.height - axisHeight.toPx()
        val max = maxOf(MIN_RAIN_SCALE_MM, values.filterNotNull().maxOrNull() ?: 0.0)
        val step = size.width / HOURS
        val w = (step * 0.62f).coerceAtMost(4.dp.toPx())
        val base = 1.dp.toPx()
        drawRoundRect(palette.ink.copy(alpha = 0.22f), Offset(0f, bottom - base), Size(size.width, base), CornerRadius(base / 2))
        values.forEachIndexed { h, v ->
            val value = v ?: 0.0
            if (value <= 0) return@forEachIndexed
            val height = maxOf(5.dp.toPx(), (value / max).toFloat() * (bottom - 4.dp.toPx()))
            val at = Offset(h * step + (step - w) / 2, bottom - height)
            drawGlowBar(Brush.verticalGradient(listOf(hue.from, hue.to), startY = at.y, endY = bottom), hue.from, edge, at, Size(w, height))
        }
        if (axisHeight > 0.dp) dayAxis(measurer, axis, bottom + 2.dp.toPx())
    }
}

/** Наименьший верх шкалы столбиков осадков, мм за час: слабый дождь не должен выглядеть ливнем. */
private const val MIN_RAIN_SCALE_MM = 1.5
