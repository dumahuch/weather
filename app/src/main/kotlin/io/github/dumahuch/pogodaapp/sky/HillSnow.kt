package io.github.dumahuch.pogodaapp.sky

import kotlin.math.sqrt

/**
 * Снег на грядах фона «Ди» (решение Димы 13.12): по тому, сколько снега лежит. Тонкий слой ложится пятнами на гребни, к 2–3 см
 * шапки становятся сплошными сверху и снег пятнами спускается вниз, к 10 см гряды белые целиком (бумага и её рельеф остаются,
 * свет с оттенком времени суток, тени голубые). Рисует [io.github.dumahuch.pogodaapp.ui.sky.HillSnowLook].
 */
internal object HillSnow {
    /** С какого слоя (см) снег виден на грядах, какая доля тогда, и при каком слое гряды белые целиком. */
    private const val MIN_CM = 0.2
    private const val MIN_COVER = 0.12
    private const val FULL_CM = 10.0

    /** Ступень доли: гряды перерисовываются при смене ступени, а не от каждой десятой сантиметра. */
    private const val STEPS = 20.0

    /** Доля снега на грядах (0 нет, 1 сплошь) по слою [lyingCm], ступенями 0,05. */
    fun cover(lyingCm: Double): Double {
        if (lyingCm < MIN_CM) return 0.0
        val raw = MIN_COVER + (1 - MIN_COVER) * sqrt(((lyingCm - MIN_CM) / (FULL_CM - MIN_CM)).coerceIn(0.0, 1.0))
        return Math.round(raw * STEPS) / STEPS
    }
}
