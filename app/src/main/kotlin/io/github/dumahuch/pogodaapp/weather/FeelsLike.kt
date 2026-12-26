package io.github.dumahuch.pogodaapp.weather

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * «Ощущается как» (23.12.2026: приложение писало 4° там, где на улице тепло). Сервис прогноза считает по австралийской формуле,
 * она занижает почти всегда; здесь так, как считают погодные службы: в холод ветро-холодовой индекс, в жару индекс жары, между
 * ними сама температура.
 * - Холод: формула США и Канады (https://www.weather.gov/safety/cold-wind-chill-chart), до [COLD_FULL_C]; для слабого ветра
 *   канадское продолжение, чтобы на 5 км/ч не было скачка.
 * - Жара: индекс жары службы США (https://www.wpc.ncep.noaa.gov/html/heatindex_equation.shtml), от [HEAT_FULL_C].
 * У самих формул на границе скачок (10,0° при ветре 30 км/ч ощущается на 3,4° холоднее, 10,1° уже нет), поэтому поправка
 * сходит на нет плавно: до [COLD_NONE_C] и от [HEAT_NONE_C].
 */
object FeelsLike {
    private const val COLD_FULL_C = 10.0
    private const val COLD_NONE_C = 14.0
    private const val HEAT_NONE_C = 24.0
    private const val HEAT_FULL_C = 27.0

    /** Слабее этого ветра (км/ч) основная формула не годится. */
    private const val CALM_KMH = 5.0

    fun of(temperatureC: Double, windKmh: Double?, humidityPercent: Double?): Double = when {
        temperatureC < COLD_NONE_C && windKmh != null -> {
            val share = ((COLD_NONE_C - temperatureC) / (COLD_NONE_C - COLD_FULL_C)).coerceAtMost(1.0)
            temperatureC + share * (windChill(temperatureC, windKmh) - temperatureC).coerceAtMost(0.0)
        }
        temperatureC > HEAT_NONE_C && humidityPercent != null -> {
            val share = ((temperatureC - HEAT_NONE_C) / (HEAT_FULL_C - HEAT_NONE_C)).coerceAtMost(1.0)
            temperatureC + share * (heatIndex(temperatureC, humidityPercent.coerceIn(0.0, 100.0)) - temperatureC)
        }
        else -> temperatureC
    }

    private fun windChill(t: Double, kmh: Double): Double {
        if (kmh < CALM_KMH) return t + (-1.59 + 0.1345 * t) / CALM_KMH * kmh.coerceAtLeast(0.0)
        val v = kmh.pow(0.16)
        return 13.12 + 0.6215 * t - 11.37 * v + 0.3965 * t * v
    }

    /** Одна формула Ротфуса: прежде 27° служба США берёт упрощённую, и на их стыке при влажном воздухе скачок в полтора градуса. */
    private fun heatIndex(celsius: Double, rh: Double): Double {
        val t = celsius * 9 / 5 + 32
        var index = -42.379 + 2.04901523 * t + 10.14333127 * rh - 0.22475541 * t * rh - 0.00683783 * t * t -
            0.05481717 * rh * rh + 0.00122874 * t * t * rh + 0.00085282 * t * rh * rh - 0.00000199 * t * t * rh * rh
        if (rh < 13 && t in 80.0..112.0) index -= (13 - rh) / 4 * sqrt((17 - abs(t - 95)) / 17)
        if (rh > 85 && t in 80.0..87.0) index += (rh - 85) / 10 * ((87 - t) / 5)
        return toCelsius(index)
    }

    private fun toCelsius(fahrenheit: Double) = (fahrenheit - 32) * 5 / 9
}

/** Влажность воздуха: точка росы и температура смоченного термометра. */
object Moisture {
    private const val A = 17.625
    private const val B = 243.04

    /** Точка росы, °C (формула Магнуса, коэффициенты Алдухова и Эскриджа). */
    fun dewPoint(temperatureC: Double, humidityPercent: Double): Double {
        val g = ln(humidityPercent.coerceIn(1.0, 100.0) / 100) + A * temperatureC / (B + temperatureC)
        return B * g / (A - g)
    }

    /** Относительная влажность, %, по точке росы. */
    fun humidity(temperatureC: Double, dewPointC: Double): Double =
        (100 * exp(A * dewPointC / (B + dewPointC) - A * temperatureC / (B + temperatureC))).coerceIn(0.0, 100.0)

    /**
     * Температура смоченного термометра, °C (Stull, 2011, https://doi.org/10.1175/JAMC-D-11-0143.1; годится от 5 до 99 %):
     * до неё остывает капля или снежинка, испаряясь, поэтому снег от дождя она отличает лучше, чем температура воздуха.
     */
    fun wetBulb(temperatureC: Double, humidityPercent: Double): Double {
        val rh = humidityPercent.coerceIn(5.0, 99.0)
        return temperatureC * atan(0.151977 * sqrt(rh + 8.313659)) + atan(temperatureC + rh) - atan(rh - 1.676331) +
            0.00391838 * rh.pow(1.5) * atan(0.023101 * rh) - 4.686035
    }
}
