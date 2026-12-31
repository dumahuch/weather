package io.github.dumahuch.pogodaapp.ui.metric

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.home.RadarView
import io.github.dumahuch.pogodaapp.home.precipitationText
import io.github.dumahuch.pogodaapp.ui.components.Scene
import io.github.dumahuch.pogodaapp.ui.components.SceneAction
import io.github.dumahuch.pogodaapp.ui.components.SceneCard
import io.github.dumahuch.pogodaapp.ui.DataHue
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.drawGlowBar
import io.github.dumahuch.pogodaapp.ui.hue
import io.github.dumahuch.pogodaapp.ui.hueEdge
import io.github.dumahuch.pogodaapp.ui.forecast.axisClockText
import io.github.dumahuch.pogodaapp.ui.forecast.clockText
import io.github.dumahuch.pogodaapp.ui.sunmoon.Card
import io.github.dumahuch.pogodaapp.ui.sunmoon.CardTitle
import io.github.dumahuch.pogodaapp.weather.RadarFrame
import io.github.dumahuch.pogodaapp.weather.RadarStrip
import io.github.dumahuch.pogodaapp.weather.RainOutlook
import io.github.dumahuch.pogodaapp.weather.RainRules
import io.github.dumahuch.pogodaapp.weather.RainSoon
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * «Ближайшие 2 часа» (решение Димы 22.11.2026): радар DWD над местом, кадры по пять минут столбиками цвета силы и фраза
 * «Дождь начнётся примерно через N мин». Только сегодня и только в Германии (радар DWD); вне Германии карточки нет.
 * Пока радар грузится, место под карточку уже занято, чтобы страница не прыгала. Кадры общие с «Главной» ([RadarView]) и сдвигаются с
 * часами экрана [now]. Морось радар часто не видит: если она идёт сейчас ([drizzleNow]), сухой радар не пишет «без осадков».
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RadarCard(radar: RadarView, now: Instant, zone: ZoneId, drizzleNow: Boolean, onRetry: () -> Unit) {
    if (radar == RadarView.Outside) return
    if (radar == RadarView.Failed) {
        SceneCard(
            Scene.Radar,
            stringResource(R.string.radar_silent_title),
            stringResource(R.string.radar_silent_text),
            primary = SceneAction(stringResource(R.string.retry), onRetry),
        )
        return
    }
    val palette = LocalPogodaPalette.current
    val locale = LocalLocale.current.platformLocale
    // Сухо по радару: одна строка вместо карточки с пустыми столбиками (макет «Единый вид», доска 4). Морось радар часто
    // не видит, тогда карточка остаётся и говорит о ней.
    if (radar is RadarView.Ready && !drizzleNow && RadarStrip.of(radar.frames, now).let { it.isNotEmpty() && RadarStrip.isDry(it) } &&
        RainSoon.outlook(radar.frames, now, RadarStrip.SPAN, RainRules.RADAR_WET_MM) == RainOutlook.Dry
    ) {
        DryRadarLine()
        return
    }
    Card {
        // Источник не встаёт вплотную к заголовку: если рядом не входит, то строкой ниже.
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            CardTitle(stringResource(R.string.radar_title), Modifier.padding(end = 8.dp))
            Text(stringResource(R.string.radar_source), style = TextRole.caption(palette.ink2), maxLines = 1)
        }
        val (headline, note) = when (radar) {
            RadarView.Loading -> stringResource(R.string.radar_loading) to null
            is RadarView.Ready -> {
                val strip = RadarStrip.of(radar.frames, now)
                val spell = RadarStrip.spell(strip)
                val words = when (val outlook = RainSoon.outlook(radar.frames, now, RadarStrip.SPAN, RainRules.RADAR_WET_MM)) {
                    RainOutlook.Raining -> stringResource(R.string.radar_raining)
                    is RainOutlook.Starts -> if (outlook.inMinutes <= RainSoon.STEP.toMinutes()) {
                        stringResource(R.string.notify_rain_now)
                    } else {
                        stringResource(R.string.notify_rain_in, RainSoon.roundedMinutes(outlook.inMinutes))
                    }
                    RainOutlook.Dry -> stringResource(if (drizzleNow) R.string.radar_dry_drizzle else R.string.precip_today_none)
                    RainOutlook.Unknown -> stringResource(R.string.radar_silent_title)
                }
                words to spell?.let { stringResource(R.string.radar_until, clockText(it.end, zone), precipitationText(it.totalMm, locale)) }
            }
        }
        Text(headline, style = TextRole.value(), modifier = Modifier.padding(top = 8.dp))
        if (note != null) Text(note, style = TextRole.body(palette.ink2), modifier = Modifier.padding(top = 2.dp))
        if (radar is RadarView.Ready) {
            val strip = RadarStrip.of(radar.frames, now)
            if (strip.isNotEmpty()) {
                val dry = RadarStrip.isDry(strip)
                RadarBars(strip, locale, dry, Modifier.fillMaxWidth().height(RADAR_BARS_DP.dp).padding(top = 8.dp).clearAndSetSemantics { })
                RadarAxis(strip, zone)
            }
        }
    }
}

