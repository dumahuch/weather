package io.github.dumahuch.pogodaapp.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.continuationCase
import io.github.dumahuch.pogodaapp.ui.AlertHue
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.components.FitText
import io.github.dumahuch.pogodaapp.ui.components.Glass
import io.github.dumahuch.pogodaapp.ui.components.LineIcon
import io.github.dumahuch.pogodaapp.ui.components.LineIconView
import io.github.dumahuch.pogodaapp.ui.components.LineIcons
import io.github.dumahuch.pogodaapp.ui.components.LocalGlass
import io.github.dumahuch.pogodaapp.ui.components.OnGlass
import io.github.dumahuch.pogodaapp.ui.components.glassButton
import io.github.dumahuch.pogodaapp.ui.components.glassWeatherInside
import io.github.dumahuch.pogodaapp.ui.components.glassWeatherOutside
import io.github.dumahuch.pogodaapp.ui.components.hazeCardBlur
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.forecast.clockText
import io.github.dumahuch.pogodaapp.ui.largeFont
import io.github.dumahuch.pogodaapp.ui.pogodaText
import io.github.dumahuch.pogodaapp.weather.AlertKind
import io.github.dumahuch.pogodaapp.weather.AlertLevel
import io.github.dumahuch.pogodaapp.weather.AlertWhen
import io.github.dumahuch.pogodaapp.weather.WeatherAlert
import java.time.Instant
import java.time.ZoneId

/** Промежуток между плашками предупреждений, как в макете. */
internal val AlertGap = 8.dp

/** Наименьшая высота плашки предупреждения (макет, доска 9) и строки «Ещё N». */
internal val AlertRowHeight = 54.dp
internal val AlertMoreHeight = 38.dp

private val AlertShape = RoundedCornerShape(16.dp)
private val MoreShape = RoundedCornerShape(Radius.Medium)

/**
 * Плашка уровней 3 и 4 гуще и с более заметной рамкой, чем 1 и 2 (макет, доска 9): доля цвета в заливке днём и ночью,
 * толщина рамки и её прозрачность.
 */
internal class PlateWeight(val dayFill: Float, val nightFill: Float, val line: Dp, val lineAlpha: Float)

private val LightPlate = PlateWeight(dayFill = 0.16f, nightFill = 0.22f, line = 1.2.dp, lineAlpha = 0.75f)
private val HeavyPlate = PlateWeight(dayFill = 0.24f, nightFill = 0.34f, line = 1.6.dp, lineAlpha = 1f)

internal fun plateWeight(level: AlertLevel): PlateWeight = if (level.number >= AlertLevel.Severe.number) HeavyPlate else LightPlate

/** Цвета уровня DWD (жёлтый, оранжевый, красный, фиолетовый). */
internal fun alertHue(level: AlertLevel): AlertHue = AlertHue.entries[level.number - 1]

private const val ICON_PLATE_FILL = 0.18f
private const val ICON_PLATE_STROKE = 1.8f
private val PlateIconSize = 26.dp

/** Значок на плашке: треугольник у уровней 1 и 2, восьмиугольник у 3 и 4 (как в макете). */
internal fun levelIcon(level: AlertLevel): LineIcon =
    if (level.number >= AlertLevel.Severe.number) LineIcons.Severe else LineIcons.Warning

/** У снега, льда и мороза и на плашке стоит снежинка: она одна во всех местах. */
internal fun AlertKind.isSnowflake(): Boolean = this == AlertKind.Snow || this == AlertKind.Frost || this == AlertKind.Ice

@Composable
internal fun alertTitle(kind: AlertKind): String = stringArrayResource(R.array.alert_kinds)[kind.ordinal]

@Composable
internal fun levelName(level: AlertLevel): String = stringArrayResource(R.array.alert_levels)[level.number - 1]

/** «Уровень 2, выраженная погода»: вторая строка плашки. */
@Composable
internal fun levelLine(level: AlertLevel): String = stringResource(R.string.alert_level_line, level.number, continuationCase(levelName(level), LocalLocale.current.platformLocale))

/** Подпись справа на плашке: «через 20 мин», «с 15:00», «завтра с 06:00», «до 06:00», «до пт 06:00»; пусто, если конец не известен. */
@Composable
internal fun alertWhenText(alert: WeatherAlert, now: Instant, zone: ZoneId): String {
    val label = alertWhenLabel(alert, now, zone, stringArrayResource(R.array.days_short)) ?: return ""
    return stringResource(label.res, *label.args)
}

/** Подпись времени предупреждения как ресурс строки и её аргументы: одна и та же для плашки и для уведомления. */
internal class AlertWhenLabel(val res: Int, vararg val args: Any)

