package io.github.dumahuch.pogodaapp.home

import io.github.dumahuch.pogodaapp.forecast.MIN_NOTICEABLE_MM
import io.github.dumahuch.pogodaapp.forecast.PrecipitationKind
import io.github.dumahuch.pogodaapp.forecast.RainIntensity
import io.github.dumahuch.pogodaapp.forecast.traceText
import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.HourPoint
import io.github.dumahuch.pogodaapp.weather.HourSnow
import java.time.Instant
import java.util.Locale
import kotlin.math.sqrt

/**
 * Осадки на ленте «По часам» водой у дна карточки (макет, доска 1, принят Димой 27.12.2026): какие часы мокрые, какой
 * высоты вода и что написано над часом. Рисует [io.github.dumahuch.pogodaapp.ui.home.WaterLayer].
 */
object HourWater {
    /** Наибольшая и наименьшая высота воды, единицы колонки: 0,1 мм уже хорошо видно, ливень не закрывает температуру. */
    const val MAX = 40f
    const val MIN = 12f

    /** Полоска часа, где осадки идут, но меньше 0,1 мм: морось и самый слабый дождь. */
    const val TRACE = 9f

    private const val BASE = 6f
    private const val PER_ROOT_MM = 18f

    /** Мокрый ли час: есть вода, или модель прямо говорит, что идёт дождь, морось или снег. */
    fun isWet(hour: HourPoint): Boolean =
        hour.precipitationMm > 0.0 || hour.drizzle || hour.condition == Condition.Rain || hour.condition == Condition.Snow

    /** Высота воды для [mm] за час: растёт с корнем из количества, поэтому слабый дождь виден, а сильный заметно выше. */
    fun height(mm: Double): Float = when {
        mm <= 0.0 -> 0f
        mm < MIN_NOTICEABLE_MM -> TRACE
        else -> (BASE + PER_ROOT_MM * sqrt(mm).toFloat()).coerceIn(MIN, MAX)
    }

    /** Высота воды часа: 0 у сухого, у мокрого не ниже полоски [TRACE]. */
    fun height(hour: HourPoint): Float = if (isWet(hour)) maxOf(height(hour.precipitationMm), TRACE) else 0f

    /** Дожди ленты: отрезки мокрых часов подряд. */
    fun spells(hours: List<HourPoint>): List<IntRange> {
        val spells = ArrayList<IntRange>()
        var from = -1
        hours.forEachIndexed { index, hour ->
            if (isWet(hour)) {
                if (from < 0) from = index
            } else if (from >= 0) {
                spells += from until index
                from = -1
            }
        }
        if (from >= 0) spells += from..hours.lastIndex
        return spells
    }

    /** Дождь, на котором видно, что значит высота воды: самый большой из первых [near] часов, а нет таких, то ближайший. */
    fun telling(hours: List<HourPoint>, near: Int = NEAR_HOURS): IntRange? {
        val spells = spells(hours)
        return spells.filter { it.first < near }.maxByOrNull { spell -> spell.sumOf { height(hours[it]).toDouble() } } ?: spells.firstOrNull()
    }

    /** Подписан ли час сантиметрами снега, а не миллиметрами воды. */
    fun inCentimetres(hour: HourPoint): Boolean = HourSnow.showsSnow(hour.precipitationMm, hour.snowfallCm)

    /** Количество за мокрый час без единицы: «0,3», «<0,1». */
    fun amount(hour: HourPoint, locale: Locale): String = when {
        inCentimetres(hour) -> precipitationText(hour.snowfallCm, locale)
        hour.precipitationMm < MIN_NOTICEABLE_MM -> traceText(locale)
        else -> precipitationText(hour.precipitationMm, locale)
    }

    /**
     * Нужна ли единица в подписи мокрого часа [index]: она стоит у первого часа каждого дождя и там, где миллиметры
     * сменяются сантиметрами. В долгом дожде она повторяется каждые [UNIT_EVERY] часов, чтобы при любой прокрутке ленты
     * была на виду; у соседних часов её повторять незачем.
     */
    fun showsUnit(hours: List<HourPoint>, index: Int): Boolean {
        var from = index
        while (from > 0 && isWet(hours[from - 1]) && inCentimetres(hours[from - 1]) == inCentimetres(hours[index])) from--
        return (index - from) % UNIT_EVERY == 0
    }

    private const val UNIT_EVERY = 5

    /** Столько часов видно на телефоне сразу. */
    private const val NEAR_HOURS = 6
}

/**
 * Осадки, которых сейчас нет, но в ближайшие сутки они начнутся: подпись справа в заголовке «По часам» («Дождь с 20:00,
 * слабый»). [singleHour]: идут один час, тогда «в 17:00». [intensity] по самому сильному часу.
 */
data class RainAhead(val kind: PrecipitationKind, val start: Instant, val singleHour: Boolean, val intensity: RainIntensity) {
    companion object {
        /** Сколько часов вперёд смотрим: дальше «с 20:00» значило бы уже другой день. */
        const val HOURS = 24

        /** Пусто, если первый час [hours] уже мокрый или ближайшие сутки сухие. */
        fun of(hours: List<HourPoint>): RainAhead? {
            val spell = HourWater.spells(hours).firstOrNull() ?: return null
            if (spell.first == 0 || spell.first >= HOURS) return null
            val first = hours[spell.first]
            return RainAhead(
                kind = PrecipitationKind.of(first),
                start = first.time,
                singleHour = spell.first == spell.last,
                intensity = RainIntensity.ofMmPerHour(spell.maxOf { hours[it].precipitationMm }),
            )
        }
    }
}
