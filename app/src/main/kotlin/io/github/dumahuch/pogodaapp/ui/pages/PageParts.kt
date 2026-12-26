package io.github.dumahuch.pogodaapp.ui.pages

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.Manrope
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.components.FitText
import io.github.dumahuch.pogodaapp.ui.components.LocalGlass
import io.github.dumahuch.pogodaapp.ui.components.OnGlass
import io.github.dumahuch.pogodaapp.ui.components.breakableAtHyphens
import io.github.dumahuch.pogodaapp.ui.components.glassCard
import io.github.dumahuch.pogodaapp.ui.dataEdge
import io.github.dumahuch.pogodaapp.ui.details.BigValue
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.forecast.axisHourText
import io.github.dumahuch.pogodaapp.ui.forecast.hourClockText
import io.github.dumahuch.pogodaapp.ui.largeFont
import io.github.dumahuch.pogodaapp.ui.metric.drawWindArrow
import io.github.dumahuch.pogodaapp.ui.metric.longestWord
import io.github.dumahuch.pogodaapp.ui.metric.weekDayColumn
import io.github.dumahuch.pogodaapp.ui.pogodaText
import io.github.dumahuch.pogodaapp.ui.sunmoon.Card
import io.github.dumahuch.pogodaapp.ui.sunmoon.CardTitle
import io.github.dumahuch.pogodaapp.ui.sunmoon.drawGlowPath
import io.github.dumahuch.pogodaapp.ui.sunmoon.drawHalo
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * Общие части страниц плиток «Подробно» по единому стилю (claude/rules-style.md): карточка «Сейчас» с символом справа,
 * полукруг ступеней (тот же символ стоит на плитке), линия и штрихи по часам, легенда как у карт, неброское пояснение
 * шкал и источников в конце страницы.
 */

/** Цвета ступеней УФ (ВОЗ: низкий, умеренный, высокий, очень высокий, экстремальный) в приглушённой гамме приложения. */
internal val UvColors = listOf(Color(0xFF6FCF7A), Color(0xFFF2D04B), Color(0xFFF29A3E), Color(0xFFE8584F), Color(0xFFA77BE8))

/** Цвета ступеней EAQI (EEA: от хорошего до крайне плохого). */
internal val AirColors = listOf(
    Color(0xFF5BC8A8), Color(0xFF9ED25F), Color(0xFFF2D04B), Color(0xFFF29A3E), Color(0xFFE8584F), Color(0xFF9B5BC8),
)

/** Давление: пониженное, нормальное, повышенное. */
internal val PressureColors = listOf(Color(0xFF8DB4F0), Color(0xFFB9A6F2), Color(0xFFF2B98A))
internal val PressureLine = Color(0xFFB9A6F2)

/**
 * Карточка «Сейчас»: заголовок, крупное значение с единицей, главное слово, пояснение, символ справа и сведения ниже.
 * Число стоит сразу под заголовком на всех страницах, какой бы высоты ни был символ. Точка цвета ступени [wordDot] только
 * там, где ступень не показывает сам символ (полукруг).
 */
@Composable
internal fun NowCard(
    title: String,
    value: String,
    unit: String?,
    word: String?,
    note: String?,
    symbol: @Composable () -> Unit,
    wordDot: Color? = null,
    below: @Composable ColumnScope.() -> Unit = {},
) {
    val palette = LocalPogodaPalette.current
    Card {
        CardTitle(title)
        SymbolBeside(symbol, Modifier.fillMaxWidth().padding(top = 2.dp).semantics(mergeDescendants = true) {}) {
            Column {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(value, style = pogodaText(30f, 300, lineHeight = 1.1f, letterSpacing = (-0.5f).sp, tabular = true), maxLines = 1)
                    if (unit != null) {
                        Text(unit.replace(' ', '\u00A0'), style = pogodaText(13f, 600, color = palette.ink2), modifier = Modifier.padding(start = 8.dp, bottom = 8.dp), maxLines = 1)
                    }
                }
                word?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        wordDot?.let { dot -> Box(Modifier.padding(end = 8.dp).size(10.dp).background(dot, CircleShape)) }
                        FitText(it, style = pogodaText(18f, 600, lineHeight = 1.2f))
                    }
                }
                note?.let { FitText(it, pogodaText(12.5f, 500, color = palette.ink2, lineHeight = 1.3f), Modifier.padding(top = 2.dp)) }
            }
        }
        Column(content = below)
    }
}

