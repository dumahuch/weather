package io.github.dumahuch.pogodaapp.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.AirDay
import io.github.dumahuch.pogodaapp.forecast.Pollutant
import io.github.dumahuch.pogodaapp.forecast.continuationCase
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.components.FitText
import io.github.dumahuch.pogodaapp.ui.components.LevelPill
import io.github.dumahuch.pogodaapp.ui.dataEdge
import io.github.dumahuch.pogodaapp.ui.details.PollenDots
import io.github.dumahuch.pogodaapp.ui.forecast.clockText
import io.github.dumahuch.pogodaapp.ui.forecast.dayName
import io.github.dumahuch.pogodaapp.ui.metric.DaysCard
import io.github.dumahuch.pogodaapp.ui.metric.columnWidth
import io.github.dumahuch.pogodaapp.ui.metric.longestWord
import io.github.dumahuch.pogodaapp.ui.metric.pillWidth
import io.github.dumahuch.pogodaapp.ui.metric.widestText
import io.github.dumahuch.pogodaapp.ui.pogodaText
import io.github.dumahuch.pogodaapp.ui.sunmoon.Card
import io.github.dumahuch.pogodaapp.ui.sunmoon.CardTitle
import io.github.dumahuch.pogodaapp.weather.AirLevel
import io.github.dumahuch.pogodaapp.weather.PollenForecast
import io.github.dumahuch.pogodaapp.weather.PollenKind
import io.github.dumahuch.pogodaapp.weather.PollenLevel
import java.time.LocalDate
import kotlin.math.roundToInt

/** Шкала полукруга воздуха: EAQI 0…100, ступени EEA через каждые 20. */
internal val AirBands = listOf(0.2f, 0.4f, 0.6f, 0.8f, 1f)

internal fun airFraction(eaqi: Int): Float = (eaqi / 100f).coerceIn(0f, 1f)

internal fun airColor(eaqi: Int): Color = AirColors[AirLevel.of(eaqi).ordinal]

/** Полоса вещества доходит до 140 % нормы: дальше всё равно «выше нормы». */
private const val SHARE_TOP = 1.4f
private const val AIR_DAYS = 5

