package io.github.dumahuch.pogodaapp.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp

/**
 * Роли текста (макет «Единый вид», доска 20, принят Димой 27.12.2026): вместо десятков сочетаний размера и веса десять
 * ролей. Десятая, крупная цифра погоды, живёт у своих экранов: её размер считается по окну. Новый текст берёт роль
 * отсюда, а не свой размер.
 */
internal object TextRole {
    /** Название экрана. */
    val Screen: TextStyle = pogodaText(34f, 300, lineHeight = 1.1f, letterSpacing = (-0.68).sp)

    /** Главное слово: ступень, фаза, «Осадки вечером». */
    fun headline(color: Color = Color.Unspecified) = pogodaText(18f, 600, color, lineHeight = 1.2f)

    /** Значение. */
    fun value(color: Color = Color.Unspecified) = pogodaText(16f, 600, color, lineHeight = 1.25f, tabular = true)

    fun body(color: Color = Color.Unspecified) = pogodaText(14f, 500, color, lineHeight = 1.3f, tabular = true)

    /** Текст с нажимом: день, слово ступени, число в строке. */
    fun strong(color: Color = Color.Unspecified) = pogodaText(14f, 600, color, lineHeight = 1.3f, tabular = true)

    /** Заголовок карточки: обычными буквами, один размер у всех. */
    fun cardTitle(color: Color) = pogodaText(13f, 700, color)

    fun caption(color: Color = Color.Unspecified) = pogodaText(12f, 500, color, lineHeight = 1.3f, tabular = true)

    fun captionStrong(color: Color = Color.Unspecified) = pogodaText(12f, 600, color, lineHeight = 1.3f, tabular = true)

    /**
     * Крупное число показателя: тот же шрифт, что у температуры на «Главной». В нём есть только цифры и знаки, поэтому
     * слово или время («Берёза», «8:26») остаётся на Manrope, а не рассыпается на два шрифта.
     */
    fun number(text: String, size: Float = NUMBER_SP): TextStyle {
        val digits = text.isNotEmpty() && text.all { it.isDigit() || it in DIGIT_SIGNS }
        return pogodaText(size, 300, lineHeight = 1.1f, tabular = !digits, family = if (digits) BaiJamjuree else Manrope)
    }

    const val NUMBER_SP = 30f

    /** Знаки, которые есть в файле шрифта цифр. */
    private const val DIGIT_SIGNS = "%+,-.°− "
}

/** Роль крупнее или мельче вместе с окном («Главная» на широком окне): размер и межстрочный в одной доле. */
internal fun TextStyle.scaled(factor: Float): TextStyle = copy(fontSize = fontSize * factor, lineHeight = lineHeight * factor)
