package io.github.dumahuch.pogodaapp.ui.metric

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.components.FitText
import io.github.dumahuch.pogodaapp.ui.components.LevelWord
import io.github.dumahuch.pogodaapp.ui.components.RowOverhang
import io.github.dumahuch.pogodaapp.ui.components.RowShape
import io.github.dumahuch.pogodaapp.ui.components.listRow
import io.github.dumahuch.pogodaapp.ui.dataEdge
import io.github.dumahuch.pogodaapp.ui.drawGlowBar
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.forecast.dayName
import io.github.dumahuch.pogodaapp.ui.forecast.shortDate
import io.github.dumahuch.pogodaapp.ui.sunmoon.Card
import io.github.dumahuch.pogodaapp.ui.sunmoon.CardTitle
import java.time.LocalDate

/** Столбик дня в сводке недели: число над столбиком и его высота в долях самой большой. */
internal class DayLevel(val value: String, val share: Float)

/**
 * Неделя на одной ступени (макет «Единый вид», доска 7): вместо семи одинаковых строк один вывод и столбики дней.
 * Нажатие на столбик показывает этот день выше, как строка списка. Когда семь столбиков не помещаются с датами (узкое
 * окно, крупный шрифт), остаётся обычный список [rows].
 */
@Composable
internal fun WeekLevelCard(
    title: String,
    word: String,
    wordDot: Color,
    note: String,
    dates: List<LocalDate>,
    bars: List<DayLevel>,
    colors: Pair<Color, Color>,
    today: LocalDate,
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    rows: @Composable () -> Unit,
) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val palette = LocalPogodaPalette.current
    val locale = LocalLocale.current.platformLocale
    val dayNames = stringArrayResource(R.array.days_short).toList()
    val labels = dates.map { dayName(it, dayNames) to shortDate(it, locale) }
    val widest = widestText(labels.flatMap { listOf(it.first, it.second) } + bars.map { it.value }, TextRole.captionStrong())
    val column = (maxWidth - RowOverhang * 2) / dates.size
    if (widest + COLUMN_GAP > column) {
        rows()
        return@BoxWithConstraints
    }
    Card(padded = false) {
        Column(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp)) {
            CardTitle(title)
            LevelWord(word, wordDot, Modifier.padding(top = 8.dp), style = TextRole.headline())
            Text(note, style = TextRole.body(palette.ink2), modifier = Modifier.padding(top = 2.dp))
        }
        // Столбики выходят за поле карточки, как подложка строки списка: семи дням хватает ширины и на 360 dp.
        Row(Modifier.fillMaxWidth().padding(start = RowOverhang, top = 12.dp, end = RowOverhang, bottom = 12.dp), verticalAlignment = Alignment.Bottom) {
            dates.forEachIndexed { i, date ->
                val isSelected = date == selected
                Column(
                    Modifier
                        .weight(1f)
                        .listRow(isSelected, palette)
                        .focusRing(RowShape)
                        .clickable(role = Role.Button) { onSelect(date) }
                        .semantics(mergeDescendants = true) { this.selected = isSelected }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val bar = bars[i]
                    Text(bar.value, style = TextRole.captionStrong(), maxLines = 1, softWrap = false)
                    LevelBar(bar.share, colors, Modifier.fillMaxWidth().height(BAR_HEIGHT).padding(vertical = 2.dp))
                    val name = if (date == today) stringResource(R.string.today) else labels[i].first
                    // «Сегодня» длиннее соседей: в столбике стоит день недели, выделение и так показывает выбранный.
                    FitText(
                        if (widestText(listOf(name), TextRole.captionStrong()) <= column) name else labels[i].first,
                        TextRole.captionStrong().copy(textAlign = TextAlign.Center),
                        maxLines = 1,
                    )
                    FitText(labels[i].second, TextRole.caption(palette.ink2).copy(textAlign = TextAlign.Center), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun LevelBar(share: Float, colors: Pair<Color, Color>, modifier: Modifier) {
    val edge = LocalPogodaPalette.current.dataEdge(colors.second)
    Canvas(modifier) {
        val width = minOf(size.width * 0.55f, 16.dp.toPx())
        val height = maxOf(6.dp.toPx(), size.height * share.coerceIn(0f, 1f))
        val at = Offset((size.width - width) / 2, size.height - height)
        val brush = Brush.verticalGradient(listOf(lerp(colors.first, Color.White, 0.15f), colors.second), startY = at.y, endY = size.height)
        drawGlowBar(brush, colors.first, edge, at, Size(width, height))
    }
}

private val BAR_HEIGHT = 48.dp

/** Наименьший просвет между подписями соседних столбиков: уже них список строк. */
private val COLUMN_GAP = 6.dp
