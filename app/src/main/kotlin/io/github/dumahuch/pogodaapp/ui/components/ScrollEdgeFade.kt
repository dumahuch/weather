package io.github.dumahuch.pogodaapp.ui.components

import androidx.compose.foundation.ScrollState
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
import androidx.compose.ui.unit.dp

/** Высота полосы, на которой карточки гаснут у края прокрутки. */
private val FadeHeight = 24.dp

/**
 * Прокручиваемая страница мягко гаснет у верхнего края (под строкой состояния), а с [bottom] и у нижнего, вместо того
 * чтобы карточки обрезались прямой линией. Полоса растёт вместе с прокруткой: у страницы в самом начале её нет. Ставить
 * перед `verticalScroll`. Отдельная картинка нужна только на саму полосу, а не на весь экран.
 */
internal fun Modifier.scrollEdgeFade(scroll: ScrollState, bottom: Boolean = false): Modifier = drawWithContent {
    val full = FadeHeight.toPx()
    val above = scroll.value.toFloat().coerceIn(0f, full)
    val below = if (bottom) (scroll.maxValue - scroll.value).toFloat().coerceIn(0f, full) else 0f
    if ((above <= 0f && below <= 0f) || !io.github.dumahuch.pogodaapp.ui.sky.GpuStress.fade) {
        drawContent()
        return@drawWithContent
    }
    clipRect(top = above, bottom = size.height - below) { this@drawWithContent.drawContent() }
    if (above > 0f) drawFadedStrip(0f, above, fromTop = true)
    if (below > 0f) drawFadedStrip(size.height - below, size.height, fromTop = false)
}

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
