package io.github.dumahuch.pogodaapp.ui.sunmoon

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.SunDay
import io.github.dumahuch.pogodaapp.forecast.SunLight
import io.github.dumahuch.pogodaapp.home.HomeUiState
import io.github.dumahuch.pogodaapp.sky.Moon
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.LocalScreenClock
import io.github.dumahuch.pogodaapp.ui.components.FitText
import io.github.dumahuch.pogodaapp.ui.components.LineIcons
import io.github.dumahuch.pogodaapp.ui.components.LocalGlass
import io.github.dumahuch.pogodaapp.ui.components.OnGlass
import io.github.dumahuch.pogodaapp.ui.components.bottomContentPadding
import io.github.dumahuch.pogodaapp.ui.components.scrollEdgeFade
import io.github.dumahuch.pogodaapp.ui.components.systemButtonsHeight
import io.github.dumahuch.pogodaapp.ui.forecast.PageTitle
import io.github.dumahuch.pogodaapp.ui.forecast.clockText
import io.github.dumahuch.pogodaapp.ui.forecast.dayName
import io.github.dumahuch.pogodaapp.ui.forecast.fullDate
import io.github.dumahuch.pogodaapp.ui.forecast.percentText
import io.github.dumahuch.pogodaapp.ui.home.StateCard
import io.github.dumahuch.pogodaapp.ui.metric.DaysCard
import io.github.dumahuch.pogodaapp.ui.metric.columnWidth
import io.github.dumahuch.pogodaapp.ui.metric.longestWord
import io.github.dumahuch.pogodaapp.ui.metric.weekDayColumn
import io.github.dumahuch.pogodaapp.ui.metric.weekHeadStyle
import io.github.dumahuch.pogodaapp.ui.metric.widestText
import io.github.dumahuch.pogodaapp.ui.pages.SourceNote
import io.github.dumahuch.pogodaapp.ui.pogodaText
import io.github.dumahuch.pogodaapp.ui.sky.ReportSkyScroll
import io.github.dumahuch.pogodaapp.weather.Forecast
import io.github.dumahuch.pogodaapp.weather.Place
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

/**
 * Страница «Солнце и Луна» (шаг В, 21.11.2026, макет https://claude.ai/artifact/1nRbyKdjC7NTVMDYS1g1B3). Открывается
 * нажатием на плитку «Подробно», закрывается жестом «назад». Версия 3 после разбора Димы: Солнце (кривая пути, световой
 * день, полдень и длина теней), свет для съёмки (полоса суток, «Утро / Вечер», события света по порядку, облака в золотой
 * час), куда смотреть (стороны восхода и заката солнца и луны), Луна, 7 дней.
 * Нажатие на день в списке показывает его выше. Солнце и луна считаются на телефоне, облака берутся из прогноза.
 */
@Composable
fun SunMoonScreen(state: HomeUiState.Content, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val forecast = state.forecast
    val place = state.place
    val zone = forecast.zone
    val clock = LocalScreenClock.current
    val now = remember(forecast) { clock() }
    val today = remember(forecast, now) { now.atZone(zone).toLocalDate() }
    // Свет суток со вчера (разница длины дня) до седьмого дня (ночь последнего дня кончается завтра).
    val days = remember(place, zone, today) {
        (-1L..DAYS_SHOWN.toLong()).associate { offset ->
            val date = today.plusDays(offset)
            date to SunLight.day(date, zone, place.latitude, place.longitude)
        }
    }
    val dates = remember(today) { (0L until DAYS_SHOWN).map { today.plusDays(it) } }
    var chosen by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    val date = LocalDate.ofEpochDay(chosen).takeIf { it in dates } ?: today
    val locale = LocalLocale.current.platformLocale
    val dayNames = stringArrayResource(R.array.days_short).toList()
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    ReportSkyScroll(scroll)
    Column(
        modifier
            .fillMaxSize()
            .statusBarsPadding()
            .scrollEdgeFade(scroll, under = systemButtonsHeight())
            .verticalScroll(scroll),
    ) {
        PageTitle(
            stringResource(R.string.tile_sun_moon),
            "${dayName(date, dayNames)}, ${fullDate(date, locale)}",
            Modifier.padding(start = 20.dp, top = 12.dp, end = 20.dp),
        )
        Spacer(Modifier.height(12.dp))
        val side = Modifier.padding(horizontal = 20.dp)
        val day = days[date]
        if (day == null) {
            StateCard(
                icon = LineIcons.Grid,
                title = stringResource(R.string.details_missing_title),
                text = stringResource(R.string.details_missing_text),
                buttonLabel = stringResource(R.string.retry),
                onButton = onRetry,
                modifier = side,
            )
        } else {
            val ctx = SunMoonContext(place, forecast, zone, now, today, date, days)
            val moon = remember(ctx.date, place, zone) { moonDay(ctx) }
            OnGlass(LocalGlass.current) {
                Column(side, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SunCard(ctx, day)
                    LightCard(ctx, day)
                    MoonCard(ctx, moon)
                    WeekCard(ctx, dates) { picked ->
                        chosen = picked.toEpochDay()
                        scope.launch { scroll.animateScrollTo(0) }
                    }
                    SourceNote(stringResource(R.string.sun_moon_note))
                }
            }
        }
        Spacer(Modifier.height(bottomContentPadding()))
    }
}

