package io.github.dumahuch.pogodaapp.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.unit.dp

/** Прозрачность недоступного элемента (claude/design-system-details.md, раздел 6: «недоступно» 50 %; у строк настроек 45 %). */
internal const val DISABLED_ALPHA = 0.45f

/** Прозрачность кольца фокуса: ink 60 %. */
private const val FOCUS_RING_ALPHA = 0.6f

/** Толщина кольца фокуса, dp. */
private const val FOCUS_RING_DP = 2

/**
 * Кольцо фокуса 2 dp цветом ink 60 % по контуру [shape]: видно при управлении клавиатурой, кнопками или внешним
 * устройством. Касанием кольцо не появляется (нажимаемое не получает фокус от пальца). Ставится ДО `clickable`,
 * `selectable` или `toggleable`: оно следит за фокусом того, что стоит после него в цепочке.
 */
internal fun Modifier.focusRing(shape: Shape): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val ink = LocalPogodaPalette.current.ink
    Modifier
        .onFocusChanged { focused = it.hasFocus }
        .drawWithContent {
            drawContent()
            if (focused) {
                val width = FOCUS_RING_DP.dp.toPx()
                inset(width / 2) {
                    drawOutline(shape.createOutline(size, layoutDirection, this), ink.copy(alpha = FOCUS_RING_ALPHA), style = Stroke(width))
                }
            }
        }
}

/** Цвет недоступного: тот же, но прозрачнее. Бледнеют цвета, а не весь элемент: отдельный слой на строке давал серые полосы при прокрутке. */
internal fun dimmed(color: Color, enabled: Boolean): Color = if (enabled) color else color.copy(alpha = color.alpha * DISABLED_ALPHA)
