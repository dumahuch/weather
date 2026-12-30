package io.github.dumahuch.pogodaapp.ui.home

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val TabInset = 2.dp
private val TabRadius = 14.dp
private val BodyRadius = 18.dp
private val Fillet = 14.dp

/** Поле карточки вокруг панели: слева, справа и снизу. */
internal val HourBodyInset = 8.dp

/** Геометрия ленты, нужная для фигуры: ширина колонки, высота ленты и отступ ленты от краёв карточки. */
internal class HourBlockSpec(val columnWidth: Dp, val stripHeight: Dp, val inset: Dp)

/**
 * Выбранный час и панель под лентой одной светлой фигурой (Дима 26.11, вместо стрелки-«носика»): колонка часа сверху,
 * панель под ней, на стыке плавные внутренние углы. Фигура идёт за лентой при прокрутке и всегда одна цельная
 * (03.12.2026): у края панели вкладка встаёт вровень с ним, края и радиусы считает [HourBlockGeometry]. По контуру тонкая
 * кромка [line], как у выбранной строки списка. [index] колонка
 * часа, [scroll] сдвиг ленты в пикселях, [alpha] появление и исчезновение (панель плавно раскрывается и сворачивается).
 */
internal fun Modifier.hourBlock(
    fill: Color,
    line: Color,
    spec: HourBlockSpec,
    index: () -> Int,
    scroll: () -> Int,
    alpha: () -> Float,
): Modifier = drawBehind {
    val a = alpha()
    if (a <= 0f) return@drawBehind
    val color = fill.copy(alpha = fill.alpha * a)
    val rim = line.copy(alpha = line.alpha * a)
    fun draw(shape: Path) {
        drawPath(shape, color)
        drawPath(shape, rim, style = Stroke(1.dp.toPx()))
    }
    val column = spec.columnWidth.toPx()
    val inset = spec.inset.toPx()
    val columnLeft = inset + column * index() - scroll()
    val strip = spec.stripHeight.toPx()
    val bodyInset = HourBodyInset.toPx()
    val bodyHeight = size.height - strip - bodyInset
    if (bodyHeight <= 1f) {
        val tabLeft = columnLeft + TabInset.toPx()
        val tabRight = tabLeft + column - 2 * TabInset.toPx()
        draw(Path().apply { addRoundRect(RoundRect(tabLeft, 0f, tabRight, strip, CornerRadius(TabRadius.toPx()))) })
        return@drawBehind
    }
    val bodyLeft = bodyInset
    val bodyRight = size.width - bodyInset
    val bottom = strip + bodyHeight
    val radius = minOf(BodyRadius.toPx(), bodyHeight / 2)
    val fillet = minOf(Fillet.toPx(), bodyHeight / 2)
    // Зазор крайней колонки в покое и полпикселя на округление: у первого и последнего часа вкладка вровень с панелью.
    val snap = inset - bodyInset + TabInset.toPx() + 0.5f
    val edges = HourBlockGeometry.edges(
        columnLeft, columnLeft + column, bodyLeft, bodyRight, TabInset.toPx(), TabRadius.toPx(), radius, fillet, snap,
    )
    if (edges == null) {
        draw(Path().apply { addRoundRect(RoundRect(bodyLeft, strip, bodyRight, bottom, CornerRadius(radius))) })
        return@drawBehind
    }
    draw(hourBlockPath(edges, bodyLeft, bodyRight, strip, bottom, radius))
}

/** Контур фигуры по часовой стрелке от левого верхнего угла вкладки; нулевые радиусы дают прямой угол без шва. */
private fun hourBlockPath(e: HourBlockEdges, bodyLeft: Float, bodyRight: Float, strip: Float, bottom: Float, radius: Float): Path =
    Path().apply {
        moveTo(e.tabLeft, e.tabRadius)
        quadraticTo(e.tabLeft, 0f, e.tabLeft + e.tabRadius, 0f)
        lineTo(e.tabRight - e.tabRadius, 0f)
        quadraticTo(e.tabRight, 0f, e.tabRight, e.tabRadius)
        lineTo(e.tabRight, strip - e.rightFillet)
        quadraticTo(e.tabRight, strip, e.tabRight + e.rightFillet, strip)
        lineTo(bodyRight - e.rightCorner, strip)
        quadraticTo(bodyRight, strip, bodyRight, strip + e.rightCorner)
        lineTo(bodyRight, bottom - radius)
        quadraticTo(bodyRight, bottom, bodyRight - radius, bottom)
        lineTo(bodyLeft + radius, bottom)
        quadraticTo(bodyLeft, bottom, bodyLeft, bottom - radius)
        lineTo(bodyLeft, strip + e.leftCorner)
        quadraticTo(bodyLeft, strip, bodyLeft + e.leftCorner, strip)
        lineTo(e.tabLeft - e.leftFillet, strip)
        quadraticTo(e.tabLeft, strip, e.tabLeft, strip - e.leftFillet)
        close()
    }
