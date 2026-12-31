package io.github.dumahuch.pogodaapp.ui.pages

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.components.FitText
import io.github.dumahuch.pogodaapp.ui.components.LevelWord
import io.github.dumahuch.pogodaapp.ui.components.LocalGlass
import io.github.dumahuch.pogodaapp.ui.components.OnGlass
import io.github.dumahuch.pogodaapp.ui.components.glassCard
import io.github.dumahuch.pogodaapp.ui.dataEdge
import io.github.dumahuch.pogodaapp.ui.drawHalo
import io.github.dumahuch.pogodaapp.ui.details.BigValue
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.largeFont
import io.github.dumahuch.pogodaapp.ui.metric.longestWord
import io.github.dumahuch.pogodaapp.ui.metric.weekDayColumn
import io.github.dumahuch.pogodaapp.ui.sunmoon.Card

/*
 * Общие части страниц плиток «Подробно» по единому виду (claude/rules-style.md, раздел 0): карточка «Сейчас» с графиком и
 * символом, дуга ступеней (воздух и точка росы; тот же символ на плитке), легенда и неброское пояснение шкал и
 * источников в конце страницы. Графики в [HourLine] и [HourBars].
 */

/** Цвета ступеней УФ (ВОЗ: низкий, умеренный, высокий, очень высокий, экстремальный) в приглушённой гамме приложения. */
internal val UvColors = listOf(Color(0xFF6FCF7A), Color(0xFFF2D04B), Color(0xFFF29A3E), Color(0xFFE8584F), Color(0xFFA77BE8))

/** Цвета ступеней EAQI (EEA: от хорошего до крайне плохого). */
internal val AirColors = listOf(
    Color(0xFF5BC8A8), Color(0xFF9ED25F), Color(0xFFF2D04B), Color(0xFFF29A3E), Color(0xFFE8584F), Color(0xFF9B5BC8),
)

/**
 * Карточка «Сейчас»: заголовок с легендой графика, крупное значение с единицей, главное слово с точкой цвета ступени
 * [wordDot], пояснение, символ справа и ниже в той же карточке график и сведения ([below]). [beside] стоит под
 * пояснением в колонке слева от символа. Число стоит сразу под заголовком на всех страницах.
 */
@Composable
internal fun NowCard(
    title: String,
    value: String,
    unit: String?,
    word: String?,
    note: String?,
    wordDot: Color? = null,
    legend: List<Triple<Mark, Color, String>> = emptyList(),
    symbol: (@Composable () -> Unit)? = null,
    beside: @Composable ColumnScope.() -> Unit = {},
    below: @Composable ColumnScope.() -> Unit = {},
) {
    val palette = LocalPogodaPalette.current
    Card {
        CardHeader(title, legend)
        val head: @Composable () -> Unit = {
            Column {
                Column(Modifier.semantics(mergeDescendants = true) {}) {
                    Row {
                        Text(value, style = TextRole.number(value), modifier = Modifier.alignByBaseline(), maxLines = 1)
                        if (unit != null) {
                            Text(unit.replace(' ', '\u00A0'), style = TextRole.body(), modifier = Modifier.padding(start = 6.dp).alignByBaseline(), maxLines = 1)
                        }
                    }
                    word?.let {
                        if (wordDot != null) LevelWord(it, wordDot, style = TextRole.headline(), maxLines = Int.MAX_VALUE) else FitText(it, style = TextRole.headline())
                    }
                    note?.let { FitText(it, TextRole.body(palette.ink2), Modifier.padding(top = 2.dp)) }
                }
                beside()
            }
        }
        if (symbol != null) {
            SymbolBeside(symbol, Modifier.fillMaxWidth().padding(top = 2.dp), minText = MIN_TEXT_BESIDE) { head() }
        } else {
            Box(Modifier.padding(top = 2.dp)) { head() }
        }
        Column(content = below)
    }
}

/**
 * Текст [text] слева и [symbol] справа, пока самое длинное слово помещается рядом с символом; иначе символ уходит под
 * текст, а тексту достаётся вся ширина («Экстремальный», «tagsüber» на узком окне и при крупном шрифте, 24.12.2026).
 * [minText]: уже этого столбец рядом с символом не делается, иначе длинная фраза встаёт по слову в строку (31.12.2026).
 * У символа с шириной [symbolWidth] под текстом она во всю ширину; с [centered] символ рядом стоит по середине высоты.
 */
