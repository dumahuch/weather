package io.github.dumahuch.pogodaapp.home

import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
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

/** Высота кривой температуры для часа: 82…110 в единицах колонки, при равных значениях 96 (как в макете). */
object HourlyGeometry {
    const val COLUMN_WIDTH = 58f
    const val HEIGHT = 172f

    /** Запас колонки сверх ширины подписи «Сейчас»: подсветка выбранного часа уже колонки на 4 dp, остаётся по 3 dp. */
    private const val NOW_LABEL_ROOM = 10f

    /**
     * Ширина колонки часа, dp: обычная [scaled], а если подпись «Сейчас» шириной [nowLabel] в неё с запасом не входит
     * (русский язык при шрифте 1,3 и 2,0), колонка шире. [nowLabel] 0: подписи «Сейчас» на ленте нет.
     */
    fun columnWidth(scaled: Float, nowLabel: Float): Float =
        if (nowLabel > 0f) maxOf(scaled, nowLabel + NOW_LABEL_ROOM) else scaled

    /** Лента без воды: зона осадков (40 единиц колонки) не нужна, ниже самой низкой точки кривой остаётся запас. */
    const val HEIGHT_DRY = 128f

    /** Сколько первых часов ленты решает, нужна ли вода: ближайшие сутки (Дима 01.12.2026: пустая вода и «1 мм/ч» без дождя). */
    const val WATER_LOOKAHEAD = 24

    /** Вода с шкалой «1 мм/ч» нужна, только если осадки есть в ближайшие [WATER_LOOKAHEAD] часов. */
    fun needsWater(values: List<Double>): Boolean = values.take(WATER_LOOKAHEAD).any { it > 0.0 }
    private const val CURVE_TOP = 82f
    private const val CURVE_RANGE = 28f
    private const val CURVE_FLAT = 96f

    fun curveY(rounded: List<Int>): List<Float> {
        val min = rounded.minOrNull() ?: return emptyList()
        val max = rounded.maxOrNull() ?: return emptyList()
        return rounded.map { t ->
            if (max == min) CURVE_FLAT else CURVE_TOP + (1f - (t - min).toFloat() / (max - min)) * CURVE_RANGE
        }
    }

    /** Вода снизу ленты (вариант В1, решение Димы 22.11.2026): наибольшая высота и высота при 1 мм/ч, единицы колонки. */
    const val WATER_MAX = 40f
    const val WATER_ONE_MM = 24f
    private const val WATER_MIN = 3f

    /** Выше 1 мм/ч вода растёт всё медленнее: ливень не закрывает температуру, но заметно выше слабого дождя. */
    private const val WATER_EASE_MM = 2.0

    /**
     * Высота воды над нижним краем ленты для осадков часа [mm] (мм за час): до 1 мм прямо пропорционально, дальше плавно
     * к [WATER_MAX]; сухой час 0, любые осадки не ниже [WATER_MIN] (иначе 0,1 мм не видно).
     */
    fun waterHeight(mm: Double): Float = when {
        mm <= 0.0 -> 0f
        mm <= 1.0 -> maxOf(WATER_MIN, (mm * WATER_ONE_MM).toFloat())
        else -> (WATER_ONE_MM + (WATER_MAX - WATER_ONE_MM) * (1 - exp(-(mm - 1.0) / WATER_EASE_MM))).toFloat()
    }

    /** Часы, над которыми пишется количество: самый сильный час каждого дождя (часы с осадками подряд). */
    fun waterPeaks(values: List<Double>): List<Int> {
        val peaks = ArrayList<Int>()
        var best = -1
        values.forEachIndexed { i, v ->
            if (v > 0.0) {
                if (best < 0 || v > values[best]) best = i
            } else if (best >= 0) {
                peaks += best
                best = -1
            }
        }
        if (best >= 0) peaks += best
        return peaks
    }
}