/**
 * Текст [text] слева и [symbol] справа, пока самое длинное слово помещается рядом с символом; иначе символ уходит под
 * текст, а тексту достаётся вся ширина («Экстремальный», «tagsüber» на узком окне и при крупном шрифте, 24.12.2026).
 */
@Composable
private fun SymbolBeside(symbol: @Composable () -> Unit, modifier: Modifier, text: @Composable () -> Unit) {
    Layout(listOf(text, { Box { symbol() } }), modifier) { (texts, symbols), constraints ->
        val free = constraints.copy(minWidth = 0, minHeight = 0)
        val picture = symbols.first().measure(free)
        val width = constraints.maxWidth
        val room = if (picture.width == 0) width else width - picture.width - SymbolGap.roundToPx()
        val words = texts.first()
        val beside = words.minIntrinsicWidth(Constraints.Infinity) <= room
        val column = words.measure(free.copy(maxWidth = if (beside) room else width))
        val height = if (beside) maxOf(column.height, picture.height) else column.height + picture.height
        layout(width, height) {
            column.placeRelative(0, 0)
            picture.placeRelative(width - picture.width, if (beside) 0 else column.height)
        }
    }
}

private val SymbolGap = 8.dp

/**
 * Полукруг ступеней: дуга цветами ступеней (границы [bands] в долях шкалы, последняя 1), метка белым кругом с цветом
 * ступени внутри на доле [fraction]. Тот же символ на плитке «Подробно» и в карточке «Сейчас».
 */
@Composable
internal fun StepGauge(fraction: Float, bands: List<Float>, colors: List<Color>, modifier: Modifier = Modifier, width: Dp = 112.dp) {
    Canvas(modifier.size(width = width, height = width * GAUGE_RATIO)) {
        val stroke = 7.dp.toPx()
        val radius = size.width / 2 - stroke
        val c = Offset(size.width / 2, radius + stroke)
        var from = 0f
        bands.forEachIndexed { i, to ->
            drawArc(
                colors[i.coerceAtMost(colors.lastIndex)],
                startAngle = 180f + from * 180f,
                sweepAngle = (to - from) * 180f,
                useCenter = false,
                topLeft = Offset(c.x - radius, c.y - radius),
                size = Size(2 * radius, 2 * radius),
                style = Stroke(stroke),
            )
            from = to
        }
        // Круглые концы дуги.
        drawCircle(colors.first(), stroke / 2, Offset(c.x - radius, c.y))
        drawCircle(colors[(bands.size - 1).coerceAtMost(colors.lastIndex)], stroke / 2, Offset(c.x + radius, c.y))
        val f = fraction.coerceIn(0f, 1f)
        val angle = Math.toRadians(180.0 + f * 180.0)
        val at = Offset(c.x + radius * kotlin.math.cos(angle).toFloat(), c.y + radius * kotlin.math.sin(angle).toFloat())
        val band = bands.indexOfFirst { f <= it }.let { if (it < 0) bands.lastIndex else it }
        drawCircle(Color.White, 7.dp.toPx(), at)
        drawCircle(colors[band.coerceAtMost(colors.lastIndex)], 4.dp.toPx(), at)
    }
}

/** Квадратик цвета самого сильного часа. */
private val PeakMark = RoundedCornerShape(3.dp)

/** Часов в сутках: значения графиков стоят по часу суток (0…23), ось от 00 до 24. */
internal const val HOURS = 24

/** Высота полукруга от ширины: дуга и половина толщины метки. */
private const val GAUGE_RATIO = 0.62f

/** Полоса порывов на линии ветра: заливка и верхняя кромка. */
private const val BAND_FILL = 0.18f
private const val BAND_EDGE = 0.55f

/** Стрелки «куда дует» под линией ветра: каждый третий час. */
private const val ARROW_STEP = 3

/** Время на оси и рядом с пиком второстепенное: мельче и бледнее значений. */
private const val TIME_ALPHA = 0.62f

private fun hourText(hour: Int) = axisHourText(hour)