@Composable
internal fun SymbolBeside(
    symbol: @Composable () -> Unit,
    modifier: Modifier,
    minText: TextUnit = 0.sp,
    symbolWidth: Dp? = null,
    centered: Boolean = false,
    text: @Composable () -> Unit,
) {
    Layout(listOf(text, { Box { symbol() } }), modifier) { (texts, symbols), constraints ->
        val free = constraints.copy(minWidth = 0, minHeight = 0)
        val width = constraints.maxWidth
        val gap = SymbolGap.roundToPx()
        val fixed = symbolWidth?.roundToPx()?.coerceAtMost(width)
        val natural = if (fixed == null) symbols.first().measure(free) else null
        val taken = fixed ?: natural!!.width
        val room = if (taken == 0) width else width - taken - gap
        val words = texts.first()
        val needed = maxOf(words.minIntrinsicWidth(Constraints.Infinity), if (taken == 0) 0 else minText.roundToPx())
        val beside = needed <= room
        val picture = natural ?: symbols.first().measure(
            Constraints.fixedWidth(if (beside) fixed!! else width),
        )
        val column = words.measure(free.copy(maxWidth = if (beside) room else width))
        val height = if (beside) maxOf(column.height, picture.height) else column.height + gap + picture.height
        layout(width, height) {
            column.placeRelative(0, if (beside && centered) (height - column.height) / 2 else 0)
            val top = if (!beside) column.height + gap else if (centered) (height - picture.height) / 2 else 0
            // Под текстом рисунок по середине ширины, рядом у правого края.
            picture.placeRelative(if (beside) width - picture.width else (width - picture.width) / 2, top)
        }
    }
}

/** Уже этого (в единицах шрифта) столбец слов рядом с рисунком в карточке «Сейчас» не нужен. */
private val MIN_TEXT_BESIDE = 120.sp

private val SymbolGap = 8.dp

/**
 * Полукруг ступеней (воздух и точка росы): дуга переходит из цвета ступени в цвет следующей и светится, метка белым
 * кругом с цветом ступени на доле [fraction]; границы ступеней [bands] в долях шкалы, последняя 1.
 * Тот же символ на плитке «Подробно» и в карточке «Сейчас».
 */
@Composable
internal fun StepGauge(fraction: Float, bands: List<Float>, colors: List<Color>, modifier: Modifier = Modifier, width: Dp = 112.dp) {
    Canvas(modifier.size(width = width, height = width * GAUGE_RATIO)) {
        val stroke = 7.dp.toPx()
        val radius = size.width / 2 - stroke
        val c = Offset(size.width / 2, radius + stroke)
        val brush = Brush.sweepGradient(*gaugeStops(bands, colors).toTypedArray(), center = c)
        val at = { f: Float ->
            val angle = Math.toRadians(180.0 + f * 180.0)
            Offset(c.x + radius * kotlin.math.cos(angle).toFloat(), c.y + radius * kotlin.math.sin(angle).toFloat())
        }
        GaugeGlow.forEach { (growth, alpha) ->
            drawArc(brush, 180f, 180f, false, Offset(c.x - radius, c.y - radius), Size(2 * radius, 2 * radius), alpha, Stroke(stroke * growth, cap = StrokeCap.Round))
        }
        drawArc(brush, 180f, 180f, false, Offset(c.x - radius, c.y - radius), Size(2 * radius, 2 * radius), 1f, Stroke(stroke, cap = StrokeCap.Round))
        val f = fraction.coerceIn(0f, 1f)
        val band = bands.indexOfFirst { f <= it }.let { if (it < 0) bands.lastIndex else it }
        drawCircle(Color.White, 7.dp.toPx(), at(f))
        drawCircle(colors[band.coerceAtMost(colors.lastIndex)], 4.5.dp.toPx(), at(f))
    }
}

/** Высота полукруга от ширины: дуга и половина толщины метки. */
private const val GAUGE_RATIO = 0.62f

/** Ореол дуги: во сколько раз шире и с какой прозрачностью. */
private val GaugeGlow = listOf(2.4f to 0.08f, 1.6f to 0.16f)

/**
 * Опорные точки дуги на круговом переходе: дуга занимает вторую половину круга (от 9 до 3 часов), цвет ступени стоит в
 * её середине. До 0,25 последний цвет, после первый: круглые концы дуги выходят за её края на свою сторону.
 */
internal fun gaugeStops(bands: List<Float>, colors: List<Color>): List<Pair<Float, Color>> {
    var from = 0f
    val middles = bands.mapIndexed { i, to ->
        val middle = (from + to) / 2
        from = to
        0.5f + 0.5f * middle to colors[i.coerceAtMost(colors.lastIndex)]
    }
    val first = middles.first().second
    val last = middles.last().second
    return listOf(0f to last, 0.25f to last, 0.25f to first) + middles + listOf(1f to last)
}

/** Образцы легенды: линия, точки прогноза, черта нормы, контур прогноза, полоса порывов, точка ступени. */
internal enum class Mark { Line, Dots, Tick, Outline, Band, Dot }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MapLegend(items: List<Triple<Mark, Color, String>>, modifier: Modifier = Modifier) {
    val palette = LocalPogodaPalette.current
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEach { (mark, color, text) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                LegendMark(mark, color)
                Text(text, style = TextRole.caption(palette.ink2), maxLines = 1)
            }
        }
    }
}

