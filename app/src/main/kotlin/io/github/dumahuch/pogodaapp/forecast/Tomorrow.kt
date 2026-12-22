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
}

/** Сравнение завтра с сегодня: [degrees] на сколько теплее (минус: холоднее), 0 при разнице меньше [COMPARE_DEGREES]. */
data class DayComparison(val degrees: Int, val note: SkyNote)

/** Вторая страница блока погоды на «Главной» (Дима 22.12.2026). [humidity] средняя за утро и день, проценты. */
data class Tomorrow(val day: DayForecast, val sky: SkyToday, val humidity: Int?, val comparison: DayComparison)

/** Разница дневных максимумов, с которой завтра называется теплее или холоднее. */
const val COMPARE_DEGREES = 3

/** Завтрашние сутки по местному времени места; null, если в прогнозе нет их итога или часов. */
fun tomorrowOf(forecast: Forecast, now: Instant): Tomorrow? {
    val today = now.atZone(forecast.zone).toLocalDate()
    val date = today.plusDays(1)
    val day = forecast.days.firstOrNull { it.date == date } ?: return null
    val sky = skyOfDay(forecast, date) ?: return null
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
        humidity = if (humidity.isEmpty()) null else humidity.average().roundToInt(),
        comparison = DayComparison(
            degrees = if (abs(difference) >= COMPARE_DEGREES) difference else 0,
            note = skyNote(skyOfDay(forecast, today), sky),
        ),
    )
}

private val SkyKind.wet: Boolean get() = this <= SkyKind.Rain

private fun skyNote(today: SkyToday?, tomorrow: SkyToday): SkyNote {
    val same = today != null && today.kind == tomorrow.kind && today.drizzle == tomorrow.drizzle
    return when {
        tomorrow.kind.wet -> SkyNote.Expect(tomorrow, also = same)
        today != null && today.kind.wet -> SkyNote.Dry
        same -> SkyNote.Same
        else -> SkyNote.Expect(tomorrow, also = false)
    }
}
