package io.github.dumahuch.pogodaapp.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.booleanResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.PressureUnits
import io.github.dumahuch.pogodaapp.forecast.RainIntensity
import io.github.dumahuch.pogodaapp.forecast.continuationCase
import io.github.dumahuch.pogodaapp.home.HourPanel
import io.github.dumahuch.pogodaapp.home.temperatureText
import io.github.dumahuch.pogodaapp.ui.CaptionTints
import io.github.dumahuch.pogodaapp.ui.DataHue
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.components.FIT_MIN_SCALE
import io.github.dumahuch.pogodaapp.ui.components.FitText
import io.github.dumahuch.pogodaapp.ui.components.ICON_FILL_ALPHA
import io.github.dumahuch.pogodaapp.ui.components.LineIcon
import io.github.dumahuch.pogodaapp.ui.components.LineIconView
import io.github.dumahuch.pogodaapp.ui.components.LineIcons
import io.github.dumahuch.pogodaapp.ui.components.RowLine
import io.github.dumahuch.pogodaapp.ui.components.breakableAtHyphens
import io.github.dumahuch.pogodaapp.ui.forecast.hourClockText
import io.github.dumahuch.pogodaapp.ui.forecast.percentText
import io.github.dumahuch.pogodaapp.ui.metric.widestText
import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.HourPoint
import java.time.ZoneId
import kotlin.math.roundToInt

/** Выбранный час с его панелью; [point] и [panel] есть всегда вместе. */
class HourSelection(val point: HourPoint, val panel: HourPanel)

/**
 * Куда «Главная» узнаёт высоту панели и ленты: [now] сколько занимает панель сейчас (растёт и сжимается вместе с анимацией),
 * [target] сколько займёт, когда анимация кончится (0 у свёрнутой). По ним главный блок сразу берёт конечный размер и
 * плавно приходит к нему за то же время, что панель раскрывается, и страница не вылезает за экран посреди анимации.
 * [stripLag] на сколько пикселей сама лента ещё выше или ниже своей конечной высоты.
 */
internal class HourPanelReport(val now: (Int) -> Unit, val target: (Int) -> Unit, val stripLag: (Int) -> Unit)

/** Пусто там, где высоту панели сообщать некому (подробности дня: страница прокручивается). */
internal val LocalHourPanelReport = staticCompositionLocalOf<HourPanelReport?> { null }

/** Последний показанный выбор: при сворачивании панель плавно исчезает с прежним текстом, а не пустой. */
private class LastSelection {
    var value: HourSelection? = null
}

/**
 * Панель под лентой часов: раскрывается плавно, при смене часа меняет текст на месте, при сворачивании не прыгает.
 * Всё, что ниже панели, сдвигается вместе с её высотой.
 */
@Composable
fun HourPanelHost(selection: HourSelection?, zone: ZoneId, modifier: Modifier = Modifier) {
    val last = remember { LastSelection() }
    if (selection != null) last.value = selection
    val report = LocalHourPanelReport.current
    var natural by remember { mutableIntStateOf(0) }
    val open = selection != null
    LaunchedEffect(open, natural) { report?.target?.invoke(if (open) natural else 0) }
    DisposableEffect(report) {
        onDispose {
            report?.now?.invoke(0)
            report?.target?.invoke(0)
        }
    }
    AnimatedVisibility(
        visible = open,
        modifier = modifier.onSizeChanged { report?.now?.invoke(it.height) },
        enter = expandVertically(tween(PANEL_MS)) + fadeIn(tween(PANEL_MS)),
        exit = shrinkVertically(tween(PANEL_MS)) + fadeOut(tween(PANEL_MS * 3 / 4)),
    ) {
        Column(Modifier.onSizeChanged { natural = it.height }) {
            last.value?.let { HourPanelContent(it, zone) }
        }
    }
}

/** Столько же, сколько главный блок меняет размер ([GROW_MS] в HomeMiddle): оба идут по одной кривой. */
internal const val PANEL_MS = 300

/**
 * Содержимое панели (макет, доска 2): слева в заголовке час и погода, справа осадки с вероятностью; под чертой два ровных
 * столбца, сверху то, что человек чувствует: температура, влажность и точка росы слева, ветер, порывы и давление справа.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HourPanelContent(selection: HourSelection, zone: ZoneId) {
    val palette = LocalPogodaPalette.current
    val point = selection.point
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = PANEL_TEXT_INSET, end = PANEL_TEXT_INSET, top = 10.dp, bottom = 12.dp + HourBodyInset)
            .animateContentSize(tween(PANEL_MS)),
    ) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.hour_panel_header, hourClockText(point.time.atZone(zone).hour), hourConditionText(point)),
                style = TextRole.value(),
                modifier = Modifier.padding(end = 12.dp),
            )
            val amount = hourAmountText(point) ?: stringResource(R.string.pg_rain_dry)
            Text(
                listOfNotNull(amount, point.precipitationProbability?.let(::percentText)).joinToString(", "),
                style = TextRole.body(palette.ink2),
            )
        }
        RowLine(Modifier.padding(top = 6.dp))
        PanelColumns(feelsItems(selection.panel), windItems(selection.panel))
    }
}

/** Погода часа продолжением строки: «пасмурно», а у дождя и с силой: «слабый дождь». */
@Composable
private fun hourConditionText(point: HourPoint): String {
    val locale = LocalLocale.current.platformLocale
    return when {
        point.drizzle && point.condition == Condition.Rain -> continuationCase(stringResource(R.string.wx_drizzle), locale)
        point.condition == Condition.Rain -> stringArrayResource(R.array.rain_named)[RainIntensity.ofMmPerHour(point.precipitationMm).ordinal]
        else -> continuationCase(conditionName(point.condition), locale)
    }
}

