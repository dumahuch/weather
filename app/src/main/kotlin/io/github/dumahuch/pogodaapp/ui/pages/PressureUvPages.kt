package io.github.dumahuch.pogodaapp.ui.pages

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.booleanResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.PressureDay
import io.github.dumahuch.pogodaapp.forecast.PressureLevel
import io.github.dumahuch.pogodaapp.forecast.PressureTrend
import io.github.dumahuch.pogodaapp.forecast.PressureUnits
import io.github.dumahuch.pogodaapp.forecast.UvDay
import io.github.dumahuch.pogodaapp.forecast.UvLevel
import io.github.dumahuch.pogodaapp.forecast.continuationCase
import io.github.dumahuch.pogodaapp.forecast.sentenceCase
import io.github.dumahuch.pogodaapp.forecast.wholeWeek
import io.github.dumahuch.pogodaapp.ui.DataHue
import io.github.dumahuch.pogodaapp.ui.HuePair
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.components.LevelWord
import io.github.dumahuch.pogodaapp.ui.forecast.clockText
import io.github.dumahuch.pogodaapp.ui.forecast.dayName
import io.github.dumahuch.pogodaapp.ui.forecast.hourClockText
import io.github.dumahuch.pogodaapp.ui.forecast.uvLevelLabel
import io.github.dumahuch.pogodaapp.ui.hue
import io.github.dumahuch.pogodaapp.ui.metric.DayLevel
import io.github.dumahuch.pogodaapp.ui.metric.DaysCard
import io.github.dumahuch.pogodaapp.ui.metric.WeekLevelCard
import io.github.dumahuch.pogodaapp.ui.metric.columnWidth
import io.github.dumahuch.pogodaapp.ui.metric.levelWidth
import io.github.dumahuch.pogodaapp.ui.metric.longestWord
import io.github.dumahuch.pogodaapp.ui.metric.weekHeadStyle
import io.github.dumahuch.pogodaapp.weather.HourDetails
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

/** Часы суток [date] по порядку. */
internal fun hoursOn(details: List<HourDetails>, date: LocalDate, zone: ZoneId): List<HourDetails> =
    details.filter { it.time.atZone(zone).toLocalDate() == date }.sortedBy { it.time }

/** Значения по часу суток 0…23 (пусто, где часа нет; при переводе часов второй одинаковый час заменяет первый). */
internal fun <T> byHour(hours: List<T>, zone: ZoneId, time: (T) -> Instant, value: (T) -> Double?): List<Double?> {
    val slots = MutableList<Double?>(HOURS) { null }
    hours.forEach { slots[time(it).atZone(zone).hour] = value(it) }
    return slots
}

/** Номер часа «сейчас» на графике сегодняшнего дня, у другого дня пусто. */
internal fun nowSlot(ctx: PageState): Int? = if (ctx.isToday) ctx.now.atZone(ctx.zone).hour else null

/** Дни из прогноза, начиная с сегодня, у которых есть значение. */
private fun daysWith(ctx: PageState, max: Int, has: (HourDetails) -> Boolean): List<LocalDate> =
    ctx.forecast.hourDetails.filter(has).map { it.time.atZone(ctx.zone).toLocalDate() }
        .filter { !it.isBefore(ctx.today) }.distinct().sorted().take(max)

private const val WEEK_DAYS = 7

internal fun pressureLevelLabel(level: PressureLevel): Int = when (level) {
    PressureLevel.Low -> R.string.pressure_level_low
    PressureLevel.Normal -> R.string.pressure_level_normal
    PressureLevel.High -> R.string.pressure_level_high
}

internal fun trendLabel(trend: PressureTrend): Int = when (trend) {
    PressureTrend.Rising -> R.string.trend_rising
    PressureTrend.Steady -> R.string.trend_steady
    PressureTrend.Falling -> R.string.trend_falling
    PressureTrend.FallingFast -> R.string.trend_falling_fast
}

internal fun uvColor(index: Int): Color = UvColors[UvLevel.of(index).ordinal]

private const val MINUS = '−'

/** Заголовок карточки с числом: «Сейчас» у сегодняшнего дня, у другого «За день». */
@Composable
internal fun dayCardTitle(isToday: Boolean): String = stringResource(if (isToday) R.string.now else R.string.metric_day)

/** Легенда линии: «прошло» цветом линии и «прогноз» точками; у другого дня легенды нет (линия одна). */
@Composable
internal fun pastFutureLegend(isToday: Boolean, hue: HuePair): List<Triple<Mark, Color, String>> =
    if (!isToday) {
        emptyList()
    } else {
        listOf(
            Triple(Mark.Line, hue.from, stringResource(R.string.pg_legend_past)),
            Triple(Mark.Dots, hue.to, stringResource(R.string.pg_legend_forecast)),
        )
    }

