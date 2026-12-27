package io.github.dumahuch.pogodaapp.home

import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

/** Настоящий минус (U+2212), как в макете, вместо дефиса. */
const val MINUS = "−"

/**
 * Округление до целого «от нуля» (2,5 → 3, −2,5 → −3), как в макете. Ноль не бывает отрицательным:
 * −0,4 даёт «0», а не «−0».
 */
fun roundTemperature(value: Double): Int {
    val magnitude = floor(abs(value) + 0.5).toInt()
    return if (value < 0) -magnitude else magnitude
}

/** Число градусов без значка градуса: «13», «−2». */
fun temperatureDigits(value: Double): String {
    val rounded = roundTemperature(value)
    return if (rounded < 0) "$MINUS${-rounded}" else rounded.toString()
}

/** Температура со значком градуса: «13°», «−2°». */
fun temperatureText(value: Double): String = temperatureDigits(value) + "°"

/**
 * Размер крупной цифры в sp: 124 для 0…99, 112 для «−2» (знак и одна цифра),
 * 94 для «−12» и «100». Так блок не упирается в край экрана (решено в макете).
 */
fun heroDigitsSize(value: Double): Int {
    val length = temperatureDigits(value).length
    return when {
        length <= 2 && roundTemperature(value) >= 0 -> 124
        length == 2 -> 112
        else -> 94
    }
}

/** Осадки за час: «–» при нуле, иначе одна цифра после запятой, разделитель по языку («0,3» / «0.3»). */
fun precipitationText(mm: Double, locale: Locale): String =
    if (mm <= 0.0) "–" else String.format(locale, "%.1f", mm)

/** Подпись часа в ленте: всегда двузначный час, в полночь «00» (день отмечает черта, Дима 01.12.2026). */
fun hourLabel(time: Instant, zone: ZoneId): String = "%02d".format(Locale.ROOT, time.atZone(zone).hour)

/** Высота кривой температуры для часа: 78…106 в единицах колонки, при равных значениях 92. */
object HourlyGeometry {
    const val COLUMN_WIDTH = 58f

    /** Лента с водой: вода лежит на самом дне карточки, поля под ней нет. */
    const val HEIGHT = 172f

    /** Запас колонки сверх ширины подписи «Сейчас»: подсветка выбранного часа уже колонки на 4 dp, остаётся по 3 dp. */
    private const val NOW_LABEL_ROOM = 10f

    /**
     * Ширина колонки часа, dp: обычная [scaled], а если подпись «Сейчас» шириной [nowLabel] в неё с запасом не входит
     * (русский язык при шрифте 1,3 и 2,0), колонка шире. [nowLabel] 0: подписи «Сейчас» на ленте нет.
     */
    fun columnWidth(scaled: Float, nowLabel: Float): Float =
        if (nowLabel > 0f) maxOf(scaled, nowLabel + NOW_LABEL_ROOM) else scaled

    /** Лента без воды: ниже самой низкой точки кривой только поле карточки. */
    const val HEIGHT_DRY = 130f

    private const val CURVE_TOP = 78f
    private const val CURVE_RANGE = 28f
    private const val CURVE_FLAT = 92f

    fun curveY(rounded: List<Int>): List<Float> {
        val min = rounded.minOrNull() ?: return emptyList()
        val max = rounded.maxOrNull() ?: return emptyList()
        return rounded.map { t ->
            if (max == min) CURVE_FLAT else CURVE_TOP + (1f - (t - min).toFloat() / (max - min)) * CURVE_RANGE
        }
    }
}