/** Подписи часов под графиком: 00:00, 06:00, 12:00, 18:00, 24:00 (с минутами, чтобы не принять за дату). */
private fun DrawScope.hourAxis(measurer: TextMeasurer, style: TextStyle, x: (Float) -> Float, y: Float) {
    val small = style.copy(color = style.color.copy(alpha = style.color.alpha * TIME_ALPHA))
    listOf(0, 6, 12, 18, 24).forEach { hour ->
        val text = measurer.measure(hourText(hour), small)
        val left = (x(hour / 24f) - text.size.width / 2f).coerceIn(0f, size.width - text.size.width)
        drawText(text, topLeft = Offset(left, y))
    }
}

/**
 * Линия по часам суток ([values] по номеру часа 0…23, пусто где данных нет): пройденное до [nowIndex] светится и с лёгкой заливкой, дальше пунктир точками; метка «сейчас»
 * с ореолом и вертикалью. Без [nowIndex] (другой день) линия ровная, без свечения и метки. [grid] линии сетки
 * (значение и подпись справа), не больше трёх.
 */
@Composable
internal fun HourLine(
    values: List<Double?>,
    nowIndex: Int?,
    color: Color,
    low: Double,
    high: Double,
    grid: List<Pair<Double, String>>,
    modifier: Modifier = Modifier,
    band: List<Double?>? = null,
    arrows: List<Int?>? = null,
    description: String = "",
) {
    val palette = LocalPogodaPalette.current
    val measurer = rememberTextMeasurer()
    val label = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, color = palette.ink2)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(if (arrows != null) 178.dp else 150.dp)
            .then(if (description.isEmpty()) Modifier else Modifier.semantics { contentDescription = description }),
    ) {
        val style = label.copy(fontSize = 11.dp.toSp())
        val top = 22.dp.toPx()
        val bottom = size.height - (if (arrows != null) 52.dp else 24.dp).toPx()
        // Справа поле под подписи сетки: линия графика до них не доходит и не идёт сквозь них (Дима 26.11).
        val labels = grid.map { measurer.measure(it.second, style) }
        val gutter = if (labels.isEmpty()) 0f else labels.maxOf { it.size.width } + 6.dp.toPx()
        fun x(fraction: Float) = 8.dp.toPx() + (size.width - 16.dp.toPx() - gutter) * fraction
        fun xi(i: Int) = x(i / HOURS.toFloat())
        fun y(v: Double) = (bottom - (v - low) / (high - low) * (bottom - top)).toFloat()
        // Правая ось: линии сетки кончаются у поля, подписи стоят в поле по центру своих линий. Подписываются только линии,
        // между которыми хватает места на подпись с запасом: у давления линии в 11 dp друг от друга, и три подписи
        // слипались в блок текста (Дима 26.11). Первой берётся верхняя, затем нижняя, потом остальные.
        val ys = grid.map { y(it.first) }
        grid.forEachIndexed { i, _ -> drawLine(palette.ink.copy(alpha = 0.12f), Offset(0f, ys[i]), Offset(size.width - gutter, ys[i]), 1.dp.toPx()) }
        val minGap = (labels.maxOfOrNull { it.size.height } ?: 0) + 4.dp.toPx()
        val shown = mutableListOf<Int>()
        val byY = grid.indices.sortedBy { ys[it] }
        val priority = listOfNotNull(byY.firstOrNull(), byY.lastOrNull()) + byY.drop(1).dropLast(1)
        priority.distinct().forEach { i -> if (shown.all { abs(ys[it] - ys[i]) >= minGap }) shown += i }
        shown.forEach { i ->
            drawText(labels[i], topLeft = Offset(size.width - labels[i].size.width, ys[i] - labels[i].size.height / 2f))
        }
        val points = values.mapIndexedNotNull { i, v -> v?.let { Offset(xi(i), y(it)) to i } }
        fun path(list: List<Offset>) = Path().apply { list.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
        // Полоса порывов: от линии до верхней кромки, без свечения.
        if (band != null) {
            val pairs = values.indices.mapNotNull { i -> val v = values[i]; val b = band.getOrNull(i); if (v != null && b != null) Triple(xi(i), y(v), y(maxOf(b, v))) else null }
            if (pairs.size >= 2) {
                val edge = pairs.map { Offset(it.first, it.third) }
                val area = path(edge).apply { pairs.asReversed().forEach { lineTo(it.first, it.second) }; close() }
                drawPath(area, color.copy(alpha = BAND_FILL))
                drawPath(path(edge), color.copy(alpha = BAND_EDGE), style = Stroke(1.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        // Стрелки «куда дует» через каждые 3 часа под графиком.
        arrows?.forEachIndexed { i, from ->
            if (from != null && i % ARROW_STEP == 1) {
                drawWindArrow(from, palette.ink.copy(alpha = 0.8f), 18.dp.toPx(), Offset(xi(i), size.height - 36.dp.toPx()))
            }
        }
        if (points.size >= 2) {
            if (nowIndex == null) {
                drawPath(path(points.map { it.first }), color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            } else {
                val past = points.filter { it.second <= nowIndex }.map { it.first }
                val future = points.filter { it.second >= nowIndex }.map { it.first }
                if (future.size >= 2) {
                    drawPath(
                        path(future),
                        palette.ink.copy(alpha = 0.55f),
                        style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 5.dp.toPx()))),
                    )
                }
                if (past.size >= 2) {
                    val area = path(past).apply {
                        lineTo(past.last().x, bottom)
                        lineTo(past.first().x, bottom)
                        close()
                    }
                    drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.22f), color.copy(alpha = 0f)), top, bottom))
                    drawGlowPath(path(past), color, 2.4.dp.toPx())
                }
                past.lastOrNull()?.let { at ->
                    drawRect(
                        Brush.verticalGradient(listOf(color.copy(alpha = 0.7f), color.copy(alpha = 0f)), at.y, bottom),
                        Offset(at.x - 0.6.dp.toPx(), at.y),
                        Size(1.2.dp.toPx(), (bottom - at.y).coerceAtLeast(0f)),
                    )
                    drawHalo(at, color, 6.dp.toPx() * 2)
                    drawCircle(Color.White.copy(alpha = 0.9f), 7.6.dp.toPx(), at)
                    drawCircle(color, 6.dp.toPx(), at)
                }
            }
        }
        hourAxis(measurer, style, ::x, size.height - 16.dp.toPx())
    }
}

