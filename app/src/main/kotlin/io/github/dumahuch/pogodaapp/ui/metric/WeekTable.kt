package io.github.dumahuch.pogodaapp.ui.metric

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.components.LocalGlass
import io.github.dumahuch.pogodaapp.ui.components.OnGlass
import io.github.dumahuch.pogodaapp.ui.components.glassCard
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.forecast.dayName
import io.github.dumahuch.pogodaapp.ui.forecast.shortDate
import io.github.dumahuch.pogodaapp.ui.pogodaText
import io.github.dumahuch.pogodaapp.ui.sunmoon.CardTitle
import io.github.dumahuch.pogodaapp.ui.surfaceNested
import io.github.dumahuch.pogodaapp.ui.surfaceSelected
import io.github.dumahuch.pogodaapp.ui.surfaceSelectedLine
import java.time.LocalDate

/*
 * Список «7 дней» страниц подробностей. Ширины столбцов считаются по самим значениям и словам подписей, а не задаются
 * числом: при крупном шрифте и на узком окне от «100 %» оставалось «100», а плашка и слово тренда сжимались до букв.
 * Когда середине строки не хватает места, она встаёт под днём и числами во всю ширину; когда и числам тесно рядом с
 * днём (крупный шрифт на узком окне), они тоже уходят своей строкой (26.12.2026).
 */

/** Ширина самого широкого из текстов в одну строку. */
@Composable
internal fun widestText(texts: List<String>, style: TextStyle): Dp {
    val measurer = rememberTextMeasurer()
    val px = texts.maxOfOrNull { measurer.measure(it, style).size.width } ?: 0
    return with(LocalDensity.current) { px.toDp() }
}

/** Ширина самого длинного слова: уже неё текст рвётся посередине слова. Неразрывный пробел слова не делит. */
@Composable
internal fun longestWord(texts: List<String>, style: TextStyle): Dp = widestText(texts.flatMap { it.split(' ') }, style)

/** Ширина столбца чисел: самое широкое значение, самое длинное слово подписи столбца, не уже [min]. */
@Composable
internal fun columnWidth(values: List<String>, style: TextStyle, head: String, min: Dp): Dp =
    maxOf(min, widestText(values, style), longestWord(listOf(head), weekHeadStyle()))

/** Подписи над столбцами списка. */
@Composable
internal fun weekHeadStyle(): TextStyle = pogodaText(11.5f, 600, color = LocalPogodaPalette.current.ink2)

/** Ширина середины строки под плашку ступени: самое длинное слово и поля плашки. */
@Composable
internal fun pillWidth(words: List<String>): Dp = longestWord(words, pogodaText(14f, 600)) + PILL_SIDES

private val PILL_SIDES = 18.dp

/**
 * Заголовок, шапка столбцов, строки с днём и датой слева. [middle] своя у каждой страницы и занимает остаток ширины, не
 * уже [middleMin]; [end] столбцы чисел справа общей шириной [endWidth]. Когда середине тесно, она идёт строкой ниже, и
 * шапка ([legend] с признаком true) свою среднюю подпись не показывает.
 * Каждая строка отдельная плашка, как плитки (Дима 22.11: нажимаемое должно выглядеть нажимаемым, без надписи «нажми»):
 * выбранная светлее, нажатие показывает этот день выше.
 */
@Composable
internal fun DaysCard(
    dates: List<LocalDate>,
    today: LocalDate,
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    middleMin: Dp,
    endWidth: Dp,
    legend: @Composable (below: Boolean) -> Unit,
    middle: @Composable (index: Int, modifier: Modifier) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    end: @Composable RowScope.(index: Int) -> Unit,
) = OnGlass(LocalGlass.current) {
    val palette = LocalPogodaPalette.current
    val locale = LocalLocale.current.platformLocale
    val dayNames = stringArrayResource(R.array.days_short).toList()
    val todayName = stringResource(R.string.today)
    val dayColumn = weekDayColumn()
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .glassCard(CardShape, LocalGlass.current)
            .padding(start = 8.dp, top = 16.dp, end = 8.dp, bottom = 8.dp),
    ) {
        val below = dayColumn + middleMin + endWidth + CELL_GAP * 4 > maxWidth
        val apart = dayColumn + endWidth + CELL_GAP * 4 > maxWidth
        Column(Modifier.fillMaxWidth()) {
            CardTitle(title ?: stringResource(R.string.forecast_7_days), Modifier.padding(horizontal = 8.dp))
            Box(Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 4.dp)) { legend(below) }
            Column(verticalArrangement = Arrangement.spacedBy(ROW_GAP)) {
                dates.forEachIndexed { index, date ->
                    val isSelected = date == selected
                    val shape = RoundedCornerShape(Radius.Medium)
                    val row = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(shape)
                        .background(if (isSelected) palette.surfaceSelected() else palette.surfaceNested())
                        .then(if (isSelected) Modifier.border(1.dp, palette.surfaceSelectedLine(), shape) else Modifier)
                        .focusRing(shape)
                        .clickable(role = Role.Button) { onSelect(date) }
                        .semantics(mergeDescendants = true) { this.selected = isSelected }
                        .padding(horizontal = CELL_GAP)
                    val day: @Composable () -> Unit = {
                        Column(Modifier.width(dayColumn)) {
                            Text(
                                if (date == today) todayName else dayName(date, dayNames),
                                style = pogodaText(15f, 700, lineHeight = 1.15f),
                                maxLines = 1,
                                softWrap = false,
                            )
                            Text(shortDate(date, locale), style = pogodaText(11f, 500, color = palette.ink2, lineHeight = 1.15f), maxLines = 1)
                        }
                    }
                    if (below) {
                        Column(row.padding(vertical = CELL_GAP)) {
                            if (apart) day()
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CELL_GAP, Alignment.End)) {
                                if (!apart) {
                                    day()
                                    Spacer(Modifier.weight(1f))
                                }
                                end(index)
                            }
                            middle(index, Modifier.fillMaxWidth().padding(top = 4.dp))
                        }
                    } else {
                        Row(row, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CELL_GAP)) {
                            day()
                            middle(index, Modifier.weight(1f))
                            end(index)
                        }
                    }
                }
            }
        }
    }
}

/** Плашки строк дней: зазор; заливка S2, у выбранной S3 с кромкой. */
private val ROW_GAP = 8.dp

/** Зазор между столбцами строки и её боковое поле. */
private val CELL_GAP = 8.dp

private val DayColumnWidth = 62.dp

/** Ширина столбца дня в списках «7 дней»: не уже 62 dp и по самому слову «Сегодня» (при крупном шрифте оно шире). */
@Composable
internal fun weekDayColumn(): Dp = maxOf(DayColumnWidth, widestText(listOf(stringResource(R.string.today)), pogodaText(15f, 700)))

/** Колонка значения строки дня: крупное значение и мелкая подпись под ним; подпись при тесноте в две строки. */
@Composable
internal fun DayValue(value: String, note: String?, width: Dp, modifier: Modifier = Modifier) {
    val palette = LocalPogodaPalette.current
    Column(modifier.width(width), horizontalAlignment = Alignment.End) {
        Text(value, style = pogodaText(15f, 700, tabular = true), maxLines = 1)
        note?.let { Text(it, style = pogodaText(11f, 500, color = palette.ink2, tabular = true), textAlign = TextAlign.End) }
    }
}

internal val DayValueWidth = 78.dp