/** Ресурс и аргументы подписи [alertWhenText]; [days] короткие названия дней «Пн…Вс». `null`, если конец не известен. */
internal fun alertWhenLabel(alert: WeatherAlert, now: Instant, zone: ZoneId, days: Array<String>): AlertWhenLabel? {
    fun dayName(at: Instant) = days[at.atZone(zone).dayOfWeek.value - 1]
    return when (val moment = AlertWhen.of(alert, now, zone)) {
        is AlertWhen.StartsIn -> AlertWhenLabel(R.string.alert_starts_in, moment.minutes)
        is AlertWhen.From -> when (moment.days) {
            0 -> AlertWhenLabel(R.string.alert_from, clockText(moment.at, zone))
            1 -> AlertWhenLabel(R.string.alert_from_tomorrow, clockText(moment.at, zone))
            else -> AlertWhenLabel(R.string.alert_from_day, clockText(moment.at, zone), dayName(moment.at))
        }
        is AlertWhen.Until -> when (moment.days) {
            0 -> AlertWhenLabel(R.string.alert_until, clockText(moment.at, zone))
            1 -> AlertWhenLabel(R.string.alert_until_tomorrow, clockText(moment.at, zone))
            else -> AlertWhenLabel(R.string.alert_until_day, clockText(moment.at, zone), dayName(moment.at))
        }
        AlertWhen.Ongoing -> null
    }
}

/**
 * Стекло плашки предупреждения: плоское и прозрачное, без тени и светлой кромки (решение Димы), с размытым фоном, поверх
 * стекла переход цвета уровня и тонкая рамка тем же переходом.
 * Плотность стекла берётся наибольшая из рассчитанных для карточек и для предупреждений: плашки лежат между полосой
 * предупреждений макета и лентой «По часам», и текст должен читаться на обеих.
 */
private fun Modifier.alertGlass(shape: Shape, glass: Glass, level: AlertLevel): Modifier {
    val palette = glass.palette
    val base = if (palette.glassAlert.alpha >= palette.glass.alpha) palette.glassAlert else palette.glass
    val pair = alertHue(level).plate(palette.smoke)
    val brush = Brush.horizontalGradient(listOf(pair.from, pair.to))
    val weight = plateWeight(level)
    return this
        .glassWeatherOutside(shape, glass)
        .clip(shape)
        .border(BorderStroke(weight.line, Brush.horizontalGradient(listOf(pair.from, pair.to).map { it.copy(alpha = weight.lineAlpha) })), shape)
        .hazeCardBlur(glass)
        .background(base, shape)
        .background(brush, shape, weight.dayFill + (weight.nightFill - weight.dayFill) * palette.smoke.coerceIn(0f, 1f))
        .glassWeatherInside(glass)
}

/**
 * Плашка предупреждения: значок уровня, справа от него две строки и время. Первая строка: название явления; вторая:
 * уровень на всю ширину текста (не сокращается из-за времени). Нажатие раскрывает плашку на месте (Дима 26.11, вместо
 * шторки): под строкой шкала уровня, период, район, оригинальный текст DWD и источник ([AlertDetails]); нажатие по
 * строке сворачивает. Раскрыта в [AlertsList] одна.
 */
@Composable
internal fun AlertCard(
    alert: WeatherAlert,
    area: String?,
    expanded: Boolean,
    now: Instant,
    zone: ZoneId,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onHeaderHeight: (Int) -> Unit = {},
    onOpenHeight: (Int) -> Unit = {},
) = OnGlass(LocalGlass.current) {
    val palette = LocalPogodaPalette.current
    val glass = LocalGlass.current
    val title = alertTitle(alert.kind)
    val level = levelLine(alert.level)
    val time = alertWhenText(alert, now, zone)
    val description = listOf(title, level, time).filter { it.isNotEmpty() }.joinToString(", ")
    val large = largeFont()
    Column(
        modifier
            .fillMaxWidth()
            .alertGlass(AlertShape, glass, alert.level),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = AlertRowHeight)
                .onSizeChanged { onHeaderHeight(it.height) }
                .focusRing(RoundedCornerShape(Radius.Medium))
                .clickable(onClick = onClick)
                .clearAndSetSemantics {
                    contentDescription = description
                    role = Role.Button
                }
                .padding(start = 15.dp, top = 6.dp, end = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LineIconView(
                if (alert.kind.isSnowflake()) LineIcons.Ice else levelIcon(alert.level),
                PlateIconSize,
                alertHue(alert.level).icon(palette.smoke),
                strokeWidth = ICON_PLATE_STROKE,
                fillAlpha = ICON_PLATE_FILL,
                glow = true,
            )
            val timeStyle = pogodaText(13f, 600, color = palette.ink, tabular = true)
            if (large) {
                // Крупный шрифт: заголовок и уровень переносятся, время отдельной строкой под ними (макет 11.12.2026).
                Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                    Text(title, style = pogodaText(15f, 600, color = palette.ink, lineHeight = 1.25f))
                    Text(level, style = pogodaText(12f, 500, color = palette.ink, lineHeight = 1.3f))
                    if (time.isNotEmpty()) Text(time, style = timeStyle)
                }
            } else {
                Column(Modifier.weight(1f)) {
                    Text(title, style = pogodaText(15f, 600, color = palette.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    // «Уровень 4, экстремальная непогода» рядом с длинным временем переносится, а не обрезается.
                    FitText(level, pogodaText(12f, 500, color = palette.ink))
                }
                // Время по центру плашки, на одной линии со значком, а не на строке заголовка (Дима 25.11.2026).
                if (time.isNotEmpty()) Text(time, style = timeStyle, maxLines = 1)
            }
        }
        // Подробности раскрываются и сворачиваются одинаково плавно: высота и прозрачность за [EXPAND_MS] (0.8.111;
        // раньше при сворачивании они пропадали сразу, а пустое место сжималось потом).
        AnimatedVisibility(expanded, enter = ExpandIn, exit = ExpandOut) {
            // Высота раскрытой части замеряется целиком (с полями), ещё до конца анимации: по ней «Главная» сразу
            // считает, насколько сжать верхний блок.
            Column(
                Modifier.onSizeChanged { onOpenHeight(it.height) }.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.glassLine))
                AlertDetails(alert, area, now, zone)
            }
        }
    }
}