/**
 * Штрихи по часам суток (4 dp, круглые концы) цветом ступени, у всех полная яркость, как в легенде (вариант 2, Дима
 * 21.11): прошедшие часы сплошные, прогноз контуром того же цвета, выбранный час вдвое шире. Над графиком строка
 * выбранного часа («17:00 · 21 · хорошо»): нажми на столбик или проведи пальцем, по умолчанию выбран текущий час (у
 * другого дня самый сильный). Ниже строка самого сильного часа с квадратиком его цвета или [noneText], если его нет.
 * [scaleMax] наименьший верх шкалы, чтобы слабые значения не выглядели большими; [describe] значение часа со словом
 * ступени и единицей; [brief] то же коротко для строки самого сильного часа; [extremeLabel] «Худший час», «Максимум».
 */
@Composable
internal fun HourBars(
    values: List<Double?>,
    nowIndex: Int?,
    colorOf: (Double) -> Color,
    describe: (value: Double, hour: Int) -> String,
    brief: (Double) -> String,
    extremeLabel: String,
    scaleMax: Double,
    modifier: Modifier = Modifier,
    noneText: String? = null,
) {
    val palette = LocalPogodaPalette.current
    val measurer = rememberTextMeasurer()
    val label = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, color = palette.ink2)
    val peak = values.indices.filter { values[it] != null && values[it]!! > 0 }.maxByOrNull { values[it]!! }
    var selected by remember(values, nowIndex) { mutableIntStateOf(nowIndex ?: peak ?: HOURS / 2) }
    val chosen = values.getOrNull(selected)
    val noData = stringResource(R.string.air_no_data)
    Column(modifier.fillMaxWidth()) {
        val hour: @Composable () -> Unit = {
            Text(hourClockText(selected), style = pogodaText(12f, 600, color = palette.ink2, tabular = true), maxLines = 1)
        }
        val value = chosen?.let { describe(it, selected) } ?: stringResource(R.string.air_no_data)
        val valueStyle = pogodaText(14f, 700, tabular = true)
        // При крупном шрифте значение со словом ступени получает всю ширину: рядом с часом «экстремальный» рвалось.
        if (largeFont()) {
            hour()
            FitText(value.breakableAtHyphens(), valueStyle, Modifier.fillMaxWidth())
        } else {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                hour()
                FitText(value.breakableAtHyphens(), valueStyle, Modifier.weight(1f))
            }
        }
        val best = peak?.let { values[it] }
        if (peak != null && best != null) {
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(9.dp).background(colorOf(best), PeakMark).border(1.dp, palette.dataEdge(colorOf(best)), PeakMark))
                Text(
                    stringResource(R.string.pg_peak_line, extremeLabel, brief(best), stringResource(R.string.metric_at, hourClockText(peak))),
                    style = pogodaText(11.5f, 500, color = palette.ink2, tabular = true),
                )
            }
        } else if (noneText != null) {
            Text(noneText, style = pogodaText(11.5f, 500, color = palette.ink2), modifier = Modifier.padding(top = 4.dp))
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(104.dp)
                .padding(top = 8.dp)
                // Чтение с экрана: слайдер по часам (смахивание вверх и вниз меняет час), значение читается как строка над графиком.
                .semantics {
                    contentDescription = "${hourClockText(selected)}, ${chosen?.let { describe(it, selected) } ?: noData}"
                    progressBarRangeInfo = ProgressBarRangeInfo(selected.toFloat(), 0f..(HOURS - 1).toFloat(), HOURS - 2)
                    setProgress { target ->
                        selected = target.roundToInt().coerceIn(0, HOURS - 1)
                        true
                    }
                }
                .pointerInput(Unit) { detectTapGestures { selected = hourAt(it.x, size.width.toFloat()) } }
                .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> selected = hourAt(change.position.x, size.width.toFloat()) } },
        ) {
            val style = label.copy(fontSize = 11.dp.toSp())
            val top = 4.dp.toPx()
            val bottom = size.height - 24.dp.toPx()
            fun x(fraction: Float) = 8.dp.toPx() + (size.width - 16.dp.toPx()) * fraction
            val max = maxOf(scaleMax, values.filterNotNull().maxOrNull() ?: 0.0)
            val line = 1.5.dp.toPx()
            values.forEachIndexed { i, v ->
                val cx = x(i / HOURS.toFloat())
                val value = v ?: 0.0
                val half = (if (i == selected) 4.dp else 2.dp).toPx()
                if (value <= 0) {
                    drawRoundRect(palette.ink.copy(alpha = 0.22f), Offset(cx - half, bottom - 2.dp.toPx()), Size(2 * half, 2.dp.toPx()), CornerRadius(1.dp.toPx()))
                    return@forEachIndexed
                }
                val h = maxOf(4.dp.toPx(), (value / max * (bottom - top)).toFloat())
                val color = colorOf(value)
                val edge = palette.dataEdge(color)
                if (nowIndex != null && i > nowIndex) {
                    // Прогноз: контур того же цвета внутри размеров столбика.
                    drawRoundRect(
                        color,
                        Offset(cx - half + line / 2, bottom - h + line / 2),
                        Size(2 * half - line, (h - line).coerceAtLeast(line)),
                        CornerRadius(half - line / 2),
                        style = Stroke(line),
                    )
                } else {
                    drawRoundRect(color, Offset(cx - half, bottom - h), Size(2 * half, h), CornerRadius(half))
                }
                // Тонкий тёмный контур снаружи: жёлтый и салатовый на дневном стекле без него не видны.
                if (edge != Color.Transparent) {
                    val thin = 0.8.dp.toPx()
                    drawRoundRect(
                        edge,
                        Offset(cx - half - thin / 2, bottom - h - thin / 2),
                        Size(2 * half + thin, h + thin),
                        CornerRadius(half + thin / 2),
                        style = Stroke(thin),
                    )
                }
            }
            hourAxis(measurer, style, ::x, size.height - 16.dp.toPx())
        }
    }
}

