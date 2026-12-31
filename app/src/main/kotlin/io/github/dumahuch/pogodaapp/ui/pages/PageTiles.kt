package io.github.dumahuch.pogodaapp.ui.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.booleanResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.PressureLevel
import io.github.dumahuch.pogodaapp.forecast.PressureTrend
import io.github.dumahuch.pogodaapp.forecast.PressureUnits
import io.github.dumahuch.pogodaapp.forecast.UvDay
import io.github.dumahuch.pogodaapp.forecast.UvLevel
import io.github.dumahuch.pogodaapp.forecast.continuationCase
import io.github.dumahuch.pogodaapp.forecast.sentenceCase
import io.github.dumahuch.pogodaapp.ui.DataHue
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.components.FitText
import io.github.dumahuch.pogodaapp.ui.components.LevelWord
import io.github.dumahuch.pogodaapp.ui.details.PollenDots
import io.github.dumahuch.pogodaapp.ui.forecast.dayName
import io.github.dumahuch.pogodaapp.ui.forecast.shortDate
import io.github.dumahuch.pogodaapp.ui.forecast.uvLevelLabel
import io.github.dumahuch.pogodaapp.ui.hue
import io.github.dumahuch.pogodaapp.weather.AirQuality
import io.github.dumahuch.pogodaapp.weather.Forecast
import io.github.dumahuch.pogodaapp.weather.PollenForecast
import java.time.Instant
import java.time.LocalDate
import kotlin.math.roundToInt

/*
 * Плитки «Подробно» (макет «Единый вид», доска 5): та же страница, только проще: одно число, слово с точкой и тот же
 * рисунок, что на странице; нажатие открывает страницу.
 */

/** Полукруг на плитке чуть меньше, чем на странице. */
private val TILE_GAUGE = 100.dp

/** Пыльца на плитке: главный вид и ещё три; когда пыльцы нет, три самых частых по имени и счётчик остальных. */
private const val TILE_POLLEN_ROWS = 3

@Composable
internal fun AirTile(air: AirQuality?, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val levels = stringArrayResource(R.array.air_levels)
    PageTile(stringResource(R.string.tile_air), onOpen, modifier) {
        if (air == null) {
            NoData()
        } else {
            PictureTileBody(air.eaqi.toString(), stringResource(R.string.air_unit), levels[air.level.ordinal], airColor(air.eaqi), beside = true) {
                StepGauge(airFraction(air.eaqi), AirBands, AirColors, width = TILE_GAUGE)
            }
        }
    }
}

@Composable
internal fun PollenTile(pollen: PollenForecast?, today: LocalDate, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val loaded = pollen?.loaded(today)
    PageTile(stringResource(R.string.tile_pollen), onOpen, modifier) {
        if (pollen == null || loaded == null) {
            NoData()
        } else if (loaded.isEmpty()) {
            NoPollen(pollen, today)
        } else {
            val kinds = stringArrayResource(R.array.pollen_kinds)
            val levels = stringArrayResource(R.array.pollen_levels)
            val top = loaded.first()
            val name = kinds[top.first.ordinal]
            // Длинные названия («Амброзия») чуть сжимаются и помещаются в строку.
            FitText(name, TextRole.number(name), maxLines = 1)
            LevelWord(levels[top.second.halves], LocalPogodaPalette.current.warning)
            Spacer(Modifier.weight(1f).height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                loaded.drop(1).take(TILE_POLLEN_ROWS).forEach { (kind, level) ->
                    Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        FitText(kinds[kind.ordinal], TextRole.caption(), Modifier.weight(1f), maxLines = 1)
                        PollenDots(level, levels[level.halves])
                    }
                }
            }
        }
    }
}

/** «Нет», до какого дня чисто и что проверяли. */
@Composable
private fun ColumnScope.NoPollen(pollen: PollenForecast, today: LocalDate) {
    val kinds = stringArrayResource(R.array.pollen_kinds)
    val locale = LocalLocale.current.platformLocale
    val palette = LocalPogodaPalette.current
    val none = stringResource(R.string.pg_pollen_none)
    Text(none, style = TextRole.number(none), maxLines = 1)
    pollen.clearUntil(today)?.let { until ->
        val days = stringArrayResource(R.array.days_short).toList()
        FitText(
            stringResource(R.string.pg_pollen_clean_short, continuationCase(dayName(until, days), locale), shortDate(until, locale)),
            TextRole.strong(),
            maxLines = 2,
        )
    }
    Spacer(Modifier.weight(1f).height(8.dp))
    val order = pollen.kinds
    val named = order.take(TILE_POLLEN_ROWS).joinToString(", ") { continuationCase(kinds[it.ordinal], locale) }
    val rest = order.size - TILE_POLLEN_ROWS
    Text(
        sentenceCase(if (rest > 0) pluralStringResource(R.plurals.pg_pollen_and_more, rest, named, rest) else named, locale),
        style = TextRole.caption(palette.ink2),
    )
}

@Composable
internal fun PressureTile(forecast: Forecast, now: Instant, trend: PressureTrend?, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val hpa = forecast.detailsAt(now)?.pressureHpa
    PageTile(stringResource(R.string.tile_pressure), onOpen, modifier) {
        if (hpa == null) {
            NoData()
        } else {
            // В русском интерфейсе миллиметры ртутного столба (решение Димы 20.11), уровень считается в гПа.
            val mmHg = booleanResource(R.bool.pressure_mmhg)
            val zone = forecast.zone
            val hue = LocalPogodaPalette.current.hue(DataHue.Pressure)
            val values = remember(forecast, now, mmHg) {
                val day = hoursOn(forecast.hourDetails, now.atZone(zone).toLocalDate(), zone)
                byHour(day, zone, { it.time }) { h -> h.pressureHpa?.let { PressureUnits.shown(it, mmHg) } }
            }
            PictureTileBody(
                value = PressureUnits.shown(hpa, mmHg).roundToInt().toString(),
                unit = stringResource(R.string.pg_pressure_short),
                word = stringResource(pressureLevelLabel(PressureLevel.ofHpa(hpa.roundToInt()))),
                dot = hue.from,
                // Куда давление идёт в ближайшие три часа.
                note = trend?.let { stringResource(trendLabel(it)) },
            ) {
                SparkLine(values, now.atZone(zone).hour, hue, Modifier.fillMaxWidth().height(48.dp))
            }
        }
    }
}

@Composable
internal fun UvTile(forecast: Forecast, now: Instant, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val uv = forecast.detailsAt(now)?.uvIndex?.roundToInt()
    PageTile(stringResource(R.string.tile_uv), onOpen, modifier) {
        if (uv == null) {
            NoData()
        } else {
            val zone = forecast.zone
            val values = remember(forecast, now) {
                val day = hoursOn(forecast.hourDetails, now.atZone(zone).toLocalDate(), zone)
                byHour(day, zone, { it.time }) { h -> h.uvIndex?.roundToInt()?.toDouble() }
            }
            PictureTileBody(uv.toString(), null, stringResource(uvLevelLabel(UvLevel.of(uv))), uvColor(uv)) {
                MiniBars(
                    values = values,
                    nowIndex = now.atZone(zone).hour,
                    colorOf = { uvColor(it.roundToInt()) },
                    scaleMax = UV_SCALE,
                    threshold = UvDay.PROTECT_FROM.toDouble() to stringResource(R.string.pg_uv_from, UvDay.PROTECT_FROM),
                )
            }
        }
    }
}
