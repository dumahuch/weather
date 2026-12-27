package io.github.dumahuch.pogodaapp.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.PogodaPalette
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.surfaceSelected
import io.github.dumahuch.pogodaapp.ui.surfaceSelectedLine

/*
 * Строки списка внутри карточки (Дима 26.12.2026, claude/rules-style.md, раздел 0): строки разделяет тонкая линия,
 * подложка только у выбранной. Подложка выходит за поле карточки на [RowOverhang] с обеих сторон, поэтому текст всех
 * строк стоит на одной оси.
 */

/** Насколько подложка выбранной строки шире её текста с каждой стороны. */
internal val RowOverhang = 8.dp

internal val RowShape = RoundedCornerShape(Radius.Medium)

/** Подложка строки: видна только у выбранной; форма нужна и остальным, по ней идёт отклик на нажатие. */
internal fun Modifier.listRow(selected: Boolean, palette: PogodaPalette): Modifier =
    if (selected) {
        clip(RowShape).background(palette.surfaceSelected()).border(1.dp, palette.surfaceSelectedLine(), RowShape)
    } else {
        clip(RowShape)
    }

/** Линия между строками. Без [shown] место под неё остаётся: строки не сдвигаются, когда выбирают другую. */
@Composable
internal fun RowLine(modifier: Modifier = Modifier, shown: Boolean = true) {
    val line = if (shown) LocalPogodaPalette.current.ink.copy(alpha = LINE_ALPHA) else Color.Transparent
    Box(modifier.fillMaxWidth().height(1.dp).background(line))
}

/** Нужна ли линия под строкой [index]: у выбранной строки [selected] соседних линий нет, её отделяет подложка. */
internal fun lineBelow(index: Int, selected: Int): Boolean = index != selected && index + 1 != selected

private const val LINE_ALPHA = 0.20f
