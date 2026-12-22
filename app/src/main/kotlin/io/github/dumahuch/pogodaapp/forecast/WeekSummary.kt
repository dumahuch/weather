package io.github.dumahuch.pogodaapp.forecast

import io.github.dumahuch.pogodaapp.home.roundTemperature
import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.DayForecast
import java.time.LocalDate
import kotlin.math.roundToInt

/** Вид осадков недели для фразы: дождь, снег или всё вместе и неизвестное («осадки»). */
enum class WeekPrecipKind { Rain, Snow, Mixed }

/** Небо сухой недели: большинство дней ясные, большинство пасмурные, иначе без слова о небе. */
enum class DrySky { Clear, Cloudy, Plain }

/** Отрезок дней с осадками: от [first] до [last]; один день, если они совпадают. */
data class DayRun(val first: LocalDate, val last: LocalDate)

/** Осадки недели: сухо или дни с осадками. */
sealed interface WeekPrecipitation {
    data class Dry(val sky: DrySky) : WeekPrecipitation

    /**
     * [dates] даты дней с осадками по порядку, [dryDates] остальные дни той же недели; [possible] у всех дней с
     * осадками вероятность ниже половины.
     */
    data class Wet(
        val kind: WeekPrecipKind,
        val dates: List<LocalDate>,
        val dryDates: List<LocalDate>,
        val possible: Boolean,
    ) : WeekPrecipitation {
        /** Дней с осадками так много, что короче назвать сухие. */
        val almostEveryDay: Boolean get() = dates.size >= WeekSummaries.MOST_DAYS

        /** Дни с осадками для перечисления: три и больше подряд одним отрезком. */
        val runs: List<DayRun> get() = WeekSummaries.runs(dates)
    }
}

/** Самый мокрый день недели, когда он заметно выделяется; [only] других дней с осадками нет. */
data class WettestDay(val date: LocalDate, val mm: Int, val only: Boolean)

/** Дневные температуры недели: ход к концу недели или размах с самым тёплым днём. */
sealed interface WeekTemperatures {
    /** Заметно теплеет или холодает: от дневной температуры в начале недели к дневной в конце. */
    data class Trend(val warmer: Boolean, val fromC: Int, val toC: Int) : WeekTemperatures

    /** [warmest] единственный самый тёплый день, если он заметно теплее самого холодного. */
    data class Range(val lowC: Int, val highC: Int, val warmest: LocalDate?) : WeekTemperatures
}

/** День с самыми сильными порывами, если они опасные. */
data class GustDay(val date: LocalDate, val kmh: Int)

/** Сводка недели на «Прогнозе»: главное об осадках и подробности. Текст собирает интерфейс (три языка). */
data class WeekSummary(
    val precipitation: WeekPrecipitation,
    val wettest: WettestDay?,
    val temperatures: WeekTemperatures,
    val nightC: Int,
    val gust: GustDay?,
)

/**
 * Сводка семи дней от сегодняшнего (решение Димы 26.11.2026: «в течение недели солнечно», «до конца недели дожди»;
 * доска 1 макета 22.12.2026: дни осадков главной строкой, ниже подробности).
 * Правила выбрал Claude. День с осадками: сумма не меньше [WET_DAY_MM] либо погода дня дождь, гроза или снег с
 * вероятностью от [WET_SKY_PERCENT] %. Сухая неделя «солнечная» или «пасмурная», когда таких дней не меньше
 * [SKY_DAYS] из семи. Ход температуры по средним максимумам первых и последних трёх дней, порог [TREND_DEGREES].
 * Самый мокрый день называется от [HEAVY_MM] и если он в полтора раза мокрее следующего. Порывы называются от
 * [STRONG_GUST_KMH] (ступень предупреждения DWD о порывистом ветре).
 */
object WeekSummaries {
    const val DAYS = 7
    const val MIN_DAYS = 3
    const val WET_DAY_MM = 1.0
    const val WET_SKY_PERCENT = 30
    const val MOST_DAYS = 5
    const val SKY_DAYS = 5
    const val TREND_DEGREES = 3
    const val HEAVY_MM = 5.0
    const val STRONG_GUST_KMH = 50
    private const val HEAVY_RATIO = 1.5
    private const val POSSIBLE_BELOW_PERCENT = 50
    private const val EDGE_DAYS = 3
    private const val RUN_DAYS = 3

