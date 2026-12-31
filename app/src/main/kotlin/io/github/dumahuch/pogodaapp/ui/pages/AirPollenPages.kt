package io.github.dumahuch.pogodaapp.ui.pages

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.AirDay
import io.github.dumahuch.pogodaapp.forecast.Pollutant
import io.github.dumahuch.pogodaapp.forecast.continuationCase
import io.github.dumahuch.pogodaapp.forecast.sentenceCase
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.components.FitText
import io.github.dumahuch.pogodaapp.ui.components.LevelWord
import io.github.dumahuch.pogodaapp.ui.components.RowLine
import io.github.dumahuch.pogodaapp.ui.dataEdge
import io.github.dumahuch.pogodaapp.ui.details.PollenDots
import io.github.dumahuch.pogodaapp.ui.drawGlowBar
import io.github.dumahuch.pogodaapp.ui.forecast.clockText
import io.github.dumahuch.pogodaapp.ui.forecast.dayName
import io.github.dumahuch.pogodaapp.ui.forecast.fullDate
import io.github.dumahuch.pogodaapp.ui.forecast.hourClockText
import io.github.dumahuch.pogodaapp.ui.forecast.shortDate
import io.github.dumahuch.pogodaapp.ui.metric.DaysCard
import io.github.dumahuch.pogodaapp.ui.metric.columnWidth
import io.github.dumahuch.pogodaapp.ui.metric.levelWidth
import io.github.dumahuch.pogodaapp.ui.metric.longestWord
import io.github.dumahuch.pogodaapp.ui.metric.widestText
import io.github.dumahuch.pogodaapp.ui.sunmoon.Card
import io.github.dumahuch.pogodaapp.ui.sunmoon.CardTitle
import io.github.dumahuch.pogodaapp.weather.AirLevel
import io.github.dumahuch.pogodaapp.weather.PollenForecast
import io.github.dumahuch.pogodaapp.weather.PollenKind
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
    val dates = remember(air, ctx.today) { AirDay.dates(hours, ctx.zone, ctx.today).take(AIR_DAYS) }
    val date = if (ctx.date in dates) ctx.date else ctx.today
    val isToday = date == ctx.today
    val day = remember(air, date) { hours.filter { it.time.atZone(ctx.zone).toLocalDate() == date } }
    val values = remember(day) { byHour(day, ctx.zone, { it.time }) { h -> h.eaqi?.toDouble() } }
    val worstHour = remember(air, date) { AirDay.worstHour(hours, date, ctx.zone) }
    // У сегодняшнего дня индекс «сейчас», у другого его худший час, как в списке дней.
    val eaqi = if (isToday) air?.eaqi else worstHour?.eaqi
    val shares = remember(air, date) {
        Pollutant.entries.mapNotNull { p -> AirDay.daily(hours, date, ctx.zone, p)?.let { p to it / p.guideline } }.toMap()
    }
    val main = AirDay.main(shares)
    NowCard(
        title = dayCardTitle(isToday),
        value = eaqi?.toString() ?: "–",
        unit = eaqi?.let { stringResource(R.string.air_unit) },
        word = eaqi?.let { levels[AirLevel.of(it).ordinal] },
        note = when {
            air == null -> stringResource(R.string.air_no_data)
            !isToday -> worstHour?.let {
                stringResource(R.string.pg_peak_worst) + " " + stringResource(R.string.metric_at, clockText(it.time, ctx.zone))
            }
            main != null -> stringResource(R.string.pg_air_main, continuationCase(words[main.ordinal], locale))
            else -> null
        },
        wordDot = eaqi?.let { airColor(it) },
        symbol = eaqi?.let { index -> { StepGauge(airFraction(index), AirBands, AirColors) } },
    ) {
        if (values.any { it != null }) AirHours(ctx, date, values, levels)
    }
    if (air != null && hours.isNotEmpty()) {
        val daily = remember(air, date) { Pollutant.entries.mapNotNull { p -> AirDay.daily(hours, date, ctx.zone, p)?.let { p to it } } }
        if (daily.isNotEmpty()) SubstancesCard(daily, names, words)

        if (dates.size >= 2) {
            val worst = dates.map { AirDay.worstHour(hours, it, ctx.zone) }
            val worstTexts = worst.map { it?.eaqi?.toString() ?: "–" }
            val timeTexts = worst.map { hour -> hour?.let { clockText(it.time, ctx.zone) } ?: "" }
            val unitHead = stringResource(R.string.air_unit)
            val timeColumn = maxOf(TIME_COLUMN, widestText(timeTexts, TextRole.caption()))
            val worstColumn = columnWidth(worstTexts, TextRole.strong(), unitHead, WORST_COLUMN)
            DaysCard(
                dates = dates,
                today = ctx.today,
                selected = date,
                onSelect = ctx.onSelect,
                middleMin = levelWidth(worst.mapNotNull { hour -> hour?.eaqi?.let { levels[AirLevel.of(it).ordinal] } }),
                endWidth = timeColumn + 8.dp + worstColumn,
                title = stringResource(R.string.pg_days_worst),
                // «Худший час» это название блока, а не подпись столбца (Дима 26.11): над столбцами только единица числа.
                legend = { WeekHeader("", unitHead, null, worstColumn, 0.dp, beforeRight = timeColumn) },
                // Одна строка, как слева: слово ступени, время худшего часа, число (Дима 26.11: время под словом и под числом
                // выглядело неряшливо; таблица из колонок). На тесном окне слово уходит под строку целиком.
                middle = { index, modifier ->
                    val value = worst[index]?.eaqi
                    if (value != null) {
                        LevelWord(levels[AirLevel.of(value).ordinal], airColor(value), modifier)
                    } else {
                        Text("–", style = TextRole.strong(), modifier = modifier, maxLines = 1)
                    }
                },
            ) { index ->
                Text(
                    timeTexts[index],
                    style = TextRole.caption(LocalPogodaPalette.current.ink2),
                    modifier = Modifier.width(timeColumn),
                    textAlign = TextAlign.End,
                    maxLines = 1,
                )
                Text(worstTexts[index], style = TextRole.strong(), modifier = Modifier.width(worstColumn), textAlign = TextAlign.End, maxLines = 1)
            }
            // Время часа берётся из модели: точность около двух часов (Дима 27.11), поэтому оговорка неяркой строкой под карточкой.
            SourceNote(stringResource(R.string.pg_air_time_note))
        }
    }
    SourceNote(stringResource(R.string.pg_air_note))
}

