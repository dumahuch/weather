package io.github.dumahuch.pogodaapp.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.ShootingEvent
import io.github.dumahuch.pogodaapp.forecast.SunLight
import io.github.dumahuch.pogodaapp.forecast.sentenceCase
import io.github.dumahuch.pogodaapp.sky.Moon
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.components.FitText
import io.github.dumahuch.pogodaapp.ui.components.LEVEL_PILL_FILL
import io.github.dumahuch.pogodaapp.ui.components.LEVEL_PILL_LINE
import io.github.dumahuch.pogodaapp.ui.components.LocalGlass
import io.github.dumahuch.pogodaapp.ui.components.OnGlass
import io.github.dumahuch.pogodaapp.ui.components.glassCard
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.forecast.clockText
import io.github.dumahuch.pogodaapp.ui.forecast.percentText
import io.github.dumahuch.pogodaapp.ui.largeFont
import io.github.dumahuch.pogodaapp.ui.pogodaText
import io.github.dumahuch.pogodaapp.ui.sunmoon.BellCurve
import io.github.dumahuch.pogodaapp.ui.sunmoon.MoonGlyph
import io.github.dumahuch.pogodaapp.ui.sunmoon.SunMoonColors
import io.github.dumahuch.pogodaapp.ui.sunmoon.durationText
import io.github.dumahuch.pogodaapp.ui.sunmoon.rgb
import io.github.dumahuch.pogodaapp.ui.surfaceNested
import io.github.dumahuch.pogodaapp.weather.Forecast
import io.github.dumahuch.pogodaapp.weather.Place
import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Плитка «Солнце и Луна» на «Подробно» (0.8.77, макет https://claude.ai/artifact/1nRbyKdjC7NTVMDYS1g1B3): справа вверху
 * ближайшее событие для съёмки (синий час, золотой час, восход, закат), «До заката …» (ночью «До восхода …»), кривая пути
 * в общем стиле графиков, восход, длина дня и закат, строка луны. Нажатие открывает страницу «Солнце и Луна».
 * Солнце и луна считаются на телефоне ([SunLight], [Moon]). В полярный день и полярную ночь кривой нет.
 */
@Composable
internal fun SunMoonTile(place: Place, forecast: Forecast, now: Instant, fit: ArcFit, onOpen: () -> Unit, modifier: Modifier = Modifier) = OnGlass(LocalGlass.current) {
    val palette = LocalPogodaPalette.current
    val zone = forecast.zone
    val date = remember(now, zone) { now.atZone(zone).toLocalDate() }
    val days = remember(place, zone, date) {
        (-1L..1L).map { SunLight.day(date.plusDays(it), zone, place.latitude, place.longitude) }
    }
    val (yesterday, today, tomorrow) = days
    val run = remember(days, now) { SunLight.run(now, yesterday, today, tomorrow) }
    val next = remember(days, now) { SunLight.nextShootingEvent(now, today) ?: SunLight.nextShootingEvent(now, tomorrow) }
    val dash = "–"
    val large = largeFont()
    Column(
        modifier
            .glassCard(RoundedCornerShape(24.dp), LocalGlass.current)
            .focusRing(RoundedCornerShape(Radius.Large))
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.sun_moon_open), onClick = onOpen)
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // Метка ближайшего события справа от заголовка; если рядом им тесно (узкое окно, крупный шрифт), под ним.
        val title = stringResource(R.string.tile_sun_moon)
        val titleStyle = pogodaText(12.5f, 700, color = palette.ink2)
        if (next == null) {
            Text(title, style = titleStyle)
        } else {
            SideOrBelow(belowAtEnd = false) {
                Text(title, style = titleStyle)
                ShootingChip(next.first, clockText(next.second, zone))
            }
        }
        val big = when {
            run == null -> stringResource(if (today.noonElevation > 0) R.string.sun_moon_polar_day else R.string.sun_moon_polar_night)
            run.daytime -> stringResource(R.string.sun_moon_until_sunset, durationText(Duration.between(now, run.to)))
            else -> stringResource(R.string.sun_moon_until_sunrise, durationText(Duration.between(now, run.to)))
        }
        // Длинная немецкая строка («Sonnenaufgang in 11 Std. 48 Min.») переносится по словам, а не обрезается (17.12.2026).
        FitText(big, pogodaText(22f, 300, lineHeight = 1.15f), maxLines = if (large) 3 else 2)
        if (run != null) {
            val density = LocalDensity.current
            val sizing = if (fit.forcedPx >= 0) {
                Modifier.fillMaxWidth().height(with(density) { fit.forcedPx.toDp() })
            } else {
                Modifier.fillMaxWidth().aspectRatio(ARC_ASPECT)
            }
            BellCurve(
                run.fraction.toFloat(),
                run.daytime,
                sizing.onSizeChanged {
                    fit.current = it.height
                    fit.natural = (it.width / ARC_ASPECT).roundToInt()
                },
            )
        } else {
            Spacer(Modifier.height(8.dp))
        }
        val rise = stringResource(R.string.sunrise) to (today.sunrise?.let { clockText(it, zone) } ?: dash)
        val daylight = stringResource(R.string.tile_daylight) to (today.daylight?.let { durationText(it) } ?: dash)
        val set = stringResource(R.string.sunset) to (today.sunset?.let { clockText(it, zone) } ?: dash)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // Три колонки, только если они помещаются целиком; иначе (крупный шрифт, узкое окно, длинные немецкие
            // подписи) три строки «название … значение»: колонки слипались и обрезались («Untergang», 17.12.2026).
            val measurer = rememberTextMeasurer()
            val columnsPx = listOf(rise, daylight, set).sumOf { (label, value) ->
                maxOf(measurer.measure(label, timeLabelStyle()).size.width, measurer.measure(value, timeValueStyle()).size.width)
            } + 2 * with(LocalDensity.current) { SIDE_GAP.roundToPx() }
            if (large || columnsPx > constraints.maxWidth) {
                Column { listOf(rise, daylight, set).forEach { (label, value) -> TimeLine(label, value) } }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TimeColumn(rise.first, rise.second, Alignment.Start)
                    TimeColumn(daylight.first, daylight.second, Alignment.CenterHorizontally)
                    TimeColumn(set.first, set.second, Alignment.End)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        MoonRow(place, forecast, now)
    }
}

