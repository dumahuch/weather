package io.github.dumahuch.pogodaapp.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import io.github.dumahuch.pogodaapp.ui.HuePair

/**
 * Рисует линейный значок 24×24 с заданной толщиной линии (в единицах значка).
 * Значок главного экрана рисуется тонкой линией (0,85), мелкие 1,6, как в макете.
 * [fillAlpha]: доля цвета значка в заливке закрашиваемых контуров ([LineIcon.filled]); 0: только линия.
 * [level] (0…1): первый контур заполняется снизу на эту долю высоты, как капля «уровень влажности» (Дима 01.12.2026).
 */
@Composable
fun LineIconView(
    icon: LineIcon,
    size: Dp,
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Float = 1.6f,
    fillAlpha: Float = 0f,
    level: Float? = null,
) = LineIconView(icon, size, HuePair(color, color), modifier, strokeWidth, fillAlpha, level)

/** То же с переходом цвета показателя наискосок, от левого верхнего угла к правому нижнему ([HuePair]). */
@Composable
internal fun LineIconView(
    icon: LineIcon,
    size: Dp,
    tint: HuePair,
    modifier: Modifier = Modifier,
    strokeWidth: Float = 1.6f,
    fillAlpha: Float = 0f,
    level: Float? = null,
    /** Мягкий свет того же цвета вокруг линии ([IconGlow]). */
    glow: Boolean = false,
) {
    val brush = remember(tint) { Brush.linearGradient(listOf(tint.from, tint.to), HueStart, HueEnd) }
    val paths = remember(icon) { icon.paths.map { PathParser().parsePathString(it).toPath() } }
    Canvas(modifier.size(size)) {
        val factor = this.size.minDimension / ICON_VIEWPORT
        withTransform({ scale(factor, factor, pivot = Offset.Zero) }) {
            paths.forEachIndexed { index, path ->
                if (fillAlpha > 0f && index in icon.filled) {
                    drawPath(path = path, brush = brush, alpha = fillAlpha)
                }
                if (index == 0 && level != null) {
                    // Уровень: от дна капли (y 22) вверх на долю высоты (20 единиц), только внутри контура.
                    val top = LEVEL_BOTTOM - LEVEL_HEIGHT * level.coerceIn(0f, 1f)
                    clipPath(path) {
                        drawRect(brush, Offset(0f, top), Size(ICON_VIEWPORT, ICON_VIEWPORT - top), alpha = LEVEL_ALPHA)
                    }
                }
                if (glow) {
                    IconGlow.forEach { (scale, alpha) ->
                        drawPath(path, brush, alpha = alpha, style = Stroke(strokeWidth * scale, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
                drawPath(
                    path = path,
                    brush = brush,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}

private const val ICON_VIEWPORT = 24f

/** Свет вокруг крупного значка: во сколько раз шире линии и с какой прозрачностью (макет, доска 9). */
private val IconGlow = listOf(3f to 0.09f, 2.2f to 0.13f, 1.6f to 0.2f)

/** Где в сетке значка начинается и кончается переход цвета. */
private val HueStart = Offset(4f, 5f)
private val HueEnd = Offset(20f, 19f)
private const val LEVEL_BOTTOM = 22f
private const val LEVEL_HEIGHT = 20f
private const val LEVEL_ALPHA = 0.40f

/** Доля цвета значка в лёгкой заливке контурных значков (дизайн-система, раздел 5). */
const val ICON_FILL_ALPHA = 0.14f
