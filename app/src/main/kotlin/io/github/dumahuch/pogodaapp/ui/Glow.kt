package io.github.dumahuch.pogodaapp.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/*
 * Свет цветных элементов (claude/rules-style.md, раздел 0; макет, доска 21): вокруг закрашенного мягкий ореол его же
 * цвета. Одно место для линий, полос и меток, чтобы свечение у всех было одинаковым.
 */

/** Мазки свечения под линией: во сколько раз шире линии и с какой прозрачностью. */
private val LineGlow = listOf(5f to 0.07f, 3.4f to 0.12f, 2.2f to 0.22f)

/** Ореол полосы: насколько он шире её с каждой стороны (dp) и с какой прозрачностью. */
private val BarGlow = listOf(4.6f to 0.08f, 2.8f to 0.12f, 1.3f to 0.20f)

/** Тёмный контур под линией на светлом стекле: насколько он шире линии (dp) и прозрачность. */
private const val EDGE_DP = 1f
private const val EDGE_ALPHA = 0.6f

/** Светящаяся линия: мягкие широкие мазки под ней и сама линия поверх. */
internal fun DrawScope.drawGlowPath(path: Path, color: Color, width: Float) = drawGlowPath(path, Brush.horizontalGradient(listOf(color, color)), width)

/**
 * То же, но кисть (например, градиент вдоль пути): мазки свечения и линия берут цвет из неё. [edge]: тёмный контур под
 * линией; на светлом стекле без него светлый конец перехода теряется, на тёмном он прозрачный.
 */
internal fun DrawScope.drawGlowPath(path: Path, brush: Brush, width: Float, edge: Color = Color.Transparent) {
    LineGlow.forEach { (scale, alpha) ->
        drawPath(path, brush, alpha = alpha, style = Stroke(width * scale, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    if (edge.alpha > 0f) {
        drawPath(path, edge, alpha = EDGE_ALPHA, style = Stroke(width + EDGE_DP.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    drawPath(path, brush, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** Светящаяся полоса со скруглёнными концами: ореол цвета [glow], заливка [brush], на светлом стекле тонкий контур [edge]. */
internal fun DrawScope.drawGlowBar(brush: Brush, glow: Color, edge: Color, at: Offset, size: Size) {
    BarGlow.forEach { (growth, alpha) ->
        val grow = growth.dp.toPx()
        drawRoundRect(
            glow.copy(alpha = alpha),
            Offset(at.x - grow, at.y - grow),
            Size(size.width + 2 * grow, size.height + 2 * grow),
            CornerRadius(size.minDimension / 2 + grow),
        )
    }
    val radius = CornerRadius(size.minDimension / 2)
    drawRoundRect(brush, at, size, radius)
    if (edge.alpha > 0f) drawRoundRect(edge, at, size, radius, style = Stroke(1.dp.toPx()))
}

/** Ореол метки: круг, мягко гаснущий от середины к краю (три ступени, Дима 21.11: вдвое меньше и мягче). */
internal fun DrawScope.drawHalo(at: Offset, color: Color, radius: Float) {
    val brush = Brush.radialGradient(
        0f to color.copy(alpha = 0.4f),
        0.45f to color.copy(alpha = 0.16f),
        1f to color.copy(alpha = 0f),
        center = at,
        radius = radius,
    )
    drawCircle(brush, radius, at)
}