/** Час суток под точкой касания [x] на холсте шириной [width] (поля по 8 dp). */
private fun androidx.compose.ui.unit.Density.hourAt(x: Float, width: Float): Int {
    val inner = width - 16.dp.toPx()
    return ((x - 8.dp.toPx()) / inner * HOURS).roundToInt().coerceIn(0, HOURS - 1)
}

/** Образцы легенды, как у карт. */
internal enum class Mark { Line, Dots, Square, Tick, Outline, Band, Arrow }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MapLegend(items: List<Triple<Mark, Color, String>>, modifier: Modifier = Modifier) {
    val palette = LocalPogodaPalette.current
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEach { (mark, color, text) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Canvas(Modifier.size(width = if (mark == Mark.Square || mark == Mark.Tick || mark == Mark.Outline) 9.dp else if (mark == Mark.Arrow) 12.dp else 16.dp, height = 10.dp)) {
                    val y = size.height / 2
                    val edge = palette.dataEdge(color)
                    when (mark) {
                        Mark.Line -> {
                            if (edge != Color.Transparent) drawLine(edge, Offset(0f, y), Offset(size.width, y), 5.dp.toPx(), StrokeCap.Round)
                            drawLine(color, Offset(0f, y), Offset(size.width, y), 3.dp.toPx(), StrokeCap.Round)
                        }
                        Mark.Dots -> drawLine(color, Offset(1.dp.toPx(), y), Offset(size.width, y), 2.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(0.1f, 4.dp.toPx())))
                        Mark.Square -> {
                            val at = Offset(0f, (size.height - size.width) / 2)
                            drawRoundRect(color, at, Size(size.width, size.width), CornerRadius(3.dp.toPx()))
                            if (edge != Color.Transparent) {
                                drawRoundRect(edge, at, Size(size.width, size.width), CornerRadius(3.dp.toPx()), style = Stroke(1.dp.toPx()))
                            }
                        }
                        Mark.Tick -> drawLine(color, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 2.dp.toPx(), StrokeCap.Round)
                        Mark.Outline -> drawRoundRect(
                            color,
                            Offset(0.75.dp.toPx(), (size.height - size.width) / 2 + 0.75.dp.toPx()),
                            Size(size.width - 1.5.dp.toPx(), size.width - 1.5.dp.toPx()),
                            CornerRadius(2.5.dp.toPx()),
                            style = Stroke(1.5.dp.toPx()),
                        )
                        Mark.Band -> drawRoundRect(color.copy(alpha = BAND_FILL * 2), Offset(0f, 1.dp.toPx()), Size(size.width, size.height - 2.dp.toPx()), CornerRadius(2.dp.toPx()))
                        Mark.Arrow -> drawWindArrow(225, color, size.height + 2.dp.toPx())
                    }
                }
                Text(text, style = pogodaText(11f, 600, color = palette.ink2), maxLines = 1)
            }
        }
    }
}

