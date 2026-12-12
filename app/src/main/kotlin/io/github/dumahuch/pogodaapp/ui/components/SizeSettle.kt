package io.github.dumahuch.pogodaapp.ui.components

import kotlin.math.abs

/** Сколько размер должен стоять на месте, чтобы тень или иней собирались заново (раскрытие карточки идёт 260 мс). */
internal const val SETTLE_MILLIS = 120L
internal const val SETTLE_NANOS = SETTLE_MILLIS * 1_000_000L

/**
 * Следит, стоит ли размер стекла на месте. Раскрывающаяся карточка меняет высоту каждый кадр, а тень и иней строятся
 * под точный размер (около 0,2 с на узор): собирать их заново на каждом кадре нельзя, пока размер не встал,
 * рисуется прежний растр, растянутый на новый размер. Время подаётся снаружи (наносекунды), чтобы это можно было проверить тестом.
 */
internal class SizeSettle(private val tolerance: Float = 0f, private val settleNanos: Long = SETTLE_NANOS) {
    private var width = 0f
    private var height = 0f
    private var changedAt = 0L

    /** Запоминает размер кадра; размер, изменившийся больше чем на [tolerance], обнуляет ожидание. */
    fun note(width: Float, height: Float, now: Long) {
        if (abs(width - this.width) <= tolerance && abs(height - this.height) <= tolerance && changedAt != 0L) return
        this.width = width
        this.height = height
        changedAt = now
    }

    /** Размер не менялся не меньше [settleNanos]. */
    fun settled(now: Long): Boolean = now - changedAt >= settleNanos
}