/** Строка под списком: «Ещё N предупреждений» (раскрывает весь список) или «Свернуть». Материал кнопки, как в макете. */
@Composable
internal fun AlertMoreRow(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) = OnGlass(LocalGlass.current) {
    val palette = LocalPogodaPalette.current
    val glass = LocalGlass.current
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = AlertMoreHeight)
            .glassButton(MoreShape, glass)
            .focusRing(MoreShape)
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = text
                role = Role.Button
            }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text, style = pogodaText(13f, 600, color = palette.ink), maxLines = if (largeFont()) 2 else 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Список предупреждений на «Главной»: первые [shown] по порядку (самые серьёзные сверху) и, если [more], строка
 * «Ещё N», которая раскрывает весь список на месте; тогда внизу «Свернуть» ([onCollapse]). Раскрыта одна плашка
 * ([expandedId]); если она оказалась среди скрытых (открыта из уведомления), показывается весь список.
 */
@Composable
internal fun AlertsList(
    alerts: List<WeatherAlert>,
    shown: Int,
    more: Boolean,
    expandedId: String?,
    all: Boolean,
    area: String?,
    now: Instant,
    zone: ZoneId,
    onToggle: (String) -> Unit,
    onAll: () -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
    onRowHeight: (Int) -> Unit = {},
    onMoreHeight: (Int) -> Unit = {},
    onOpenHeight: (Int) -> Unit = {},
) {
    val hidden = expandedId != null && alerts.indexOfFirst { it.id == expandedId } >= shown
    val everything = all || hidden
    // Лишние строки и строка «Ещё N» не появляются и не пропадают рывком: каждая уезжает и гаснет сама за [EXPAND_MS],
    // промежуток между строками лежит внутри анимируемой части (иначе при сворачивании оставались бы пустые зазоры).
    Column(modifier.fillMaxWidth()) {
        alerts.forEachIndexed { index, alert ->
            AnimatedVisibility(everything || index < shown, enter = ExpandIn, exit = ExpandOut) {
                AlertCard(
                    alert = alert,
                    area = area,
                    expanded = alert.id == expandedId,
                    now = now,
                    zone = zone,
                    onClick = { onToggle(alert.id) },
                    modifier = Modifier.padding(top = if (index > 0) AlertGap else 0.dp),
                    onHeaderHeight = if (index == 0) onRowHeight else NoMeasure,
                    onOpenHeight = onOpenHeight,
                )
            }
        }
        val count = alerts.size - shown
        // Пока строка «Ещё N» уезжает, число в ней прежнее: раньше мелькало «Ещё 0 предупреждений» (23.12.2026).
        val hiddenCount = remember { LastCount() }
        if (count > 0) hiddenCount.value = count
        AnimatedVisibility(everything && count > 0, enter = ExpandIn, exit = ExpandOut) {
            AlertMoreRow(stringResource(R.string.alerts_collapse), onCollapse, Modifier.padding(top = AlertGap))
        }
        AnimatedVisibility(!everything && more && count > 0, enter = ExpandIn, exit = ExpandOut) {
            AlertMoreRow(
                pluralStringResource(R.plurals.alerts_more, hiddenCount.value, hiddenCount.value),
                onAll,
                Modifier.padding(top = AlertGap).onSizeChanged { onMoreHeight(it.height) },
            )
        }
    }
}

/** Последнее ненулевое число скрытых предупреждений (не состояние: читается в той же сборке, где пишется). */
private class LastCount(var value: Int = 0)

/** Высоту этой плашки никто не меряет. */
private val NoMeasure: (Int) -> Unit = {}

/** Сколько длится раскрытие и сворачивание. */
private const val EXPAND_MS = 300

internal val ExpandIn = fadeIn(tween(EXPAND_MS)) + expandVertically(tween(EXPAND_MS))
internal val ExpandOut = fadeOut(tween(EXPAND_MS)) + shrinkVertically(tween(EXPAND_MS))