@Composable
internal fun AirPage(ctx: PageState) {
    val air = ctx.content.airQuality
    val levels = stringArrayResource(R.array.air_levels)
    val words = stringArrayResource(R.array.pg_pollutant_words)
    val names = stringArrayResource(R.array.pg_pollutant_names)
    val locale = LocalLocale.current.platformLocale
    val hours = air?.hours.orEmpty()
    val todayShares = remember(air, ctx.today) {
        Pollutant.entries.mapNotNull { p -> AirDay.daily(hours, ctx.today, ctx.zone, p)?.let { p to it / p.guideline } }.toMap()
    }
    val main = AirDay.main(todayShares)
    NowCard(
        title = stringResource(R.string.now),
        value = air?.eaqi?.toString() ?: "–",
        unit = air?.let { stringResource(R.string.air_unit) },
        word = air?.let { levels[it.level.ordinal] },
        note = when {
            air == null -> stringResource(R.string.air_no_data)
            main != null -> stringResource(R.string.pg_air_main, continuationCase(words[main.ordinal], locale))
            else -> null
        },
        symbol = { air?.let { StepGauge(airFraction(it.eaqi), AirBands, AirColors) } },
    )
    if (air != null && hours.isNotEmpty()) {
        val dates = remember(air, ctx.today) { AirDay.dates(hours, ctx.zone, ctx.today).take(AIR_DAYS) }
        val date = if (ctx.date in dates) ctx.date else ctx.today
        val daily = remember(air, date) { Pollutant.entries.mapNotNull { p -> AirDay.daily(hours, date, ctx.zone, p)?.let { p to it } } }
        if (daily.isNotEmpty()) SubstancesCard(daily, names, words)

        val day = remember(air, date) { hours.filter { it.time.atZone(ctx.zone).toLocalDate() == date } }
        val values = remember(day) { byHour(day, ctx.zone, { it.time }) { h -> h.eaqi?.toDouble() } }
        if (values.any { it != null }) {
            val legend = AirLevel.entries.take(4).map { level ->
                Triple(Mark.Square, AirColors[level.ordinal], continuationCase(levels[level.ordinal], locale))
            } + forecastMark(date == ctx.today)
            val unit = stringResource(R.string.air_unit)
            fun text(v: Double) = "$unit ${v.roundToInt()} · ${continuationCase(levels[AirLevel.of(v.roundToInt()).ordinal], locale)}"
            ChartCard(hourlyTitle(ctx), legend) {
                HourBars(
                    values = values,
                    nowIndex = if (date == ctx.today) nowSlot(ctx) else null,
                    colorOf = { airColor(it.roundToInt()) },
                    describe = { v, _ -> text(v) },
                    brief = ::text,
                    extremeLabel = stringResource(R.string.pg_peak_worst),
                    scaleMax = AIR_SCALE,
                )
            }
        }
        if (dates.size >= 2) {
            val worst = dates.map { AirDay.worstHour(hours, it, ctx.zone) }
            val worstTexts = worst.map { it?.eaqi?.toString() ?: "–" }
            val timeTexts = worst.map { hour -> hour?.let { clockText(it.time, ctx.zone) } ?: "" }
            val unitHead = stringResource(R.string.air_unit)
            val timeColumn = maxOf(TIME_COLUMN, widestText(timeTexts, pogodaText(12.5f, 600, tabular = true)))
            val worstColumn = columnWidth(worstTexts, pogodaText(15f, 700, tabular = true), unitHead, WORST_COLUMN)
            DaysCard(
                dates = dates,
                today = ctx.today,
                selected = date,
                onSelect = ctx.onSelect,
                middleMin = pillWidth(worst.mapNotNull { hour -> hour?.eaqi?.let { levels[AirLevel.of(it).ordinal] } }),
                endWidth = timeColumn + 8.dp + worstColumn,
                title = stringResource(R.string.pg_days_worst),
                // «Худший час» это название блока, а не подпись столбца (Дима 26.11): над столбцами только единица числа.
                legend = { WeekHeader("", unitHead, null, worstColumn, 0.dp, beforeRight = timeColumn) },
                // Одна строка, как слева: плашка, время худшего часа, число (Дима 26.11: время под плашкой и под числом
                // выглядело неряшливо; таблица из колонок). На тесном окне плашка уходит под строку целиком.
                middle = { index, modifier ->
                    val value = worst[index]?.eaqi
                    if (value != null) {
                        LevelPill(levels[AirLevel.of(value).ordinal], airColor(value), modifier)
                    } else {
                        Text("–", style = pogodaText(14f, 700), modifier = modifier, maxLines = 1)
                    }
                },
            ) { index ->
                Text(
                    timeTexts[index],
                    style = pogodaText(12.5f, 600, color = LocalPogodaPalette.current.ink2, tabular = true),
                    modifier = Modifier.width(timeColumn),
                    textAlign = TextAlign.End,
                    maxLines = 1,
                )
                Text(worstTexts[index], style = pogodaText(15f, 700, tabular = true), modifier = Modifier.width(worstColumn), textAlign = TextAlign.End, maxLines = 1)
            }
            // Время часа берётся из модели: точность около двух часов (Дима 27.11), поэтому оговорка неяркой строкой под карточкой.
            SourceNote(stringResource(R.string.pg_air_time_note))
        }
    }
    SourceNote(stringResource(R.string.pg_air_note))
}

/** Наименьший верх шкалы штрихов EAQI: до «удовлетворительного» хороший воздух не выглядит плохим. */
private const val AIR_SCALE = 40.0
private val WORST_COLUMN = 32.dp

/** Колонка времени худшего часа левее числа. */
private val TIME_COLUMN = 44.dp