/** Образец «прогноз» контуром для легенды столбиков; у другого дня его нет (все столбики сплошные). */
@Composable
internal fun forecastMark(isToday: Boolean): List<Triple<Mark, Color, String>> =
    if (isToday) listOf(Triple(Mark.Outline, LocalPogodaPalette.current.ink, stringResource(R.string.pg_legend_forecast))) else emptyList()

// ---------------------------------------------------------------- давление

/** Наименьший размах шкалы давления (мм или гПа), чтобы ровный день не выглядел скачущим. */
private const val MIN_PRESSURE_SPAN = 6.0

/** Шкала линии давления по часам суток: значения дня не уже [MIN_PRESSURE_SPAN]. */
private fun pressureScale(known: List<Double>): Pair<Double, Double> {
    val low = known.min()
    val high = known.max()
    val pad = maxOf(0.0, (MIN_PRESSURE_SPAN - (high - low)) / 2)
    return low - pad to high + pad
}

@Composable
internal fun PressurePage(ctx: PageState) {
    val palette = LocalPogodaPalette.current
    val hue = palette.hue(DataHue.Pressure)
    val mmHg = booleanResource(R.bool.pressure_mmhg)
    fun shown(hpa: Double) = PressureUnits.shown(hpa, mmHg)
    val day = remember(ctx.forecast, ctx.date) { hoursOn(ctx.forecast.hourDetails, ctx.date, ctx.zone) }
    val values = remember(day, mmHg) { byHour(day, ctx.zone, { it.time }) { h -> h.pressureHpa?.let { shown(it) } } }
    val known = values.filterNotNull()
    val short = stringResource(R.string.pg_pressure_short)
    val nowHpa = ctx.forecast.detailsAt(ctx.now)?.pressureHpa
    // У сегодняшнего дня число «сейчас», у другого полдень, как в списке дней.
    val hpa = if (ctx.isToday) nowHpa else PressureDay.noon(day, ctx.zone)
    val note = if (ctx.isToday) {
        val beforeHpa = ctx.forecast.detailsAt(ctx.now.minus(Duration.ofHours(3)))?.pressureHpa
        val change = if (nowHpa != null && beforeHpa != null) shown(nowHpa).roundToInt() - shown(beforeHpa).roundToInt() else null
        when {
            change == null -> null
            change == 0 -> stringResource(R.string.pg_pressure_3h_steady)
            else -> stringResource(
                R.string.pg_pressure_3h,
                stringResource(if (change > 0) R.string.trend_rising else R.string.trend_falling),
                (if (change > 0) "+$change" else "$MINUS${abs(change)}") + " " + short,
            )
        }
    } else {
        PressureDay.trend(day)?.let { stringResource(trendLabel(it)) }
    }
    // Наибольшее и наименьшее подписаны прямо на линии.
    val labels = if (known.size < 2) {
        emptyList()
    } else {
        val high = values.indices.filter { values[it] != null }.maxBy { values[it]!! }
        val low = values.indices.filter { values[it] != null }.minBy { values[it]!! }
        listOf(high to true, low to false).map { (hour, above) ->
            val value = values[hour]!!
            PointLabel(hour, value, "${value.roundToInt()}\u00A0$short ${stringResource(R.string.metric_at, hourClockText(hour))}", above)
        }
    }
    NowCard(
        title = dayCardTitle(ctx.isToday),
        value = hpa?.let { shown(it).roundToInt().toString() } ?: "–",
        unit = stringResource(R.string.pressure_unit),
        word = hpa?.let { stringResource(pressureLevelLabel(PressureLevel.ofHpa(it.roundToInt()))) },
        note = note,
        wordDot = hue.from,
        legend = pastFutureLegend(ctx.isToday, hue),
    ) {
        if (known.size >= 2) {
            val (low, high) = pressureScale(known)
            HourLine(
                values, nowSlot(ctx), hue, low, high, labels, Modifier.padding(top = 12.dp),
                description = "${stringResource(R.string.tile_pressure)}, ${hourlyTitle(ctx)}: ${known.min().roundToInt()}–${known.max().roundToInt()}\u00A0$short",
            )
        }
    }

    val dates = remember(ctx.forecast, ctx.today) { daysWith(ctx, WEEK_DAYS) { it.pressureHpa != null } }
    if (dates.size >= 2) {
        val perDay = remember(ctx.forecast, dates) { dates.map { hoursOn(ctx.forecast.hourDetails, it, ctx.zone) } }
        val trends = perDay.map { hours -> PressureDay.trend(hours)?.let { stringResource(trendLabel(it)) } ?: "–" }
        val noons = perDay.map { hours -> PressureDay.noon(hours, ctx.zone)?.let { shown(it).roundToInt().toString() } ?: "–" }
        val courseHead = stringResource(R.string.pg_week_course)
        val noonHead = stringResource(R.string.pg_week_noon)
        val noonColumn = columnWidth(noons, TextRole.strong(), noonHead, NOON_COLUMN)
        DaysCard(
            dates = dates,
            today = ctx.today,
            selected = ctx.date,
            onSelect = ctx.onSelect,
            middleMin = maxOf(longestWord(trends, TextRole.strong()), longestWord(listOf(courseHead), weekHeadStyle())),
            endWidth = noonColumn + 8.dp + SPARK_COLUMN,
            legend = { below -> WeekHeader(if (below) "" else courseHead, noonHead, "", noonColumn, SPARK_COLUMN) },
            // «Stark fallend», «Быстро падает» переносятся по словам.
            middle = { index, modifier -> Text(trends[index], style = TextRole.strong(), modifier = modifier) },
        ) { index ->
            Text(noons[index], style = TextRole.strong(), modifier = Modifier.width(noonColumn), textAlign = TextAlign.End, maxLines = 1)
            val line = byHour(perDay[index], ctx.zone, { it.time }) { h -> h.pressureHpa?.let { shown(it) } }
            val range = line.filterNotNull()
            // Для чтения с экрана: размах за сутки (полдень и сама линия видны только глазами).
            SparkLine(
                line,
                nowIndex = if (dates[index] == ctx.today) ctx.now.atZone(ctx.zone).hour else null,
                hue = hue,
                modifier = Modifier.size(width = SPARK_COLUMN, height = 28.dp),
                description = if (range.size >= 2) {
                    stringResource(R.string.a11y_line_range, range.min().roundToInt().toString(), range.max().roundToInt().toString())
                } else {
                    ""
                },
            )
        }
    }
    SourceNote(stringResource(R.string.pg_pressure_note))
}

