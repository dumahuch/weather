package io.github.dumahuch.pogodaapp.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** Высота полосы, на которой карточки гаснут у края прокрутки. */
private val FadeHeight = 24.dp

/**
 * Прокручиваемая страница мягко гаснет у верхнего края (под строкой состояния), а с [bottom] и у нижнего, вместо того
 * чтобы карточки обрезались прямой линией. Полоса растёт вместе с прокруткой: у страницы в самом начале её нет. Ставить
 * перед `verticalScroll`. Отдельная картинка нужна только на саму полосу, а не на весь экран.
 *
 * [under]: высота системных кнопок в пикселях ([systemButtonsHeight]), под которые заходит страница. Под ними содержимое
 * не рисуется и гаснет над ними, иначе текст читается сквозь кнопки (S25 Ultra, 24.12.2026).
 */
internal fun Modifier.scrollEdgeFade(scroll: ScrollState, bottom: Boolean = false, under: Int = 0): Modifier = drawWithContent {
    val full = FadeHeight.toPx()
    val above = scroll.value.toFloat().coerceIn(0f, full)
    val below = if (bottom || under > 0) (scroll.maxValue - scroll.value).toFloat().coerceIn(0f, full) else 0f
    if (above <= 0f && below <= 0f && under <= 0) {
        drawContent()
        return@drawWithContent
    }
    val end = size.height - under
    clipRect(top = above, bottom = end - below) { this@drawWithContent.drawContent() }
    if (above > 0f) drawFadedStrip(0f, above, fromTop = true)
    if (below > 0f) drawFadedStrip(end - below, end, fromTop = false)
}

/** Высота системных кнопок «назад, домой, обзор» внизу окна в пикселях; при управлении жестами ноль. */
@Composable
internal fun systemButtonsHeight(): Int = WindowInsets.tappableElement.getBottom(LocalDensity.current)

/** Содержимое между [top] и [bottom], прозрачное у внешнего края и непрозрачное у внутреннего. */
private fun ContentDrawScope.drawFadedStrip(top: Float, bottom: Float, fromTop: Boolean) {
    val colors = if (fromTop) listOf(Color.Transparent, Color.Black) else listOf(Color.Black, Color.Transparent)
    clipRect(top = top, bottom = bottom) {
        drawIntoCanvas { it.saveLayer(Rect(0f, top, size.width, bottom), Paint()) }
        this@drawFadedStrip.drawContent()
        drawRect(
            brush = Brush.verticalGradient(colors, startY = top, endY = bottom),
            topLeft = Offset(0f, top),
            size = Size(size.width, bottom - top),
            blendMode = BlendMode.DstIn,
        )
        drawIntoCanvas { it.restore() }
    }
}
