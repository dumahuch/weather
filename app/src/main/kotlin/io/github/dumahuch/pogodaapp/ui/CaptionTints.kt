package io.github.dumahuch.pogodaapp.ui

import androidx.compose.ui.graphics.Color

/**
 * Оттенки значков у подписей: строка под температурой на «Главной» и панель выбранного часа. Цвет показателя берётся из
 * [DataHue], тот же, что на его странице. Приём тот же, что у стрелок максимума и минимума ([ExtremeTints]): оттенок
 * подмешивается к цвету текста с наибольшей силой, при которой значок держит [ExtremeTints.MIN_EXTREME_ARROW_CONTRAST] с
 * худшим цветом неба под строкой. Порог тот же, что у стрелок (2,0, с 0.8.112): без подложек сам текст держит с небом
 * меньше 3,0, и при пороге 3,0 оттенок выключался у всех значков. Если не держит ни с каким оттенком, остаётся цвет текста.
 */
internal object CaptionTints {
    /** Доля оттенка в цвете значка, как у стрелки максимума и минимума. */
    const val STRENGTH = 0.8f

    /** Переход значка: [ink] основной цвет текста, [smoke] 0 при тёмном тексте и 1 при светлом, [backdrop] худший цвет неба под строкой. */
    fun icon(ink: Color, smoke: Float, hue: DataHue, backdrop: Color): HuePair {
        val pair = hue.at(smoke)
        fun readable(tint: Color) = ExtremeTints.readable(ink, tint, STRENGTH, backdrop, ExtremeTints.MIN_EXTREME_ARROW_CONTRAST)
        return HuePair(readable(pair.from), readable(pair.to))
    }
}