@Composable
private fun shootingText(event: ShootingEvent, time: String): String = stringResource(
    when (event) {
        ShootingEvent.BlueHour -> R.string.shoot_blue
        ShootingEvent.GoldenHour -> R.string.shoot_golden
        ShootingEvent.Sunrise -> R.string.shoot_sunrise
        ShootingEvent.Sunset -> R.string.shoot_sunset
    },
    time,
)

/** Метка ближайшего события для съёмки (синий час, золотой час, восход, закат): синий час синий, остальное цвета солнца. */
@Composable
private fun ShootingChip(event: ShootingEvent, time: String) {
    val tint = rgb(if (event == ShootingEvent.BlueHour) SunMoonColors.BLUE else SunMoonColors.SUN)
    Text(
        shootingText(event, time),
        style = pogodaText(11.5f, 700),
        maxLines = 2,
        modifier = Modifier
            .background(tint.copy(alpha = LEVEL_PILL_FILL), RoundedCornerShape(Radius.Small))
            .border(1.dp, tint.copy(alpha = LEVEL_PILL_LINE), RoundedCornerShape(Radius.Small))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/**
 * Строка «название … значение» для крупного шрифта: значение целиком справа. Если рядом со значением название
 * поместилось бы только с разрывом слова («Светово / й день», окно 320 dp, шрифт 2,0), значение уходит строкой ниже.
 */
@Composable
private fun TimeLine(label: String, value: String) {
    val palette = LocalPogodaPalette.current
    SideOrBelow(belowAtEnd = true, Modifier.padding(vertical = 2.dp)) {
        Text(label, style = timeLabelStyle().copy(color = palette.ink2))
        Text(value, style = timeValueStyle(), maxLines = 1, softWrap = false)
    }
}

/**
 * Два элемента в строку: первый слева, второй справа. Если рядом со вторым первый поместился бы только с разрывом слова,
 * второй уходит строкой ниже (к правому краю при [belowAtEnd], иначе к левому). Решает ширина окна и шрифт, а не модель.
 */
@Composable
private fun SideOrBelow(belowAtEnd: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier.fillMaxWidth()) { measurables, constraints ->
        val width = constraints.maxWidth
        val second = measurables[1].measure(Constraints(maxWidth = width))
        val room = width - second.width - SIDE_GAP.roundToPx()
        val side = room > 0 && measurables[0].minIntrinsicWidth(Constraints.Infinity) <= room
        val first = measurables[0].measure(Constraints(maxWidth = if (side) room else width))
        val gap = SIDE_GAP.roundToPx() / 2
        val height = if (side) maxOf(first.height, second.height) else first.height + gap + second.height
        layout(width, height) {
            if (side) {
                first.place(0, (height - first.height) / 2)
                second.place(width - second.width, (height - second.height) / 2)
            } else {
                first.place(0, 0)
                second.place(if (belowAtEnd) width - second.width else 0, first.height + gap)
            }
        }
    }
}

/** Промежуток между элементами строки [SideOrBelow]. */
private val SIDE_GAP = 8.dp

@Composable
private fun TimeColumn(label: String, value: String, alignment: Alignment.Horizontal) {
    val palette = LocalPogodaPalette.current
    Column(horizontalAlignment = alignment) {
        Text(label, style = timeLabelStyle().copy(color = palette.ink2), maxLines = 1)
        Text(value, style = timeValueStyle(), maxLines = 1)
    }
}

/** Подпись под кривой («Восход»). */
private fun timeLabelStyle() = pogodaText(11.5f, 600)

/** Время под кривой («8:26»). */
private fun timeValueStyle() = pogodaText(17f, 500, lineHeight = 1.3f, tabular = true)

/** Фаза луны рисунком, освещённость и время восхода и захода в хронологическом порядке, стрелка «открыть». */
@Composable
private fun MoonRow(place: Place, forecast: Forecast, now: Instant) {
    val zone = forecast.zone
    val palette = LocalPogodaPalette.current
    val phase = remember(now) { Moon.phaseAt(now) }
    val events = remember(forecast, place, now) {
        Moon.eventsOn(now.atZone(zone).toLocalDate(), zone, place.latitude, place.longitude)
    }
    val phaseName = stringArrayResource(R.array.moon_phases)[phase.name.ordinal]
    val percent = percentText(phase.percent)
    val times = listOfNotNull(
        events.rise?.let { it to stringResource(R.string.moonrise_at, clockText(it, zone)) },
        events.set?.let { it to stringResource(R.string.moonset_at, clockText(it, zone)) },
    ).sortedBy { it.first }.map { it.second }
    Row(
        Modifier
            .fillMaxWidth()
            .background(palette.surfaceNested(), RoundedCornerShape(Radius.Medium))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MoonGlyph(phase.illumination, litOnRight = phase.waxing == (place.latitude >= 0), modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.moon_phase_percent, phaseName, percent), style = pogodaText(13.5f, 600, lineHeight = 1.3f))
            if (times.isNotEmpty()) {
                val style = pogodaText(12.5f, 500, color = palette.ink2, lineHeight = 1.35f)
                val locale = LocalLocale.current.platformLocale
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val measurer = rememberTextMeasurer()
                    val text = moonTimesText(times, locale) { measurer.measure(it, style, softWrap = false).size.width <= constraints.maxWidth }
                    Text(text, style = style)
                }
            }
        }
    }
}

