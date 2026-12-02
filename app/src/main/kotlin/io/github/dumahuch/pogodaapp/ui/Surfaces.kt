package io.github.dumahuch.pogodaapp.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.sky.GlassPlate
import io.github.dumahuch.pogodaapp.sky.SurfaceVeil

/**
 * Вложенная поверхность S2 внутри стекла карточки (плитка, строка списка, панель): белая вуаль, плотнее днём
 * и слабее ночью (claude/design-system.md, раздел 1). Тёмной вуали цвета текста больше нет.
 */
internal fun PogodaPalette.surfaceNested(): Color =
    if (lightPlate) ink.copy(alpha = GlassPlate.LIGHT_NESTED.toFloat()) else Color.White.copy(alpha = SurfaceVeil.nested(smoke.toDouble()).toFloat())

/** Выбранная поверхность S3: светлее и обведена, а не темнее (на светлой плите наоборот: белое на белом не видно). */
internal fun PogodaPalette.surfaceSelected(): Color =
    if (lightPlate) ink.copy(alpha = GlassPlate.LIGHT_SELECTED.toFloat()) else Color.White.copy(alpha = SurfaceVeil.selected(smoke.toDouble()).toFloat())

/** Кромка 1 dp выбранной строки списка (у фигуры выбранного часа кромки нет). */
internal fun PogodaPalette.surfaceSelectedLine(): Color =
    if (lightPlate) ink.copy(alpha = GlassPlate.LIGHT_SELECTED_LINE.toFloat()) else Color.White.copy(alpha = SurfaceVeil.selectedLine(smoke.toDouble()).toFloat())

/** Светлая непрозрачная плита: вложенные поверхности на ней темнее, а не светлее. */
private val PogodaPalette.lightPlate: Boolean get() = solid && darkInk

/** Шкала скруглений (claude/design-system.md, раздел 2): 8 метки и плашки ступеней, 14 плитки, строки и выбранное, 24 карточки. */
internal object Radius {
    val Small = 8.dp
    val Medium = 14.dp
    val Large = 24.dp
}

/** Капсула: кнопки, панель, чипы (claude/design-system.md, раздел 2). */
internal val CapsuleShape = androidx.compose.foundation.shape.RoundedCornerShape(percent = 50)