/** Общие данные карточек: место, прогноз, «сейчас», выбранный день и свет суток по датам. */
internal class SunMoonContext(
    val place: Place,
    val forecast: Forecast,
    val zone: ZoneId,
    val now: Instant,
    val today: LocalDate,
    val date: LocalDate,
    val days: Map<LocalDate, SunDay>,
) {
    val isToday: Boolean get() = date == today
}

private const val DAYS_SHOWN = 7

/** «3 ч 12 мин» или «45 мин». */
@Composable
internal fun durationText(duration: Duration): String {
    val minutes = duration.toMinutes().coerceAtLeast(0)
    return if (minutes >= 60) {
        stringResource(R.string.hours_minutes, (minutes / 60).toInt(), (minutes % 60).toInt())
    } else {
        stringResource(R.string.minutes_only, minutes.toInt())
    }
}

/**
 * Список «7 дней»: подписи столбцов стоят над своими столбцами (как в строках: колонка дня, зазор 8 dp); восход и закат с
 * длиной дня, начало вечернего золотого часа (цветом текста с 0.8.148) и облака в нём, освещённость луны в процентах.
 */
@Composable
private fun WeekCard(ctx: SunMoonContext, dates: List<LocalDate>, onSelect: (LocalDate) -> Unit) {
    val palette = LocalPogodaPalette.current
    val header = weekHeadStyle()
    val rows = dates.map { date ->
        val day = ctx.days[date]
        val golden = day?.eveningGolden
        val clouds = golden?.let { spanClouds(ctx.forecast, it) }
        val phase = remember(date, ctx.zone) { Moon.phaseAt(date.atTime(21, 0).atZone(ctx.zone).toInstant()) }
        WeekRow(
            sun = "${day?.sunrise?.let { clockText(it, ctx.zone) } ?: "–"} – ${day?.sunset?.let { clockText(it, ctx.zone) } ?: "–"}",
            daylight = day?.daylight?.let { durationText(it) },
            golden = golden?.let { clockText(it.from, ctx.zone) } ?: "–",
            clouds = clouds?.let { stringResource(R.string.sun_moon_days_clouds, percentText(it.percent)) },
            moon = percentText(phase.percent),
        )
    }
    val sunHead = stringResource(R.string.week_sun)
    val goldenHead = stringResource(R.string.golden_hour)
    val moonHead = stringResource(R.string.moon_title)
    val sunStyle = pogodaText(14.5f, 600, tabular = true)
    val goldenColumn = maxOf(
        columnWidth(rows.map { it.golden }, pogodaText(15f, 700, tabular = true), goldenHead, GOLDEN_COLUMN),
        widestText(rows.mapNotNull { it.clouds }, pogodaText(11f, 500, tabular = true)),
    )
    val moonColumn = columnWidth(rows.map { it.moon }, pogodaText(12.5f, 600, tabular = true), moonHead, MOON_COLUMN)
    DaysCard(
        dates = dates,
        today = ctx.today,
        selected = ctx.date,
        onSelect = onSelect,
        middleMin = maxOf(widestText(rows.map { it.sun }, sunStyle), longestWord(listOf(sunHead), header)),
        endWidth = goldenColumn + 8.dp + moonColumn,
        legend = { below ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.Bottom) {
                if (!below) {
                    Spacer(Modifier.width(weekDayColumn()))
                    FitText(sunHead, header, Modifier.weight(1f), maxLines = 2)
                }
                FitText(goldenHead, header.copy(textAlign = TextAlign.End), Modifier.width(goldenColumn), maxLines = 2)
                FitText(moonHead, header.copy(textAlign = TextAlign.Center), Modifier.width(moonColumn), maxLines = 2)
            }
        },
        middle = { index, modifier ->
            Column(modifier) {
                Text(rows[index].sun, style = sunStyle, maxLines = 1)
                rows[index].daylight?.let { Text(it, style = pogodaText(11f, 500, color = palette.ink2)) }
            }
        },
    ) { index ->
        val row = rows[index]
        Column(Modifier.width(goldenColumn), horizontalAlignment = Alignment.End) {
            Text(row.golden, style = pogodaText(15f, 700, tabular = true), maxLines = 1)
            row.clouds?.let { Text(it, style = pogodaText(11f, 500, color = palette.ink2, tabular = true), maxLines = 1) }
        }
        Text(row.moon, style = pogodaText(12.5f, 600, color = palette.ink2, tabular = true), modifier = Modifier.width(moonColumn), textAlign = TextAlign.Center, maxLines = 1)
    }
}

/** Тексты строки дня: заранее, чтобы ширины столбцов считались по ним же. */
private class WeekRow(val sun: String, val daylight: String?, val golden: String, val clouds: String?, val moon: String)

/** Ширины столбцов «7 дней»: золотой час и луна (колонка дня как в [DaysCard]). */
private val GOLDEN_COLUMN = 56.dp
private val MOON_COLUMN = 36.dp
