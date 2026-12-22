package io.github.dumahuch.pogodaapp.forecast

import io.github.dumahuch.pogodaapp.home.roundTemperature
import io.github.dumahuch.pogodaapp.weather.DayForecast
import io.github.dumahuch.pogodaapp.weather.Forecast
import java.time.Instant
import kotlin.math.abs
import kotlin.math.roundToInt

/** Что сказать о погоде завтра рядом с температурой. */
sealed interface SkyNote {
    /** Без осадков и небо как сегодня: добавлять нечего. */
    data object Same : SkyNote

    /** Сегодня осадки, завтра их нет. */
    data object Dry : SkyNote

    /** Завтра ожидается [sky]; [also]: сегодня то же самое. */
    data class Expect(val sky: SkyToday, val also: Boolean) : SkyNote

    /** Осадки в ночь на завтра, не те же, что днём: [night] они, [day] дневные или null, если днём сухо. */
    data class Night(val night: SkyToday, val day: SkyToday?) : SkyNote
}

/** Сравнение завтра с сегодня: [degrees] на сколько теплее (минус: холоднее), 0 при разнице меньше [COMPARE_DEGREES]. */
data class DayComparison(val degrees: Int, val note: SkyNote)

/**
 * Вторая страница блока погоды на «Главной» (Дима 22.12.2026), устроена как сегодняшняя: [sky] говорит, каким будет день
 * (название и большой значок), [worst] самое важное за все сутки (маленький значок с подписью). [humidity] средняя за
 * утро и день, проценты.
 */
data class Tomorrow(val day: DayForecast, val sky: SkyToday, val worst: SkyToday, val humidity: Int?, val comparison: DayComparison)

/** «День» завтра: с 6:00 до полуночи, чтобы вечер не терялся; до 6:00 ночь, она уже видна сегодняшним вечером. */
private val DAY_HOURS = DayPart.Morning.from until DayPart.Evening.until
private val NIGHT_HOURS = DayPart.Night.from until DayPart.Night.until

/** Разница дневных максимумов, с которой завтра называется теплее или холоднее. */
const val COMPARE_DEGREES = 3

/** Завтрашние сутки по местному времени места; null, если в прогнозе нет их итога или часов. */
fun tomorrowOf(forecast: Forecast, now: Instant): Tomorrow? {
    val today = now.atZone(forecast.zone).toLocalDate()
    val date = today.plusDays(1)
    val day = forecast.days.firstOrNull { it.date == date } ?: return null
    val sky = skyOfDay(forecast, date, DAY_HOURS) ?: return null
    val worst = skyOfDay(forecast, date) ?: return null
    val night = skyOfDay(forecast, date, NIGHT_HOURS)?.takeIf { it.kind.wet }
    val humidity = forecast.hourDetails
        .filter { detail ->
            val local = detail.time.atZone(forecast.zone)
            local.toLocalDate() == date && local.hour in DayPart.Morning.from until DayPart.Day.until
        }
        .mapNotNull { it.humidity }
    val difference = roundTemperature(day.max) - roundTemperature(forecast.today.max)
    return Tomorrow(
        day = day,
        sky = sky,
        worst = worst,
        humidity = if (humidity.isEmpty()) null else humidity.average().roundToInt(),
        comparison = DayComparison(
            degrees = if (abs(difference) >= COMPARE_DEGREES) difference else 0,
            note = skyNote(skyOfDay(forecast, today, DAY_HOURS), sky, night, worst),
        ),
    )
}

private val SkyKind.wet: Boolean get() = this <= SkyKind.Rain

private fun SkyToday.sameAs(other: SkyToday) = kind == other.kind && drizzle == other.drizzle

/**
 * [day] и [today]: дневное небо завтра и сегодня; [night]: осадки в ночь на завтра; [worst]: все сутки завтра. «Без осадков»
 * не говорится, если ночью что-то идёт. Одно и то же ночью и днём называется один раз, со временем по всем суткам.
 */
private fun skyNote(today: SkyToday?, day: SkyToday, night: SkyToday?, worst: SkyToday): SkyNote {
    val same = today != null && today.sameAs(day)
    return when {
        night != null && !(day.kind.wet && day.sameAs(night)) -> SkyNote.Night(night, day.takeIf { it.kind.wet })
        night != null -> SkyNote.Expect(worst, also = same)
        day.kind.wet -> SkyNote.Expect(day, also = same)
        today != null && today.kind.wet -> SkyNote.Dry
        same -> SkyNote.Same
        else -> SkyNote.Expect(day, also = false)
    }
}
