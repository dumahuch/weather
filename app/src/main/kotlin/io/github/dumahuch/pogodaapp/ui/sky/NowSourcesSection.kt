package io.github.dumahuch.pogodaapp.ui.sky

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.home.temperatureText
import io.github.dumahuch.pogodaapp.weather.NowTrace
import io.github.dumahuch.pogodaapp.weather.Wet
import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlin.math.roundToInt

/**
 * «Откуда взято сейчас» на экране проверки: что сказали модель, станция и радар по отдельности. Снимок этих строк в момент, когда
 * погода на экране не та, что за окном, сразу показывает виновника.
 */
@Composable
internal fun NowSourcesSection(trace: NowTrace?) {
    if (trace == null) return
    val none = "–"
    fun number(value: Double?) = value?.let { String.format(Locale.ROOT, "%.2f", it) } ?: none
    fun km(meters: Double?) = meters?.let { String.format(Locale.ROOT, "%.1f", it / METERS_IN_KM) } ?: none
    Caption(stringResource(R.string.check_now_title))
    val model = trace.model
    Info(stringResource(R.string.check_now_model, temperatureText(model.temperature), model.condition.name, number(model.precipitationMm)))
    val station = trace.station
    if (station == null) {
        Info(stringResource(R.string.check_now_no_station))
    } else {
        Info(
            stringResource(
                R.string.check_now_station,
                station.name ?: none,
                km(station.temperatureC?.distanceM),
                Duration.between(station.at, Instant.now()).toMinutes(),
                number(station.temperatureC?.value),
                station.weather?.value?.name ?: none,
                number(station.rain10Mm?.value),
                number(station.rain60Mm?.value),
                station.coverPercent?.value?.roundToInt()?.toString() ?: none,
            ),
        )
        Info(stringResource(R.string.check_now_verdict, number(trace.temperatureShift), wetName(trace.stationSays)))
    }
    Info(stringResource(R.string.check_now_radar, trace.radar.joinToString(" · ") { number(it.mmPerHour) }.ifEmpty { none }, wetName(trace.radarSays)))
}

@Composable
private fun wetName(wet: Wet): String = stringResource(
    when (wet) {
        Wet.Yes -> R.string.check_now_wet
        Wet.No -> R.string.check_now_dry
        Wet.Unknown -> R.string.check_now_unknown
    },
)

private const val METERS_IN_KM = 1000.0
