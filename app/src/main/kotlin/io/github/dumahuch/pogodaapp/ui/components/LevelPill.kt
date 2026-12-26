package io.github.dumahuch.pogodaapp.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.pogodaText

/** Заливка плашки уровня: оттенок ступени проступает сквозь поверхность S2 (claude/design-system.md, раздел 1). */
internal const val LEVEL_PILL_FILL = 0.30f

/** Кромка плашки уровня: тот же цвет ступени, а не тёмная рамка. */
internal const val LEVEL_PILL_LINE = 0.70f

private val LevelPillShape = RoundedCornerShape(Radius.Small)

/**
 * Слово ступени (УФ, воздух, ветер, влажность) на плашке: цвет ступени в заливке и тонкой кромке, слово всегда цветом
 * текста (Дима 26.11.2026: цветной текст на меняющемся небе не читается). Плашка занимает столько, сколько нужно слову,
 * но не ниже 32 dp; [modifier] задаёт место в строке (например, вес), выравнивание по левому краю и центру по высоте.
 */
@Composable
internal fun LevelPill(text: String, tint: Color, modifier: Modifier = Modifier, size: Float = 14f) {
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        Box(
            Modifier
                .heightIn(min = 32.dp)
                .clip(LevelPillShape)
                .background(tint.copy(alpha = LEVEL_PILL_FILL), LevelPillShape)
                .border(1.dp, tint.copy(alpha = LEVEL_PILL_LINE), LevelPillShape),
            contentAlignment = Alignment.CenterStart,
        ) {
            // Длинное слово («Экстремальный» на окне 360 dp) чуть сжимается, а не рвётся посередине (24.12.2026).
            FitText(
                text,
                style = pogodaText(size, 600, lineHeight = 1.15f),
                maxLines = 2,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}
