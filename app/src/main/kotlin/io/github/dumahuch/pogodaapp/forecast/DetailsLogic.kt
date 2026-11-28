package io.github.dumahuch.pogodaapp.forecast

import io.github.dumahuch.pogodaapp.weather.HourDetails
import java.time.Instant
import java.util.Locale
import kotlin.math.floor

/** Куда идёт давление ближайшие три часа (плитка «Давление»). */
enum class PressureTrend {
    Rising, Steady, Falling, FallingFast;

    companion object {
        /**
         * [change] изменение давления за три часа вперёд, гПа. Граница «стабильно» ±1 гПа, «быстро падает» от −3 гПа
         * (так в приложениях погоды принято называть падение, предвещающее непогоду).
         */
        fun ofChange(change: Double): PressureTrend = when {
            change <= -3.0 -> FallingFast
            change < -1.0 -> Falling
            change > 1.0 -> Rising
            else -> Steady
        }
    }
}

/**
 * Где давление на уровне моря среди обычных значений (решение Димы 30.10.2026): ниже 1000 гПа пониженное, от 1000 до 1025
 * включительно нормальное, выше 1025 повышенное. Опора: стандартная атмосфера 1013,25 гПа; единых официальных границ
 * «высокое» и «низкое» нет, у разных источников они немного разные, эти выбраны для приложения.
 */
enum class PressureLevel {
    Low, Normal, High;

    companion object {
        const val NORMAL_FROM_HPA = 1000
        const val NORMAL_TO_HPA = 1025

        /** [hpa] целое, как на плитке: число и слово не расходятся. */
        fun ofHpa(hpa: Int): PressureLevel = when {
            hpa < NORMAL_FROM_HPA -> Low
            hpa > NORMAL_TO_HPA -> High
            else -> Normal
        }
    }
}

/** Давление: тенденция на ближайшие три часа (плитка «Подробно»). [details] идут по часам. */
object PressureOutlook {
    private const val TREND_HOURS = 3

    private fun indexOf(details: List<HourDetails>, now: Instant): Int =
        details.indexOfLast { !it.time.isAfter(now) }.coerceAtLeast(0)

    /** Тенденция: давление через три часа минус давление сейчас; пусто, если одного из значений нет. */
    fun trend(details: List<HourDetails>, now: Instant): PressureTrend? {
        if (details.isEmpty()) return null
        val index = indexOf(details, now)
        val current = details[index].pressureHpa ?: return null
        val ahead = details.getOrNull(index + TREND_HOURS)?.pressureHpa ?: return null
        return PressureTrend.ofChange(ahead - current)
    }
}

/** Восемь румбов. Направление ветра по метеорологическому правилу: откуда он дует. */
enum class CompassPoint {
    North, NorthEast, East, SouthEast, South, SouthWest, West, NorthWest;

    companion object {
        fun of(degrees: Int): CompassPoint {
            val normalized = Math.floorMod(degrees, 360)
            return entries[((normalized + 22.5) / 45).toInt() % 8]
        }
    }
}

/** Видимость: метры в «24», «3,5» или «0,4» (километры, целые от 10 км). */
fun visibilityText(meters: Double, locale: Locale): String {
    val km = Math.round(meters / 100.0) / 10.0
    return if (km >= 10.0 || km == floor(km)) {
        String.format(locale, "%d", km.toLong())
    } else {
        String.format(locale, "%.1f", km)
    }
}

/**
 * Ступень шкалы Бофорта (0–12) по средней скорости ветра в км/ч. [kmh] целое, как на плитке: число и слово не расходятся.
 * Нижние границы ступеней 1–12 по таблице MeteoSchweiz (https://www.meteoschweiz.admin.ch): 1, 6, 12, 20, 29, 39, 50, 62,
 * 75, 89, 103, 118 км/ч; ниже 1 км/ч штиль.
 */
fun beaufortOf(kmh: Int): Int = BEAUFORT_LOWER_KMH.count { kmh >= it }

/** С этой ступени Бофорта (умеренный ветер, от 20 км/ч) порыв стоит пояснять словом. */
private const val GUST_WORD_FROM_STEP = 4

/**
 * Ступень Бофорта порыва, если под числом порывов нужна пояснительная строка, иначе null. Строка нужна, когда порыв дошёл
 * до умеренного ветра (от 20 км/ч) и его ступень выше ступени среднего ветра [meanKmh] (решение Димы 30.10.2026);
 * без среднего ветра сравнивать не с чем, тогда достаточно первого условия.
 */
fun gustBeaufort(meanKmh: Int?, gustKmh: Int): Int? {
    val step = beaufortOf(gustKmh)
    if (step < GUST_WORD_FROM_STEP) return null
    if (meanKmh != null && step <= beaufortOf(meanKmh)) return null
    return step
}

private val BEAUFORT_LOWER_KMH = intArrayOf(1, 6, 12, 20, 29, 39, 50, 62, 75, 89, 103, 118)

/**
 * Высота дуги солнца, при которой страница «Подробно» как раз помещается на экран. [currentPx] нынешняя высота дуги,
 * [slackPx] запас экрана (высота окна минус высота содержимого, отрицательный при нехватке), [gapPx] зазор, который
 * нужно оставить. Результат не ниже [minPx] (тогда страница прокручивается) и не выше [naturalPx] (дуга не растягивается).
 */
fun fitArcHeight(currentPx: Int, slackPx: Int, gapPx: Int, minPx: Int, naturalPx: Int): Int =
    (currentPx + slackPx - gapPx).coerceIn(minOf(minPx, naturalPx), naturalPx)