/** «Ближайшие 2 часа без осадков» и откуда это известно, в одну строку; не входит: источник строкой ниже. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DryRadarLine() {
    val palette = LocalPogodaPalette.current
    Card {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.radar_dry_line), style = TextRole.strong(), modifier = Modifier.padding(end = 8.dp))
            Text(stringResource(R.string.radar_source), style = TextRole.caption(palette.ink2), maxLines = 1)
        }
    }
}

/**
 * Столбики кадров: высота по силе (шкала не ниже [MIN_RADAR_SCALE] мм/ч, как у круга), цвет дождя; сухой кадр
 * черточкой. Верх шкалы подписан справа над тонкой линией, как у линий на страницах («1,5 мм/ч»).
 */
@Composable
private fun RadarBars(strip: List<RadarFrame>, locale: Locale, dry: Boolean, modifier: Modifier) {
    val palette = LocalPogodaPalette.current
    val measurer = rememberTextMeasurer()
    val max = maxOf(MIN_RADAR_SCALE, strip.maxOf { it.mmPerHour })
    val scale = "${precipitationText(max, locale)}\u00A0${stringResource(R.string.pg_mm_h)}"
    val scaleStyle = TextRole.caption(palette.ink2)
    val hue = palette.hue(DataHue.Rain)
    val edge = palette.hueEdge(hue)
    Canvas(modifier) {
        val slot = size.width / RadarStrip.FRAMES
        val bar = slot * BAR_SHARE
        val floor = 2.dp.toPx()
        val label = if (dry) null else measurer.measure(scale, scaleStyle)
        val top = label?.let { it.size.height + 2.dp.toPx() } ?: 0f
        val area = size.height - top
        if (label != null) {
            drawLine(palette.ink.copy(alpha = 0.12f), Offset(0f, top), Offset(size.width, top), 1.dp.toPx())
            drawText(label, topLeft = Offset(size.width - label.size.width, 0f))
        }
        strip.forEachIndexed { i, frame ->
            val x = i * slot + (slot - bar) / 2
            if (frame.mmPerHour < RainRules.RADAR_WET_MM) {
                drawRoundRect(palette.ink.copy(alpha = 0.22f), Offset(x, size.height - floor), Size(bar, floor), CornerRadius(floor / 2))
            } else {
                val h = maxOf(floor * 2, (frame.mmPerHour / max).toFloat().coerceAtMost(1f) * area)
                val at = Offset(x, size.height - h)
                drawGlowBar(Brush.verticalGradient(listOf(hue.from, hue.to), startY = at.y, endY = size.height), hue.from, edge, at, Size(bar, h))
            }
        }
    }
}

/** Подписи под столбиками: «сейчас» слева, часы через час и в конце окна. */
@Composable
private fun RadarAxis(strip: List<RadarFrame>, zone: ZoneId) {
    val style = TextRole.caption(LocalPogodaPalette.current.ink2)
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(stringResource(R.string.radar_axis_now), style = style, modifier = Modifier.weight(1f), maxLines = 1)
        strip.getOrNull(strip.size / 2)?.let {
            Text(axisClockText(it.time, zone), style = style, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1)
        }
        Text(axisClockText(strip.last().time, zone), style = style, modifier = Modifier.weight(1f), textAlign = TextAlign.End, maxLines = 1)
    }
}

private const val RADAR_BARS_DP = 64
private const val BAR_SHARE = 0.62f

/** Наименьший верх шкалы столбиков радара, мм/ч: слабый дождь не должен выглядеть ливнем (как у круга суток). */
private const val MIN_RADAR_SCALE = 1.5