/**
 * Карточка графика: заголовок, легенда, сам график. Единицы в углу нет (Дима 22.11: «опять где-то в углу»): она стоит
 * рядом со значением в строке выбранного часа и у подписей сетки.
 */
@Composable
internal fun ChartCard(title: String, legend: List<Triple<Mark, Color, String>>, chart: @Composable () -> Unit) {
    Card {
        CardTitle(title)
        if (legend.isNotEmpty()) MapLegend(legend, Modifier.padding(top = 8.dp, bottom = 2.dp))
        chart()
    }
}

/**
 * Неброское пояснение шкал и источников на своей карточке: прямо на небе и холмах мелкий бледный текст не читался
 * (вечером около 1,5 : 1; Дима 22.12.2026).
 */
@Composable
internal fun SourceNote(text: String, modifier: Modifier = Modifier) {
    Card(modifier, padded = false) {
        Text(
            text,
            style = pogodaText(11f, 500, color = LocalPogodaPalette.current.ink2, lineHeight = 1.45f),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

/** Шапка «7 дней»: подписи над своими столбцами (колонка дня 62 dp и зазоры 8 dp, как в строках [io.github.dumahuch.pogodaapp.ui.metric.DaysCard]). */
@Composable
internal fun WeekHeader(
    middle: String,
    right: String,
    extra: String?,
    rightWidth: Dp,
    extraWidth: Dp,
    beforeRight: Dp? = null,
) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val style = pogodaText(11.5f, 600, color = LocalPogodaPalette.current.ink2)
    // Слово последнего столбца не входит рядом с соседним («Вероятность» при двойном шрифте на 320 dp): оно целиком
    // строкой выше, по правому краю над своим столбцом, а соседняя подпись остаётся строкой ниже (26.12.2026).
    val raised = extra?.takeIf { longestWord(listOf(it), style) > maxWidth - rightWidth - 8.dp }
    // Длинная подпись переносится по словам на вторую строку, соседние стоят по нижнему краю (24.12.2026).
    // Без средней подписи (она ушла под строку) столбцы просто прижаты вправо и получают всю ширину шапки.
    val columns: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.Bottom) {
            if (middle.isNotEmpty()) IndentedText(middle, style, weekDayColumn() + 8.dp, Modifier.weight(1f))
            if (beforeRight != null) Spacer(Modifier.width(beforeRight))
            FitText(right, style.copy(textAlign = TextAlign.End), Modifier.width(rightWidth), maxLines = 2)
            if (raised != null) {
                Spacer(Modifier.width(extraWidth))
            } else if (extra != null) {
                FitText(extra, style.copy(textAlign = TextAlign.Center), Modifier.width(extraWidth), maxLines = 2)
            }
        }
    }
    Column(Modifier.fillMaxWidth()) {
        if (raised != null) FitText(raised, style.copy(textAlign = TextAlign.End), Modifier.fillMaxWidth())
        columns()
    }
}

