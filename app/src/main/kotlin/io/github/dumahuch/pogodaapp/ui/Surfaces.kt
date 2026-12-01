package io.github.dumahuch.pogodaapp.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.sky.SurfaceVeil

/**
 * Вложенная поверхность S2 внутри стекла карточки (плитка, строка списка, панель): белая вуаль, плотнее днём
 * и слабее ночью (claude/design-system.md, раздел 1). Тёмной вуали цвета текста больше нет.
 */
internal fun PogodaPalette.surfaceNested(): Color = Color.White.copy(alpha = SurfaceVeil.nested(smoke.toDouble()).toFloat())

/** Выбранная поверхность S3: светлее и обведена, а не темнее. */
internal fun PogodaPalette.surfaceSelected(): Color = Color.White.copy(alpha = SurfaceVeil.selected(smoke.toDouble()).toFloat())

/** Кромка 1 dp выбранной строки списка (у фигуры выбранного часа кромки нет). */
internal fun PogodaPalette.surfaceSelectedLine(): Color = Color.White.copy(alpha = SurfaceVeil.selectedLine(smoke.toDouble()).toFloat())

/** Шкала скруглений (claude/design-system.md, раздел 2): 8 метки и плашки ступеней, 14 плитки, строки и выбранное, 24 карточки. */
internal object Radius {
    val Small = 8.dp
    val Medium = 14.dp
    val Large = 24.dp
}

/** Капсула: кнопки, панель, чипы (claude/design-system.md, раздел 2). */
internal val CapsuleShape = androidx.compose.foundation.shape.RoundedCornerShape(percent = 50)