private val NOON_COLUMN = 44.dp
private val SPARK_COLUMN = 64.dp

@Composable
internal fun hourlyTitle(ctx: PageState): String {
    if (ctx.isToday) return stringResource(R.string.hourly_title)
    val names = stringArrayResource(R.array.days_short).toList()
    return stringResource(R.string.pg_hourly_day, dayName(ctx.date, names))
}

// ---------------------------------------------------------------- УФ

/** Сколько часов нужна защита, для строки дня: «8 ч» или «нет». */
@Composable
private fun protectionLength(hours: List<HourDetails>): String {
    val span = UvDay.protection(hours) ?: return stringResource(R.string.pg_uv_none)
    return stringResource(R.string.pg_hours_short, Duration.between(span.first, span.second).toHours().toInt())
}

/** Ступени, которые называет легенда столбиков: от низкой до самой высокой за день, не меньше четырёх. */
private const val UV_LEGEND_MIN = 4

/** Наименьший верх шкалы столбиков УФ: порог защиты виден и в тёмный зимний день. */
internal const val UV_SCALE = 8.0

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UvPage(ctx: PageState) {
    val locale = LocalLocale.current.platformLocale
    val day = remember(ctx.forecast, ctx.date) { hoursOn(ctx.forecast.hourDetails, ctx.date, ctx.zone) }
    val values = remember(day) { byHour(day, ctx.zone, { it.time }) { h -> h.uvIndex?.roundToInt()?.toDouble() } }
    val peak = UvDay.peak(day)?.value?.roundToInt()
    // У сегодняшнего дня индекс «сейчас», у другого самый высокий.
    val index = if (ctx.isToday) ctx.forecast.detailsAt(ctx.now)?.uvIndex?.roundToInt() else peak
    val protection = UvDay.protection(day)
    NowCard(
        title = dayCardTitle(ctx.isToday),
        value = index?.toString() ?: "–",
        unit = null,
        word = index?.let { stringResource(uvLevelLabel(UvLevel.of(it))) },
        note = when {
            protection != null -> stringResource(R.string.pg_uv_protect, clockText(protection.first, ctx.zone), clockText(protection.second, ctx.zone))
            ctx.isToday -> stringResource(R.string.pg_uv_no_protect)
            else -> stringResource(R.string.pg_uv_no_protect_day)
        },
        wordDot = index?.let { uvColor(it) },
        legend = if (values.any { it != null }) forecastMark(ctx.isToday) else emptyList(),
    ) {
        if (values.any { it != null }) {
            // Зимой все столбики одной, низкой ступени: называть четыре цвета незачем.
            if (peak != null && peak >= UvDay.PROTECT_FROM) {
                val top = maxOf(UV_LEGEND_MIN, UvLevel.of(peak).ordinal + 1)
                MapLegend(
                    UvLevel.entries.take(top).map { level ->
                        Triple(Mark.Dot, UvColors[level.ordinal], continuationCase(stringResource(uvLevelLabel(level)), locale))
                    },
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                )
            }
            val words = UvLevel.entries.map { continuationCase(stringResource(uvLevelLabel(it)), locale) }
            val uv = stringResource(R.string.tile_uv)
            val at = stringResource(R.string.metric_at, HOUR_MARK)
            HourBars(
                values = values,
                nowIndex = nowSlot(ctx),
                colorOf = { uvColor(it.roundToInt()) },
                describe = { v -> "$uv ${v.roundToInt()}, ${words[UvLevel.of(v.roundToInt()).ordinal]}" },
                label = { v, hour -> "${v.roundToInt()} ${at.replace(HOUR_MARK, hourClockText(hour))}" },
                noData = stringResource(R.string.air_no_data),
                scaleMax = UV_SCALE,
                modifier = Modifier.padding(top = 8.dp),
                threshold = UvDay.PROTECT_FROM.toDouble() to stringResource(R.string.pg_uv_from, UvDay.PROTECT_FROM),
            )
        }
    }

    val dates = remember(ctx.forecast, ctx.today) { daysWith(ctx, WEEK_DAYS) { it.uvIndex != null } }
    if (dates.size >= 2) UvDays(ctx, dates)
    SourceNote(stringResource(R.string.pg_uv_note))
}