/**
 * Восход и заход луны: одной строкой через « · », а если она не входит ([fits]), каждое событие своей строкой с заглавной;
 * не входит и она одна (крупный шрифт, узкое окно), время уходит ниже слов. Строка начинается с заглавной, продолжение
 * после « · » остаётся строчным (единое правило регистра).
 */
internal fun moonTimesText(parts: List<String>, locale: Locale, fits: (String) -> Boolean): String {
    val oneLine = parts.mapIndexed { index, part -> if (index == 0) sentenceCase(part, locale) else part }.joinToString(" · ")
    if (fits(oneLine)) return oneLine
    return parts.joinToString("\n") { part ->
        val line = sentenceCase(part, locale)
        val cut = line.lastIndexOf(' ')
        if (cut < 0 || fits(line)) line else line.substring(0, cut) + "\n" + line.substring(cut + 1)
    }
}

/** Пропорции кривой на плитке (ширина к высоте) до подгонки под экран. */
private const val ARC_ASPECT = 320f / 84f

/**
 * Высота кривой, которую плитка «Подробно» подгоняет под остаток экрана (с 0.4.4). Кривая сообщает сюда свою нынешнюю и
 * естественную (по ширине) высоту, а страница по запасу высоты окна задаёт [forcedPx]: пока он не задан, кривая естественная.
 */
@Stable
internal class ArcFit {
    var natural by mutableIntStateOf(0)
    var current by mutableIntStateOf(0)
    var forcedPx by mutableIntStateOf(NOT_FORCED)

    companion object {
        const val NOT_FORCED = -1
    }
}
