package io.github.dumahuch.pogodaapp.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.sky.GlassPlate
import io.github.dumahuch.pogodaapp.sky.SurfaceVeil

/** Выбранная поверхность внутри стекла карточки (claude/design-system.md, раздел 1): светлее и обведена, а не темнее (на светлой плите наоборот: белое на белом не видно). */
internal fun PogodaPalette.surfaceSelected(): Color =
    if (lightPlate) ink.copy(alpha = GlassPlate.LIGHT_SELECTED.toFloat()) else Color.White.copy(alpha = SurfaceVeil.selected(smoke.toDouble()).toFloat())

/** Кромка 1 dp выбранной строки списка и фигуры выбранного часа. */
internal fun PogodaPalette.surfaceSelectedLine(): Color =
    if (lightPlate) ink.copy(alpha = GlassPlate.LIGHT_SELECTED_LINE.toFloat()) else Color.White.copy(alpha = SurfaceVeil.selectedLine(smoke.toDouble()).toFloat())

/** Светлая непрозрачная плита: выбранная поверхность на ней темнее, а не светлее. */
private val PogodaPalette.lightPlate: Boolean get() = solid && darkInk

/** Шкала скруглений (claude/design-system.md, раздел 2): 8 метки, 14 плитки, строки и выбранное, 24 карточки. */
internal object Radius {
    val Small = 8.dp
    val Medium = 14.dp
    val Large = 24.dp
}

/** Капсула: кнопки, панель, чипы (claude/design-system.md, раздел 2). */
internal val CapsuleShape = androidx.compose.foundation.shape.RoundedCornerShape(percent = 50)
