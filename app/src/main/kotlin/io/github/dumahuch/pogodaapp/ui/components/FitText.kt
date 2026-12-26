package io.github.dumahuch.pogodaapp.ui.components

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/*
 * Текст, который бережёт слова (17.12.2026, шаг 253): если в отведённое место он помещается только с переносом посреди
 * слова или с обрезанным концом, шрифт уменьшается ступенями, но не ниже [FIT_MIN_SCALE] от своего размера и не ниже
 * 11 sp. Так делают и встроенный `TextAutoSize.StepBased` (только он про переносы внутри слова не знает), и обычный
 * подбор кегля в вёрстке: длинное немецкое слово при крупном шрифте сжимается, а не рвётся на «Sonnenauf / gang».
 */

/** Ниже этой доли своего размера текст не сжимается: дальше уже переносится или уходит на другую строку раскладки. */
const val FIT_MIN_SCALE = 0.8f

/**
 * То же для строк «Настроек»: «Benachrichtigungen» в узком окне при самом крупном шрифте на 0,7 ещё не входит
 * (шрифт там и после сжатия крупнее обычного).
 */
const val FIT_MIN_SCALE_SETTINGS = 0.65f

/** Самый мелкий шрифт, до которого сжимается текст (правило читаемости проекта: текст не мельче 11 sp). */
private const val FIT_FLOOR_SP = 11f

/** Шаг уменьшения шрифта. */
private const val FIT_STEP_SP = 0.5f

/**
 * Текст со стилем [style]: при нехватке места уменьшается, чтобы не рвать слово и не обрезаться (см. начало файла).
 * Цвет без явного значения берётся из [LocalContentColor], как у обычного `Text`.
 */
@Composable
fun FitText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    minScale: Float = FIT_MIN_SCALE,
) {
    val color = style.color.takeOrElse { LocalContentColor.current }
    val largest = style.fontSize.value
    val smallest = maxOf(largest * minScale, FIT_FLOOR_SP).coerceAtMost(largest)
    BasicText(
        text,
        modifier,
        // Интервал строк в долях шрифта: иначе у сжатого текста строки стояли бы с прежним, крупным просветом.
        style.copy(color = color, lineHeight = if (style.lineHeight.isSp) (style.lineHeight.value / largest).em else style.lineHeight),
        maxLines = maxLines,
        autoSize = WordSafeAutoSize(smallest.sp, largest.sp),
    )
}

/** Подбор шрифта: самый крупный от [max] до [min], при котором текст помещается целиком и не рвёт слов. */
internal data class WordSafeAutoSize(val min: TextUnit, val max: TextUnit) : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit {
        var size = max.value
        while (size > min.value) {
            if (fitsWhole(performLayout(constraints, text, size.sp))) return size.sp
            size -= FIT_STEP_SP
        }
        return min
    }
}

/** Перенос по дефису («Villingen-\u200BSchwenningen», «юго-\u200Bвостоке»): без этого строка рвалась внутри второй части. */
internal fun String.breakableAtHyphens(): String = replace("-", "-\u200B")

/** Помещается ли текст целиком: не шире места, не больше строк, чем можно, и ни одно слово не разорвано. */
internal fun fitsWhole(layout: TextLayoutResult): Boolean =
    !layout.didOverflowWidth && !layout.didOverflowHeight && !breaksWord(layout)

/** Есть ли перенос строки между двумя буквами или цифрами (то есть посреди слова). */
internal fun breaksWord(layout: TextLayoutResult): Boolean {
    val text = layout.layoutInput.text.text
    for (line in 0 until layout.lineCount - 1) {
        val end = layout.getLineEnd(line)
        if (end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()) return true
    }
    return false
}