/**
 * Плитка «Подробно» в общем виде: заголовок, ниже содержимое (крупное значение, слово, символ страницы);
 * нажимается целиком и открывает страницу.
 */
@Composable
internal fun PageTile(title: String, onOpen: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = OnGlass(LocalGlass.current) {
    val palette = LocalPogodaPalette.current
    Column(
        modifier
            .glassCard(RoundedCornerShape(24.dp), LocalGlass.current)
            .focusRing(RoundedCornerShape(Radius.Large))
            .clickable(role = Role.Button, onClickLabel = title, onClick = onOpen)
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        FitText(title, pogodaText(12.5f, 700, color = palette.ink2), Modifier.fillMaxWidth(), maxLines = 2)
        content()
    }
}

/** Крупное значение плитки и слово под ним. */
@Composable
internal fun TileValue(value: String, unit: String?, word: String?) {
    BigValue(value, unit)
    TileWord(word)
}

/** Слово под значением плитки («Удовлетворительно», «Очень высокий»). */
@Composable
private fun TileWord(word: String?) {
    word?.let { FitText(it, pogodaText(14f, 600, lineHeight = 1.25f), maxLines = if (largeFont()) 3 else 2) }
}

/** Плитка «Подробно» с крупным значением, словом и символом-полукругом внизу по центру. */
@Composable
internal fun ColumnScope.GaugeTileBody(value: String, unit: String?, word: String?, gauge: @Composable () -> Unit) {
    if (LocalWideTiles.current) {
        // Плитка во всю ширину (одна колонка: узкое окно или крупный шрифт), полукруг справа от числа, слово под ними на всю ширину:
        // рядом с полукругом длинное слово («Удовлетворительно») рвалось посреди слова (стенд 12.12.2026, шрифт 1,8 и 2,0).
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f)) { BigValue(value, unit) }
            gauge()
        }
        TileWord(word)
        return
    }
    TileValue(value, unit, word)
    // Полукруг прижат к низу: соседняя плитка в ряду может быть выше.
    Spacer(Modifier.weight(1f).height(8.dp))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { gauge() }
}

/** Плитки «Подробно» стоят в одну колонку во всю ширину: символ встаёт справа от числа. Задаёт страница «Подробно». */
internal val LocalWideTiles = staticCompositionLocalOf { false }

/** «Нет данных» на плитке. */
@Composable
internal fun NoData() {
    BigValue("–")
    Text(stringResource(R.string.air_no_data), style = pogodaText(12.5f, 500, color = LocalPogodaPalette.current.ink2))
}

/** Подпись с отступом [indent]; когда самое длинное слово в остаток не входит, заходит левее, над пустым местом столбца дней. */
@Composable
private fun IndentedText(text: String, style: TextStyle, indent: Dp, modifier: Modifier) {
    Layout({ Text(text, style = style, maxLines = 2) }, modifier) { measurables, constraints ->
        val words = measurables.first()
        val width = constraints.maxWidth
        val x = minOf(indent.roundToPx(), width - words.minIntrinsicWidth(Constraints.Infinity)).coerceAtLeast(0)
        val placed = words.measure(constraints.copy(minWidth = 0, maxWidth = width - x))
        layout(width, placed.height) { placed.placeRelative(x, 0) }
    }
}