    fun of(days: List<DayForecast>): WeekSummary? {
        val week = days.take(DAYS)
        if (week.size < MIN_DAYS) return null
        val wet = week.filter(::isWet)
        val precipitation = if (wet.isEmpty()) {
            WeekPrecipitation.Dry(drySky(week))
        } else {
            WeekPrecipitation.Wet(
                kind = kindOf(wet),
                dates = wet.map { it.date },
                dryDates = week.filterNot(::isWet).map { it.date },
                possible = wet.all { (it.precipitationProbability ?: 100) < POSSIBLE_BELOW_PERCENT },
            )
        }
        return WeekSummary(
            precipitation = precipitation,
            wettest = wettest(wet),
            temperatures = temperatures(week),
            nightC = roundTemperature(week.minOf { it.min }),
            gust = week.maxBy { it.gustMaxKmh }
                .let { GustDay(it.date, it.gustMaxKmh.roundToInt()) }
                .takeIf { it.kmh >= STRONG_GUST_KMH },
        )
    }

    /** Даты по порядку, разбитые на отрезки: [RUN_DAYS] и больше дней подряд вместе, остальные по одному. */
    fun runs(dates: List<LocalDate>): List<DayRun> {
        val chains = mutableListOf<MutableList<LocalDate>>()
        for (date in dates) {
            val chain = chains.lastOrNull()
            if (chain != null && chain.last().plusDays(1) == date) chain += date else chains += mutableListOf(date)
        }
        return chains.flatMap { chain ->
            if (chain.size >= RUN_DAYS) listOf(DayRun(chain.first(), chain.last())) else chain.map { DayRun(it, it) }
        }
    }

    private fun isWet(day: DayForecast): Boolean {
        if (day.precipitationMm >= WET_DAY_MM) return true
        val wetSky = day.condition == Condition.Rain || day.condition == Condition.Storm || day.condition == Condition.Snow
        return wetSky && (day.precipitationProbability ?: 100) >= WET_SKY_PERCENT
    }

    private fun wettest(wet: List<DayForecast>): WettestDay? {
        val sorted = wet.sortedByDescending { it.precipitationMm }
        val first = sorted.firstOrNull() ?: return null
        if (first.precipitationMm < HEAVY_MM) return null
        val second = sorted.getOrNull(1)
        if (second != null && first.precipitationMm < second.precipitationMm * HEAVY_RATIO) return null
        return WettestDay(first.date, first.precipitationMm.roundToInt(), only = second == null)
    }

    private fun temperatures(week: List<DayForecast>): WeekTemperatures {
        val first = week.take(EDGE_DAYS)
        val last = week.takeLast(EDGE_DAYS)
        val diff = last.map { it.max }.average() - first.map { it.max }.average()
        if (diff >= TREND_DEGREES) {
            return WeekTemperatures.Trend(true, roundTemperature(first.minOf { it.max }), roundTemperature(last.maxOf { it.max }))
        }
        if (diff <= -TREND_DEGREES) {
            return WeekTemperatures.Trend(false, roundTemperature(first.maxOf { it.max }), roundTemperature(last.minOf { it.max }))
        }
        val low = roundTemperature(week.minOf { it.max })
        val high = roundTemperature(week.maxOf { it.max })
        val warmest = week.singleOrNull { roundTemperature(it.max) == high }?.date
        return WeekTemperatures.Range(low, high, warmest.takeIf { high - low >= TREND_DEGREES })
    }

    private fun kindOf(wet: List<DayForecast>): WeekPrecipKind {
        val kinds = wet.map {
            when (it.condition) {
                Condition.Rain, Condition.Storm -> WeekPrecipKind.Rain
                Condition.Snow -> WeekPrecipKind.Snow
                else -> WeekPrecipKind.Mixed
            }
        }.toSet()
        return kinds.singleOrNull() ?: WeekPrecipKind.Mixed
    }

    private fun drySky(week: List<DayForecast>): DrySky = when {
        week.count { it.condition == Condition.Clear } >= SKY_DAYS -> DrySky.Clear
        week.count { it.condition == Condition.Cloudy } >= SKY_DAYS -> DrySky.Cloudy
        else -> DrySky.Plain
    }
}