/** Цвет доли нормы: до нормы зелёный, от нормы красный (черта нормы на полосе та же граница). */
private fun shareColor(share: Double): Color = if (share < 1.0) AirColors[0] else AirColors[4]

/**
 * Вещества за сутки против норм ВОЗ: название, полоса доли нормы с чертой нормы, «N % нормы», значение «из нормы». Когда
 * длинное название («Stickstoffdioxid», крупный шрифт) не оставляет полосе места, она идёт строкой ниже.
 */
@Composable
private fun SubstancesCard(daily: List<Pair<Pollutant, Double>>, names: Array<String>, words: Array<String>) {
    val palette = LocalPogodaPalette.current
    Card {
        CardTitle(stringResource(R.string.pg_substances))
        MapLegend(
            listOf(
                Triple(Mark.Line, AirColors[0], stringResource(R.string.pg_legend_day_mean)),
                Triple(Mark.Tick, palette.ink, stringResource(R.string.pg_legend_who)),
            ),
            Modifier.padding(top = 8.dp, bottom = 4.dp),
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val measurer = rememberTextMeasurer()
            val nameStyle = pogodaText(14f, 700)
            val wordStyle = pogodaText(11f, 500, color = palette.ink2)
            val longest = with(LocalDensity.current) {
                daily.flatMap { (pollutant, _) ->
                    words[pollutant.ordinal].split(' ').map { measurer.measure(it, wordStyle).size.width } +
                        measurer.measure(names[pollutant.ordinal], nameStyle).size.width
                }.maxOfOrNull { it }?.toDp() ?: 0.dp
            }
            val nameColumn = maxOf(NAME_COLUMN, longest)
            // Под полосой стоит «587 % des WHO-Richtwerts»: уже самого длинного слова этой строки колонка не бывает.
            val shares = daily.map { (pollutant, value) -> stringResource(R.string.pg_of_norm, (value / pollutant.guideline * 100).roundToInt()) }
            val barMin = maxOf(BAR_MIN, longestWord(shares, wordStyle))
            val inOneRow = nameColumn + VALUE_COLUMN + barMin + 16.dp <= maxWidth
            Column(Modifier.fillMaxWidth()) {
                daily.forEach { (pollutant, value) ->
                    val share = value / pollutant.guideline
                    val name: @Composable (Modifier) -> Unit = { modifier ->
                        Column(modifier) {
                            Text(names[pollutant.ordinal], style = nameStyle)
                            Text(words[pollutant.ordinal], style = wordStyle)
                        }
                    }
                    val bar: @Composable (Modifier) -> Unit = { modifier ->
                        Column(modifier) {
                            ShareBar(share)
                            Text(
                                stringResource(R.string.pg_of_norm, (share * 100).roundToInt()),
                                style = pogodaText(11f, 600, color = palette.ink2, tabular = true),
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.glassLine))
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics(mergeDescendants = true) {}) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 32.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (inOneRow) {
                                name(Modifier.width(nameColumn))
                                bar(Modifier.weight(1f))
                            } else {
                                name(Modifier.weight(1f))
                            }
                            Column(Modifier.widthIn(min = VALUE_COLUMN), horizontalAlignment = Alignment.End) {
                                Text(value.roundToInt().toString(), style = pogodaText(15f, 700, tabular = true), maxLines = 1)
                                Text(
                                    stringResource(R.string.pg_ugm3),
                                    style = pogodaText(11f, 500, color = palette.ink2, tabular = true),
                                    maxLines = 1,
                                )
                            }
                        }
                        if (!inOneRow) bar(Modifier.fillMaxWidth().padding(top = 4.dp))
                    }
                }
            }
        }
    }
}

private val NAME_COLUMN = 92.dp
private val VALUE_COLUMN = 58.dp
private val BAR_MIN = 96.dp