@Composable
private fun LegendMark(mark: Mark, color: Color) {
    val palette = LocalPogodaPalette.current
    val width = when (mark) {
        Mark.Tick, Mark.Dot -> 9.dp
        Mark.Line, Mark.Dots, Mark.Band, Mark.Outline -> 16.dp
    }
    Canvas(Modifier.size(width = width, height = 10.dp)) {
        val y = size.height / 2
        val edge = palette.dataEdge(color)
        when (mark) {
            Mark.Line -> {
                if (edge != Color.Transparent) drawLine(edge, Offset(0f, y), Offset(size.width, y), 5.dp.toPx(), StrokeCap.Round)
                drawLine(color, Offset(0f, y), Offset(size.width, y), 3.dp.toPx(), StrokeCap.Round)
            }
            Mark.Dots -> drawLine(color, Offset(1.dp.toPx(), y), Offset(size.width, y), 2.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(0.1f, 4.dp.toPx())))
            Mark.Tick -> drawLine(color, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 2.dp.toPx(), StrokeCap.Round)
            // Лежачий прямоугольник: стоячий скруглённый контур читался как цифра 0 (замечание Димы 31.12.2026).
            Mark.Outline -> drawRoundRect(
                color,
                Offset(0.75.dp.toPx(), 1.5.dp.toPx()),
                Size(size.width - 1.5.dp.toPx(), size.height - 3.dp.toPx()),
                CornerRadius(2.dp.toPx()),
                style = Stroke(1.5.dp.toPx()),
            )
            Mark.Band -> drawRoundRect(color.copy(alpha = BAND_FILL * 2), Offset(0f, 1.dp.toPx()), Size(size.width, size.height - 2.dp.toPx()), CornerRadius(2.dp.toPx()))
            Mark.Dot -> {
                drawHalo(center, color, size.width)
                drawCircle(color, size.width / 2 - 0.5.dp.toPx(), center)
                if (edge != Color.Transparent) drawCircle(edge, size.width / 2 - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
            }
        }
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
            style = TextRole.caption(LocalPogodaPalette.current.ink2),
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
    val style = TextRole.captionStrong(LocalPogodaPalette.current.ink2)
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
        FitText(title, TextRole.cardTitle(palette.ink2), Modifier.fillMaxWidth(), maxLines = 2)
        content()
    }
}

/** Крупное значение плитки и слово под ним: у слова ступени точка её цвета [dot]. */
@Composable
internal fun TileValue(value: String, unit: String?, word: String?, dot: Color? = null) {
    BigValue(value, unit)
    TileWord(word, dot)
}

/** Слово под значением плитки («Удовлетворительно», «Очень высокий»). */
@Composable
private fun TileWord(word: String?, dot: Color?) {
    val lines = if (largeFont()) 3 else 2
    word?.let { if (dot != null) LevelWord(it, dot, maxLines = lines) else FitText(it, TextRole.strong(), maxLines = lines) }
}

/**
 * Плитка «Подробно»: крупное значение, слово, пояснение [note] и тот же рисунок, что на странице, только проще. Рисунок
 * прижат к низу: соседняя плитка в ряду может быть выше. Маленький рисунок ([beside], полукруг) на плитке во всю ширину
 * (одна колонка: узкое окно или крупный шрифт) встаёт справа от числа, слово тогда под ними на всю ширину: рядом с
 * полукругом длинное слово («Удовлетворительно») рвалось посреди слова (стенд 12.12.2026, шрифт 1,8 и 2,0).
 */
@Composable
internal fun ColumnScope.PictureTileBody(
    value: String,
    unit: String?,
    word: String?,
    dot: Color?,
    note: String? = null,
    beside: Boolean = false,
    picture: @Composable () -> Unit,
) {
    val palette = LocalPogodaPalette.current
    val noteText: @Composable () -> Unit = { note?.let { Text(it, style = TextRole.caption(palette.ink2)) } }
    if (beside && LocalWideTiles.current) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f)) { BigValue(value, unit) }
            picture()
        }
        TileWord(word, dot)
        noteText()
        return
    }
    TileValue(value, unit, word, dot)
    noteText()
    Spacer(Modifier.weight(1f).height(8.dp))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { picture() }
}

/** Плитки «Подробно» стоят в одну колонку во всю ширину: символ встаёт справа от числа. Задаёт страница «Подробно». */
internal val LocalWideTiles = staticCompositionLocalOf { false }

/** «Нет данных» на плитке. */
@Composable
internal fun NoData() {
    BigValue("–")
    Text(stringResource(R.string.air_no_data), style = TextRole.caption(LocalPogodaPalette.current.ink2))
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