/** Список дней УФ; когда вся неделя на одной ступени, один вывод и столбики. */
@Composable
private fun UvDays(ctx: PageState, dates: List<LocalDate>) {
    val locale = LocalLocale.current.platformLocale
    val perDay = remember(ctx.forecast, dates) { dates.map { hoursOn(ctx.forecast.hourDetails, it, ctx.zone) } }
    val peaks = perDay.map { UvDay.peak(it)?.value?.roundToInt() }
    val title = stringResource(R.string.pg_days_uv)
    val list: @Composable () -> Unit = {
        val peakTexts = peaks.map { it?.toString() ?: "–" }
        val guarded = perDay.map { protectionLength(it) }
        val peakWords = peaks.map { peak -> peak?.let { stringResource(uvLevelLabel(UvLevel.of(it))) } }
        val uvHead = stringResource(R.string.pg_week_uv)
        val protectHead = stringResource(R.string.pg_week_protect)
        val uvColumn = columnWidth(peakTexts, TextRole.strong(), uvHead, UV_COLUMN)
        val protectColumn = columnWidth(guarded, TextRole.body(), protectHead, PROTECT_COLUMN)
        DaysCard(
            dates = dates,
            today = ctx.today,
            selected = ctx.date,
            onSelect = ctx.onSelect,
            middleMin = levelWidth(peakWords.filterNotNull()),
            endWidth = uvColumn + 8.dp + protectColumn,
            title = title,
            legend = { WeekHeader("", uvHead, protectHead, uvColumn, protectColumn) },
            middle = { index, modifier ->
                val peak = peaks[index]
                val word = peakWords[index]
                if (peak != null && word != null) {
                    LevelWord(word, uvColor(peak), modifier)
                } else {
                    Text("–", style = TextRole.strong(), modifier = modifier, maxLines = 1)
                }
            },
        ) { index ->
            Text(peakTexts[index], style = TextRole.strong(), modifier = Modifier.width(uvColumn), textAlign = TextAlign.End, maxLines = 1)
            Text(
                guarded[index],
                style = TextRole.body(LocalPogodaPalette.current.ink2),
                modifier = Modifier.width(protectColumn),
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
    val level = wholeWeek(peaks.map { it?.let(UvLevel::of) })
    if (level == null) {
        list()
    } else {
        val highest = maxOf(1, peaks.maxOf { it ?: 0 }).toFloat()
        WeekLevelCard(
            title = title,
            word = sentenceCase(stringResource(R.string.pg_week_same, continuationCase(stringResource(uvLevelLabel(level)), locale)), locale),
            wordDot = UvColors[level.ordinal],
            note = stringResource(
                if (level == UvLevel.Low) R.string.pg_uv_week_none else R.string.pg_uv_week_need,
                UvDay.PROTECT_FROM,
            ),
            dates = dates,
            bars = peaks.map { DayLevel(it?.toString() ?: "–", (it ?: 0) / highest) },
            colors = UvColors[level.ordinal] to UvColors[level.ordinal],
            today = ctx.today,
            selected = ctx.date,
            onSelect = ctx.onSelect,
            rows = list,
        )
    }
}

private val UV_COLUMN = 32.dp
private val PROTECT_COLUMN = 48.dp

/** Заглушка на месте часа в «в 13:00»: строка берётся из ресурсов один раз, а час подставляется при рисовании. */
internal const val HOUR_MARK = "\u0001"