@Composable
private fun ShareBar(share: Double) {
    val palette = LocalPogodaPalette.current
    BoxWithConstraints(Modifier.fillMaxWidth().height(12.dp)) {
        val track = RoundedCornerShape(3.dp)
        Box(Modifier.align(Alignment.CenterStart).fillMaxWidth().height(6.dp).background(palette.ink.copy(alpha = 0.1f), track))
        val fraction = (share.toFloat() / SHARE_TOP).coerceIn(0.02f, 1f)
        Box(Modifier.align(Alignment.CenterStart).width(maxWidth * fraction).height(6.dp).background(shareColor(share), track).border(1.dp, palette.dataEdge(shareColor(share)), track))
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = maxWidth / SHARE_TOP - 1.dp)
                .size(width = 2.dp, height = 12.dp)
                .background(palette.ink, RoundedCornerShape(1.dp)),
        )
    }
}

// ---------------------------------------------------------------- пыльца

/** Самый сильный вид на день (при равенстве по [PollenForecast.DISPLAY_PRIORITY]); пусто, если нагрузки нет нигде. */
internal fun strongest(day: Map<PollenKind, PollenLevel>?): Pair<PollenKind, PollenLevel>? =
    PollenForecast.DISPLAY_PRIORITY.mapNotNull { kind -> day?.get(kind)?.let { kind to it } }
        .filter { it.second.halves > 0 }
        .maxByOrNull { it.second }

private const val POLLEN_MORE = 2
private val POLLEN_DAY_COLUMN = 64.dp

/** Самый узкий столбец дня: три кружка уровня с просветом. */
private val POLLEN_DAY_MIN = 44.dp