/** Ступени, которые называет легенда столбиков: от низкой до самой высокой за день, не меньше трёх. */
private const val AIR_LEGEND_MIN = 3

/** Часы воздуха в той же карточке, что и число: черта, «По часам», ступени и столбики. */
@Composable
private fun AirHours(ctx: PageState, date: LocalDate, values: List<Double?>, levels: Array<String>) {
    val locale = LocalLocale.current.platformLocale
    val isToday = date == ctx.today
    val unit = stringResource(R.string.air_unit)
    val at = stringResource(R.string.metric_at, HOUR_MARK)
    CardDivider()
    CardHeader(if (isToday) stringResource(R.string.hourly_title) else hourlyTitle(ctx), forecastMark(isToday))
    val highest = AirLevel.of(values.filterNotNull().max().roundToInt()).ordinal
    MapLegend(
        AirLevel.entries.take(maxOf(AIR_LEGEND_MIN, highest + 1)).map { level ->
            Triple(Mark.Dot, AirColors[level.ordinal], continuationCase(levels[level.ordinal], locale))
        },
        Modifier.fillMaxWidth().padding(top = 8.dp),
    )
    HourBars(
        values = values,
        nowIndex = if (isToday) nowSlot(ctx) else null,
        colorOf = { airColor(it.roundToInt()) },
        describe = { v -> "$unit ${v.roundToInt()}, ${continuationCase(levels[AirLevel.of(v.roundToInt()).ordinal], locale)}" },
        label = { v, hour -> "${v.roundToInt()} ${at.replace(HOUR_MARK, hourClockText(hour))}" },
        noData = stringResource(R.string.air_no_data),
        scaleMax = AIR_SCALE,
        modifier = Modifier.padding(top = 8.dp),
    )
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
        CardHeader(stringResource(R.string.pg_substances), listOf(Triple(Mark.Tick, palette.ink, stringResource(R.string.pg_legend_who))))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val measurer = rememberTextMeasurer()
            val nameStyle = TextRole.strong()
            val wordStyle = TextRole.caption(palette.ink2)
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
            val valueColumn = maxOf(VALUE_COLUMN, widestText(listOf(stringResource(R.string.pg_ugm3)), wordStyle))
            val inOneRow = nameColumn + valueColumn + barMin + 16.dp <= maxWidth
            Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                daily.forEachIndexed { index, (pollutant, value) ->
                    val share = value / pollutant.guideline
                    val name: @Composable (Modifier) -> Unit = { modifier ->
                        Column(modifier) {
                            // «Stickstoffdioxid» при крупном шрифте на узком окне чуть сжимается, а не рвётся.
                            FitText(names[pollutant.ordinal], nameStyle)
                            FitText(words[pollutant.ordinal], wordStyle)
                        }
                    }
                    val bar: @Composable (Modifier) -> Unit = { modifier ->
                        Column(modifier) {
                            ShareBar(share)
                            Text(
                                stringResource(R.string.pg_of_norm, (share * 100).roundToInt()),
                                style = TextRole.caption(palette.ink2),
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                    if (index > 0) RowLine()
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
                            Column(Modifier.widthIn(min = valueColumn), horizontalAlignment = Alignment.End) {
                                Text(value.roundToInt().toString(), style = TextRole.strong(), maxLines = 1)
                                Text(
                                    stringResource(R.string.pg_ugm3),
                                    style = TextRole.caption(palette.ink2),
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
    val color = shareColor(share)
    val edge = palette.dataEdge(color)
    Canvas(Modifier.fillMaxWidth().height(12.dp)) {
        val thickness = 6.dp.toPx()
        val top = (size.height - thickness) / 2
        drawRoundRect(palette.ink.copy(alpha = 0.12f), Offset(0f, top), Size(size.width, thickness), CornerRadius(thickness / 2))
        val width = size.width * (share.toFloat() / SHARE_TOP).coerceIn(0.02f, 1f)
        val brush = Brush.verticalGradient(listOf(lerp(color, Color.White, 0.28f), color), startY = top, endY = top + thickness)
        drawGlowBar(brush, color, edge, Offset(0f, top), Size(width.coerceAtLeast(thickness), thickness))
        val norm = size.width / SHARE_TOP
        drawLine(palette.ink, Offset(norm, 0f), Offset(norm, size.height), 2.dp.toPx(), StrokeCap.Round)
    }
}

// ---------------------------------------------------------------- пыльца

private const val POLLEN_MORE = 2
private val POLLEN_DAY_COLUMN = 64.dp

/** Просвет между подписями соседних дней. */
private val POLLEN_DAY_GAP = 8.dp

/** Самый узкий столбец дня: три кружка уровня с просветом. */
private val POLLEN_DAY_MIN = 44.dp

/** Одуванчик под снегом на карточке «пыльцы нет» (макет «Единый вид», доска 4). */
private val DANDELION_WIDTH = 96.dp
private val DANDELION_HEIGHT = 104.dp

@Composable
internal fun PollenPage(ctx: PageState, alertKinds: Set<PollenKind>) {
    val pollen = ctx.content.pollen
    val kinds = stringArrayResource(R.array.pollen_kinds)
    val levels = stringArrayResource(R.array.pollen_levels)
    val locale = LocalLocale.current.platformLocale
    val palette = LocalPogodaPalette.current
    val loaded = pollen?.loaded(ctx.today)
    val top = loaded?.firstOrNull()
    val more = loaded.orEmpty().drop(1).take(POLLEN_MORE).joinToString(", ") { continuationCase(kinds[it.first.ordinal], locale) }
    val clearUntil = pollen?.clearUntil(ctx.today)
    val nothing = loaded?.isEmpty() == true
    NowCard(
        title = stringResource(R.string.now),
        value = when {
            loaded == null -> "–"
            top == null -> stringResource(R.string.pg_pollen_none)
            else -> kinds[top.first.ordinal]
        },
        unit = null,
        word = top?.let { levels[it.second.halves] },
        note = when {
            loaded == null -> stringResource(R.string.air_no_data)
            // «Ни одного вида по пятницу, 25 декабря»: до какого дня подряд пыльцы нет.
            nothing && clearUntil != null && clearUntil > ctx.today -> stringResource(
                R.string.pg_pollen_clean,
                stringArrayResource(R.array.week_days_to)[clearUntil.dayOfWeek.value - 1],
                fullDate(clearUntil, locale),
            )
            nothing -> stringResource(R.string.pg_pollen_clean_today)
            more.isNotEmpty() -> stringResource(R.string.pg_pollen_more, more)
            else -> null
        },
        wordDot = top?.let { palette.warning },
        symbol = if (nothing) {
            {
                Image(painterResource(R.drawable.pollen_dandelion), null, Modifier.size(DANDELION_WIDTH, DANDELION_HEIGHT))
            }
        } else {
            null
        },
    ) {
        if (pollen != null && loaded != null) {
            val dates = (0L until PollenForecast.DAYS_COVERED).map { ctx.today.plusDays(it) }
            // Только виды с нагрузкой хоть в один из дней: сверху из уведомлений, дальше по нагрузке сегодня, при равенстве по частоте.
            val order = PollenForecast.DISPLAY_PRIORITY
                .filter { kind -> dates.any { (pollen.on(it)?.get(kind)?.halves ?: 0) > 0 } }
                .sortedWith(compareByDescending<PollenKind> { it in alertKinds }.thenByDescending { kind -> pollen.on(ctx.today)?.get(kind)?.halves ?: 0 })
            val absent = pollen.kinds.filter { it !in order }
            CardDivider()
            if (order.isEmpty()) {
                Text(stringResource(R.string.pg_pollen_checked), style = TextRole.captionStrong(palette.ink2))
                Text(
                    sentenceCase(pollen.kinds.joinToString(", ") { continuationCase(kinds[it.ordinal], locale) }, locale),
                    style = TextRole.body(),
                    modifier = Modifier.padding(top = 2.dp),
                )
            } else {
                PollenGrid(pollen, dates, order, alertKinds)
                if (absent.isNotEmpty()) {
                    RowLine(Modifier.padding(bottom = 8.dp))
                    Text(
                        stringResource(R.string.pg_pollen_none_today, absent.joinToString(", ") { continuationCase(kinds[it.ordinal], locale) }),
                        style = TextRole.caption(palette.ink2),
                    )
                }
            }
        }
    }
    SourceNote(stringResource(if (pollen != null && pollen.regionKey == null) R.string.pg_pollen_note_europe else R.string.pg_pollen_note))
}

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
    val numbers = dates.map { shortDate(it, locale) }
    val days = dates.map { pollen.on(it) }
    val inAlertsText = stringResource(R.string.pg_in_alerts)
    val noDataText = stringResource(R.string.air_no_data)
    val noneText = stringResource(R.string.pg_pollen_cell_none)
    val title = stringResource(R.string.pg_days_3)
    // Название слева и три дня справа, пока слова помещаются целиком; иначе название своей строкой, дни под ним.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val measurer = rememberTextMeasurer()
        val headStyle = TextRole.captionStrong()
        val dateStyle = TextRole.caption(palette.ink2)
        val kindStyle = TextRole.strong()
        val noteStyle = TextRole.caption(palette.ink2)
        val (head, name) = with(LocalDensity.current) {
            maxOf(heads.maxOf { measurer.measure(it, headStyle).size.width }, numbers.maxOf { measurer.measure(it, dateStyle).size.width }).toDp() to
                maxOf(
                    order.maxOf { measurer.measure(kinds[it.ordinal], kindStyle).size.width },
                    measurer.measure(title, TextRole.cardTitle(palette.ink2)).size.width,
                    if (alertKinds.isEmpty()) 0 else measurer.measure(inAlertsText, noteStyle).size.width,
                ).toDp()
        }
        val dayMin = maxOf(POLLEN_DAY_MIN, head + POLLEN_DAY_GAP)
        val inOneRow = name + dayMin * heads.size <= maxWidth
        // «Сегодня» и «Завтра» при крупном шрифте на узком окне не помещаются и в свою строку: тогда дни недели.
        var shown = heads
        val dayColumns = if (inOneRow) {
            val each = minOf(maxOf(POLLEN_DAY_COLUMN, dayMin), (maxWidth - name) / heads.size)
            List(heads.size) { each }
        } else {
            // Название своей строкой: дни делят всю ширину, и «Tomorrow» получает больше, чем «Fri».
            val needed: @Composable (List<String>) -> List<Dp> = { labels ->
                labels.indices.map {
                    maxOf(POLLEN_DAY_MIN, maxOf(widestText(listOf(labels[it]), headStyle), widestText(listOf(numbers[it]), dateStyle)) + POLLEN_DAY_GAP)
                }
            }
            var widths = needed(heads)
            if (widths.fold(0.dp) { sum, width -> sum + width } > maxWidth) {
                shown = dates.map { dayName(it, dayNames) }
                widths = needed(shown)
            }
            val total = widths.fold(0.dp) { sum, width -> sum + width }
            // Не входят и так: ширины делятся в тех же долях, подписи чуть сжимаются, дата переносится.
            if (total > maxWidth) widths.map { maxWidth * (it / total) } else widths.map { it + (maxWidth - total) / heads.size }
        }
        Column(Modifier.fillMaxWidth()) {
            if (!inOneRow) CardTitle(title, Modifier.padding(bottom = 4.dp))
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
                if (inOneRow) CardTitle(title, Modifier.weight(1f))
                shown.forEachIndexed { i, head ->
                    Column(
                        Modifier.width(dayColumns[i]).padding(horizontal = POLLEN_DAY_GAP / 2).semantics(mergeDescendants = true) {},
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        FitText(head, headStyle.copy(textAlign = TextAlign.Center), maxLines = 1)
                        FitText(numbers[i], dateStyle.copy(textAlign = TextAlign.Center), maxLines = 2)
                    }
                }
            }
            order.forEachIndexed { index, kind ->
                if (index > 0) RowLine()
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
                val nameBlock: @Composable (Modifier) -> Unit = { modifier ->
                    Column(modifier) {
                        Text(kinds[kind.ordinal], style = kindStyle)
                        if (kind in alertKinds) Text(inAlertsText, style = noteStyle)
                    }
                }
                // Кружки только там, где нагрузка есть; иначе словом «нет».
                val cells: @Composable RowScope.() -> Unit = {
                    days.forEachIndexed { i, day ->
                        Box(Modifier.width(dayColumns[i]), contentAlignment = Alignment.Center) {
                            val level = day?.get(kind)
                            when {
                                level == null -> Text("–", style = noteStyle)
                                level.halves == 0 -> Text(noneText, style = noteStyle)
                                else -> PollenDots(level, levels[level.halves])
                            }
                        }
                    }
                }
                val row = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(vertical = 4.dp)
                    .semantics(mergeDescendants = true) { contentDescription = rowSpoken }
                if (inOneRow) {
                    Row(row, verticalAlignment = Alignment.CenterVertically) {
                        nameBlock(Modifier.weight(1f))
                        cells()
                    }
                } else {
                    Column(row, verticalArrangement = Arrangement.Center) {
                        nameBlock(Modifier)
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, content = cells)
                    }
                }
            }
        }
    }
}
