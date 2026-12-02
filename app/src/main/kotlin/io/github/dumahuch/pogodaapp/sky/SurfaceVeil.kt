package io.github.dumahuch.pogodaapp.sky

/**
 * Поверхности внутри стекла карточки (claude/design-system.md, раздел 1): вложенная S2 (плитка, строка списка,
 * панель) и выбранная S3. Вуаль всегда белая, а не цвета текста: тёмная вуаль гасит насыщенность и мутит цвет на
 * жёлтом и оранжевом небе (снимки Димы 01.12.2026). Днём вуаль плотнее, ночью слабее; между ними плавно по [smoke]
 * (0 при тёмном тексте, 1 при светлом). С 0.8.148 дневная вуаль слабее (S2 0,12 вместо 0,20, S3 0,24 вместо 0,34): на
 * прозрачном стекле плитки были самым молочным местом карточки (разбор 02.12.2026). Выбор держится на кромке S3.
 */
internal object SurfaceVeil {
    const val NESTED_DAY = 0.12
    const val NESTED_NIGHT = 0.08
    const val SELECTED_DAY = 0.24
    const val SELECTED_NIGHT = 0.15
    const val SELECTED_LINE_DAY = 0.50
    const val SELECTED_LINE_NIGHT = 0.30

    fun nested(smoke: Double): Double = lerp(NESTED_DAY, NESTED_NIGHT, smoke)

    fun selected(smoke: Double): Double = lerp(SELECTED_DAY, SELECTED_NIGHT, smoke)

    fun selectedLine(smoke: Double): Double = lerp(SELECTED_LINE_DAY, SELECTED_LINE_NIGHT, smoke)
}