@Composable
internal fun PollenPage(ctx: PageState, alertKinds: Set<PollenKind>) {
    val pollen = ctx.content.pollen
    val kinds = stringArrayResource(R.array.pollen_kinds)
    val levels = stringArrayResource(R.array.pollen_levels)
    val locale = LocalLocale.current.platformLocale
    val today = pollen?.on(ctx.today)
    val top = strongest(today)
    val more = today.orEmpty().filter { it.value.halves > 0 && it.key != top?.first }
        .entries.sortedByDescending { it.value }.take(POLLEN_MORE)
        .joinToString(", ") { continuationCase(kinds[it.key.ordinal], locale) }
    NowCard(
        title = stringResource(R.string.now),
        value = when {
            today == null -> "–"
            top == null -> stringResource(R.string.pg_pollen_none)
            else -> kinds[top.first.ordinal]
        },
        unit = null,
        word = when {
            today == null -> null
            top == null -> null
            else -> levels[top.second.halves]
        },
        note = when {
            today == null -> stringResource(R.string.air_no_data)
            more.isNotEmpty() -> stringResource(R.string.pg_pollen_more, more)
            else -> null
        },
        symbol = { if (top != null) PollenDots(top.second, levels[top.second.halves], Modifier.padding(top = 12.dp, end = 8.dp)) },
    )
    if (pollen != null && today != null) {
        val dates = (0L until PollenForecast.DAYS_COVERED).map { ctx.today.plusDays(it) }
        // Сверху виды из уведомлений, дальше по нагрузке сегодня, при равенстве по частоте аллергена.
        val order = PollenForecast.DISPLAY_PRIORITY.sortedWith(
            compareByDescending<PollenKind> { it in alertKinds }.thenByDescending { today[it]?.halves ?: 0 },
        )
        PollenGrid(pollen, dates, order, alertKinds)
    }
    SourceNote(stringResource(R.string.pg_pollen_note))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PollenGrid(pollen: PollenForecast, dates: List<LocalDate>, order: List<PollenKind>, alertKinds: Set<PollenKind>) {
    val palette = LocalPogodaPalette.current
    val kinds = stringArrayResource(R.array.pollen_kinds)
    val levels = stringArrayResource(R.array.pollen_levels)
    val dayNames = stringArrayResource(R.array.days_short).toList()
    val locale = LocalLocale.current.platformLocale
    val heads = dates.mapIndexed { i, date ->
        when (i) {
            0 -> stringResource(R.string.today)
            1 -> stringResource(R.string.pg_tomorrow)
            else -> dayName(date, dayNames)
        }
    }
    val days = dates.map { pollen.on(it) }
    val inAlertsText = stringResource(R.string.pg_in_alerts)
    val noDataText = stringResource(R.string.air_no_data)
    Card {
        CardTitle(stringResource(R.string.pg_days_3))
        FlowRow(Modifier.padding(top = 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(2, 4, 6).forEach { halves ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    PollenDots(PollenLevel(halves), levels[halves])
                    Text(continuationCase(levels[halves], locale), style = pogodaText(11f, 600, color = palette.ink2), maxLines = 1)
                }
            }
        }
        // Название слева и три дня справа, пока слова помещаются целиком; иначе название своей строкой, дни под ним.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val measurer = rememberTextMeasurer()
            val headStyle = pogodaText(11.5f, 600, color = palette.ink2)
            val kindStyle = pogodaText(14f, 600)
            val (head, name) = with(LocalDensity.current) {
                heads.maxOf { measurer.measure(it, headStyle).size.width }.toDp() to
                    order.maxOf { measurer.measure(kinds[it.ordinal], kindStyle).size.width }.toDp()
            }
            val dayMin = maxOf(POLLEN_DAY_MIN, head)
            val inOneRow = name + dayMin * heads.size <= maxWidth
            val dayColumns = if (inOneRow) {
                val each = minOf(maxOf(POLLEN_DAY_COLUMN, dayMin), (maxWidth - name) / heads.size)
                List(heads.size) { each }
            } else {
                // Название своей строкой: дни делят всю ширину, и «Tomorrow» получает больше, чем «Fri».
                val needed = heads.map { maxOf(POLLEN_DAY_MIN, widestText(listOf(it), headStyle)) }
                val spare = (maxWidth - needed.fold(0.dp) { sum, width -> sum + width }) / heads.size
                needed.map { (it + spare).coerceAtLeast(0.dp) }
            }
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (inOneRow) Box(Modifier.weight(1f))
                    heads.forEachIndexed { i, head ->
                        FitText(head, headStyle.copy(textAlign = TextAlign.Center), Modifier.width(dayColumns[i]), maxLines = 1)
                    }
                }
                order.forEach { kind ->
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.glassLine))
                    // Диктору строка читается целиком вместе с днями: «Берёза, в уведомлениях: сегодня нет, завтра нет, вт нет».
                    val rowSpoken = buildString {
                        append(kinds[kind.ordinal])
                        if (kind in alertKinds) append(", ").append(inAlertsText)
                        heads.forEachIndexed { i, head ->
                            append(if (i == 0) ": " else ", ")
                            val level = days[i]?.get(kind)
                            append(head).append(' ').append(if (level != null) continuationCase(levels[level.halves], locale) else noDataText)
                        }
                    }
                    val cells: @Composable RowScope.() -> Unit = {
                        days.forEachIndexed { i, day ->
                            Box(Modifier.width(dayColumns[i]), contentAlignment = Alignment.Center) {
                                val level = day?.get(kind)
                                if (level != null) {
                                    PollenDots(level, levels[level.halves])
                                } else {
                                    Text("–", style = pogodaText(13f, 600, color = palette.ink2))
                                }
                            }
                        }
                    }
                    // Пометка «в уведомлениях» идёт под всей строкой: в столбце названия она не помещалась (24.12.2026).
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .padding(vertical = 4.dp)
                            .semantics(mergeDescendants = true) { contentDescription = rowSpoken },
                        verticalArrangement = Arrangement.Center,
                    ) {
                        if (inOneRow) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(kinds[kind.ordinal], style = kindStyle, modifier = Modifier.weight(1f))
                                cells()
                            }
                        } else {
                            Text(kinds[kind.ordinal], style = kindStyle)
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, content = cells)
                        }
                        if (kind in alertKinds) {
                            Text(stringResource(R.string.pg_in_alerts), style = pogodaText(11f, 500, color = palette.ink2))
                        }
                    }
                }
            }
        }
    }
}
