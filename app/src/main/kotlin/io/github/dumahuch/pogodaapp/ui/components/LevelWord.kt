package io.github.dumahuch.pogodaapp.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.dataEdge
import io.github.dumahuch.pogodaapp.ui.drawHalo

/** Точка ступени и зазор до слова: на столько слово уже строки. */
internal val LevelDotSize = 10.dp
internal val LevelDotGap = 8.dp

/**
 * Слово ступени (УФ, воздух, ветер, влажность), одинаково в «Сейчас», на плитке и в списке по дням (Дима 26.12.2026):
 * цвет ступени несёт точка, а слово всегда цветом текста и читается на любом небе. Длинное слово («Экстремальный» на
 * окне 360 dp) чуть сжимается, а не рвётся посередине.
 */
@Composable
internal fun LevelWord(text: String, tint: Color, modifier: Modifier = Modifier, style: TextStyle = TextRole.strong(), maxLines: Int = 2) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LevelDotGap)) {
        LevelDot(tint)
        FitText(text, style, maxLines = maxLines)
    }
}

/** Точка цвета ступени: с лёгким переходом и ореолом, на светлом стекле в тонком тёмном контуре. */
@Composable
private fun LevelDot(tint: Color) {
    val edge = LocalPogodaPalette.current.dataEdge(tint)
    Canvas(Modifier.size(LevelDotSize)) {
        val radius = size.minDimension / 2
        drawHalo(center, tint, radius * HALO_SCALE)
        drawCircle(Brush.verticalGradient(listOf(lerp(tint, Color.White, DOT_LIGHT), tint)), radius)
        if (edge != Color.Transparent) drawCircle(edge, radius - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
    }
}

private const val HALO_SCALE = 1.9f

/** Насколько верх точки светлее её цвета. */
private const val DOT_LIGHT = 0.25f
