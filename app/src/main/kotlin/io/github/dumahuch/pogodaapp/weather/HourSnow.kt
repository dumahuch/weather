package io.github.dumahuch.pogodaapp.weather

import java.time.Duration
import java.time.Instant

/**
 * Снег в осадках часа. Open-Meteo даёт общие осадки в миллиметрах воды ([HourPoint.precipitationMm]) и отдельно снег в
 * сантиметрах ([HourPoint.snowfallCm]); сантиметры считаются по постоянному правилу «7 см снега на 10 мм воды»
 * (https://open-meteo.com/en/docs, snowfall), настоящая плотность свежего снега от 5:1 у мокрого до 20:1 у пушистого,
 * поэтому сантиметры приблизительные. По ним час делится на воду дождя и воду снега.
 */
object HourSnow {
    /** Сантиметров снега на миллиметр воды по правилу Open-Meteo. */
    const val CM_PER_MM = 0.7

    /** Меньше этого (см) снег в часе не показывается числом: на ленте остаётся просто вода. */
    const val MIN_CM = 0.1

    /** Вода снега в миллиметрах. */
    fun waterMm(snowfallCm: Double): Double = if (snowfallCm <= 0.0) 0.0 else snowfallCm / CM_PER_MM

    /** Доля снега в осадках часа, от 0 (дождь или сухо) до 1 (только снег). */
    fun share(precipitationMm: Double, snowfallCm: Double): Double =
        if (precipitationMm <= 0.0 || snowfallCm <= 0.0) 0.0 else (waterMm(snowfallCm) / precipitationMm).coerceIn(0.0, 1.0)

    /** Вода дождя в часе, миллиметры: то, что осталось от осадков после снега. */
    fun rainMm(precipitationMm: Double, snowfallCm: Double): Double = precipitationMm * (1.0 - share(precipitationMm, snowfallCm))

    /** Час подписывается сантиметрами снега, если снега в нём заметное количество и он составляет больше половины осадков. */
    fun showsSnow(precipitationMm: Double, snowfallCm: Double): Boolean =
        snowfallCm >= MIN_CM && share(precipitationMm, snowfallCm) >= 0.5

    /** Сколько последних часов считается «снег шёл недавно»: сугроб на карточках тогда уже лежит при открытии. */
    private val RECENT: Duration = Duration.ofHours(3)

    /** Снег (см), выпавший за последние три часа вместе с текущим часом: часы [hours], начало которых не позже [now]. */
    fun recentCm(hours: List<HourPoint>, now: Instant): Double {
        val from = now.minus(RECENT)
        return hours.filter { !it.time.isAfter(now) && it.time.isAfter(from) }.sumOf { it.snowfallCm }
    }

    /**
     * Снегопад для ленты «По часам» на экране проверки (Дима 14.12.2026: «снег на экране проверки, чтобы понять, как
     * выглядит»): первые часы [CHECK_CM] идёт снег, затем час дождя со снегом ([CHECK_MIXED_MM] воды, из них [CHECK_MIXED_CM]
     * снега), дальше настоящий прогноз без изменений. Температуры не трогаются.
     */
    fun checkStrip(hours: List<HourPoint>): List<HourPoint> = hours.mapIndexed { index, hour ->
        when {
            index < CHECK_CM.size -> hour.copy(
                condition = Condition.Snow,
                precipitationMm = waterMm(CHECK_CM[index]),
                snowfallCm = CHECK_CM[index],
                drizzle = false,
            )
            index == CHECK_CM.size -> hour.copy(
                condition = Condition.Rain,
                precipitationMm = CHECK_MIXED_MM,
                snowfallCm = CHECK_MIXED_CM,
                drizzle = false,
            )
            else -> hour
        }
    }

    /** Сантиметры снега по часам на экране проверки: снегопад усиливается и стихает. */
    val CHECK_CM = listOf(0.3, 0.8, 1.5, 2.1, 1.7, 1.0, 0.5, 0.2)
    const val CHECK_MIXED_MM = 1.2
    const val CHECK_MIXED_CM = 0.3
}
