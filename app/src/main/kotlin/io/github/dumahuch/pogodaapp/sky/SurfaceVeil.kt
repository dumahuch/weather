package io.github.dumahuch.pogodaapp.sky

/**
 * Выбранная поверхность внутри стекла карточки (claude/design-system.md, раздел 1): строка списка, час, переключатель.
 * Других подложек в карточке нет (claude/rules-style.md, раздел 0). Вуаль всегда белая, а не цвета текста: тёмная вуаль
 * гасит насыщенность и мутит цвет на жёлтом и оранжевом небе (снимки Димы 01.12.2026). Днём вуаль плотнее, ночью слабее;
 * между ними плавно по [smoke] (0 при тёмном тексте, 1 при светлом). Выбор держится на кромке.
 */
internal object SurfaceVeil {
    const val SELECTED_DAY = 0.24
    const val SELECTED_NIGHT = 0.15
    const val SELECTED_LINE_DAY = 0.50
    const val SELECTED_LINE_NIGHT = 0.30

    fun selected(smoke: Double): Double = lerp(SELECTED_DAY, SELECTED_NIGHT, smoke)

    fun selectedLine(smoke: Double): Double = lerp(SELECTED_LINE_DAY, SELECTED_LINE_NIGHT, smoke)
}
