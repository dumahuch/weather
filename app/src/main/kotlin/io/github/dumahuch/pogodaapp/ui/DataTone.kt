package io.github.dumahuch.pogodaapp.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/**
 * «Тёмный близнец» цвета данных (claude/design-system-charts.md, раздел 2): на светлом небе пастельные линии и столбики
 * почти не отличались от стекла (замер 22.12.2026: осадки 1,14 : 1, давление 1,12 : 1 при нужных 3 : 1). Тон цвета
 * остаётся прежним, а светлота снижается, пока контраст с карточкой не дойдёт до нужного. При светлом тексте цвет не меняется.
 */
internal object DataTone {
    /** Контраст линии, столбика и значка с карточкой (WCAG 1.4.11). */
    const val MARK_CONTRAST = 3f

    /** Насыщенность близнеца не выше этой: тёмный чистый цвет рядом с приглушённым небом кричит. */
    private const val MAX_SATURATION = 0.62f

    /** Темнее близнец не бывает: дальше тон уже не виден. */
    private const val MIN_LIGHTNESS = 0.12f
    private const val STEPS = 60

    /** Цвет того же тона, который темнее [backdrop] и держит с ним [minContrast]; если [color] держит сам, он и остаётся. */
    fun twin(color: Color, backdrop: Color, minContrast: Float = MARK_CONTRAST): Color {
        if (holds(color, backdrop, minContrast)) return color
        val (hue, saturation, lightness) = hslOf(color)
        val calm = saturation.coerceAtMost(MAX_SATURATION)
        for (step in 0..STEPS) {
            val candidate = Color.hsl(hue, calm, lightness + (MIN_LIGHTNESS - lightness) * step / STEPS)
            if (holds(candidate, backdrop, minContrast)) return candidate
        }
        return Color.hsl(hue, calm, MIN_LIGHTNESS)
    }

    private fun holds(color: Color, backdrop: Color, minContrast: Float): Boolean =
        color.luminance() < backdrop.luminance() && ExtremeTints.contrastRatio(color, backdrop) >= minContrast

    /** Тон (0…360), насыщенность и светлота (0…1). */
    private fun hslOf(color: Color): Triple<Float, Float, Float> {
        val max = maxOf(color.red, color.green, color.blue)
        val min = minOf(color.red, color.green, color.blue)
        val lightness = (max + min) / 2f
        val spread = max - min
        if (spread == 0f) return Triple(0f, 0f, lightness)
        val saturation = spread / (1f - kotlin.math.abs(2f * lightness - 1f))
        val sector = when (max) {
            color.red -> (color.green - color.blue) / spread + (if (color.green < color.blue) 6f else 0f)
            color.green -> (color.blue - color.red) / spread + 2f
            else -> (color.red - color.green) / spread + 4f
        }
        return Triple(sector * 60f, saturation.coerceIn(0f, 1f), lightness)
    }
}

/** Худший цвет карточки, на которой лежат графики: стекло поверх неба. */
private fun PogodaPalette.cardBackdrop(): Color = glass.compositeOver(infoBackdrop)

/**
 * Цвет данных [color] под нынешнее небо: при тёмном тексте тёмный близнец, при светлом сам цвет, при смене неба плавно
 * между ними. [contrast] нужен шкалам, где ступени отличаются силой цвета.
 */
internal fun PogodaPalette.dataTone(color: Color, contrast: Float = DataTone.MARK_CONTRAST): Color =
    if (smoke >= 1f) color else lerp(DataTone.twin(color, cardBackdrop(), contrast), color, smoke.coerceAtLeast(0f))

/**
 * Контур столбика или образца, чей цвет это ступень шкалы (воздух, УФ): жёлтый затемнять нельзя, он станет коричневым,
 * поэтому сам цвет прежний, а вокруг него тонкая линия близнеца. При светлом тексте контура нет (прозрачный).
 */
internal fun PogodaPalette.dataEdge(color: Color): Color {
    val tone = dataTone(color)
    return if (tone == color) Color.Transparent else tone.copy(alpha = 1f - smoke.coerceIn(0f, 1f))
}