/** Левый столбец: «ощущается как», влажность, точка росы. */
@Composable
private fun feelsItems(panel: HourPanel): List<PanelItem> = listOfNotNull(
    panel.feelsLikeC?.let { PanelItem(stringResource(R.string.feels_like), temperatureText(it), LineIcons.Thermometer, DataHue.Temperature) },
    panel.humidityPercent?.let { PanelItem(stringResource(R.string.tile_humidity), percentText(it), LineIcons.Drop, DataHue.Humidity, level = it / 100f) },
    panel.dewPointC?.let { PanelItem(stringResource(R.string.hour_dew_point), temperatureText(it), LineIcons.Droplets, DataHue.Humidity) },
)

/** Правый столбец: ветер с направлением, порывы (если о них стоит сказать), давление. */
@Composable
private fun windItems(panel: HourPanel): List<PanelItem> {
    val kmh = stringResource(R.string.kmh_unit)
    val directions = stringArrayResource(R.array.wind_directions)
    val calm = stringArrayResource(R.array.beaufort_names)[0]
    val locale = LocalLocale.current.platformLocale
    return listOfNotNull(
        panel.windKmh?.let { speed ->
            val from = panel.windFrom?.let { continuationCase(directions[it.ordinal], locale) }
            val text = if (panel.windStep == 0) calm else listOfNotNull("$speed\u00A0$kmh", from).joinToString(", ")
            PanelItem(stringResource(R.string.tile_wind_now), text, LineIcons.Wind, DataHue.Wind)
        },
        panel.gustKmh?.let { PanelItem(stringResource(R.string.hour_gusts), stringResource(R.string.metric_up_to, "$it\u00A0$kmh"), LineIcons.Gust, DataHue.Wind) },
        panel.pressureHpa?.let {
            val shown = PressureUnits.shown(it, booleanResource(R.bool.pressure_mmhg)).roundToInt()
            PanelItem(stringResource(R.string.tile_pressure), "$shown\u00A0${stringResource(R.string.pressure_unit)}", LineIcons.Gauge, DataHue.Pressure)
        },
    )
}

/** Ячейка панели: подпись, значение, значок и цвет показателя. */
private class PanelItem(val label: String, val value: String, val icon: LineIcon, val hue: DataHue, val level: Float? = null)

/**
 * Два столбца. Правый начинается чуть левее середины; когда ему тесно («15 км/ч, северо-западный»), он берёт место у
 * левого, а когда тесно обоим (крупный шрифт, узкое окно), ячейки встают одним столбцом.
 */
@Composable
private fun PanelColumns(left: List<PanelItem>, right: List<PanelItem>) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val leftNeeds = panelWidth(left) + COLUMN_GAP
    val rightNeeds = panelWidth(right)
    val leftWidth = maxOf(leftNeeds, minOf(maxWidth * LEFT_SHARE, maxWidth - rightNeeds))
    // Правое значение может чуть сжаться ([FitText]), но не до самого предела: запас на округление шрифта.
    if (left.isNotEmpty() && right.isNotEmpty() && leftWidth + rightNeeds * (FIT_MIN_SCALE + 0.05f) > maxWidth) {
        Column { (left + right).forEach { PanelCell(it, Modifier.fillMaxWidth(), maxLines = 2) } }
        return@BoxWithConstraints
    }
    Column {
        for (row in 0 until maxOf(left.size, right.size)) {
            Row(Modifier.fillMaxWidth()) {
                Box(Modifier.width(leftWidth)) { left.getOrNull(row)?.let { PanelCell(it, Modifier.padding(end = COLUMN_GAP)) } }
                Box(Modifier.weight(1f)) { right.getOrNull(row)?.let { PanelCell(it, Modifier) } }
            }
        }
    }
}

/** Ширина столбца: самое широкое значение или подпись со значком; 1 dp на дробную ширину букв. */
@Composable
private fun panelWidth(items: List<PanelItem>): Dp =
    maxOf(widestText(items.map { it.value }, TextRole.value()), widestText(items.map { it.label }, TextRole.caption()) + ICON_SIZE + ICON_GAP) + 1.dp

@Composable
private fun PanelCell(item: PanelItem, modifier: Modifier, maxLines: Int = 1) {
    val palette = LocalPogodaPalette.current
    Column(modifier.padding(top = ROW_GAP).semantics(mergeDescendants = true) {}) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ICON_GAP)) {
            LineIconView(
                item.icon,
                ICON_SIZE,
                CaptionTints.icon(palette.ink, palette.smoke, item.hue, palette.infoBackdrop),
                strokeWidth = 2.1f,
                fillAlpha = ICON_FILL_ALPHA,
                level = item.level,
            )
            Text(item.label, style = TextRole.caption(palette.ink2))
        }
        FitText(item.value.breakableAtHyphens(), TextRole.value(), maxLines = maxLines)
    }
}

private val ICON_SIZE = 14.dp
private val ICON_GAP = 6.dp

/** Доля ширины у левого столбца, пока места хватает обоим. */
private const val LEFT_SHARE = 0.47f
private val COLUMN_GAP = 12.dp

/**
 * Промежуток между рядами ячеек. Панель вместе с лентой и сжатым верхним блоком должна помещаться над панелью вкладок
 * без прокрутки (Дима, 25.11.2026: порывы уходили под панель вкладок).
 */
private val ROW_GAP = 6.dp

/** Текст панели на 16 dp внутри светлой фигуры, а фигура на 8 dp внутри карточки. */
private val PANEL_TEXT_INSET = 16.dp + HourBodyInset
