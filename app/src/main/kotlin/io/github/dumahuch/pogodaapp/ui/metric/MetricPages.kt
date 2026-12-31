package io.github.dumahuch.pogodaapp.ui.metric

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.sentenceCase
import io.github.dumahuch.pogodaapp.forecast.wholeWeek
import io.github.dumahuch.pogodaapp.ui.DataHue
import io.github.dumahuch.pogodaapp.ui.hue
import io.github.dumahuch.pogodaapp.ui.pages.CardDivider
import io.github.dumahuch.pogodaapp.ui.pages.CardHeader
import io.github.dumahuch.pogodaapp.ui.pages.DayBars
import io.github.dumahuch.pogodaapp.ui.pages.Fact
import io.github.dumahuch.pogodaapp.ui.pages.Facts
import io.github.dumahuch.pogodaapp.ui.pages.PointLabel
import io.github.dumahuch.pogodaapp.ui.pages.pastFutureLegend
import io.github.dumahuch.pogodaapp.forecast.CompassPoint
import io.github.dumahuch.pogodaapp.forecast.MIN_NOTICEABLE_MM
import io.github.dumahuch.pogodaapp.forecast.MetricDays
import io.github.dumahuch.pogodaapp.forecast.Mugginess
import io.github.dumahuch.pogodaapp.forecast.PrecipitationKind
import io.github.dumahuch.pogodaapp.forecast.RainChance
import io.github.dumahuch.pogodaapp.forecast.VisibilityLevel
import io.github.dumahuch.pogodaapp.forecast.beaufortOf
import io.github.dumahuch.pogodaapp.forecast.continuationCase
import io.github.dumahuch.pogodaapp.forecast.dayAmountText
import io.github.dumahuch.pogodaapp.forecast.dayPrecipitationText
import io.github.dumahuch.pogodaapp.forecast.traceText
import io.github.dumahuch.pogodaapp.forecast.visibilityText
import io.github.dumahuch.pogodaapp.home.RadarView
import io.github.dumahuch.pogodaapp.home.precipitationText
import io.github.dumahuch.pogodaapp.home.temperatureText
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.components.FitText
import io.github.dumahuch.pogodaapp.ui.components.LevelWord
import io.github.dumahuch.pogodaapp.ui.forecast.axisClockText
import io.github.dumahuch.pogodaapp.ui.forecast.axisHourText
import io.github.dumahuch.pogodaapp.ui.forecast.clockText
import io.github.dumahuch.pogodaapp.ui.forecast.dayName
import io.github.dumahuch.pogodaapp.ui.forecast.hourClockText
import io.github.dumahuch.pogodaapp.ui.forecast.percentText
import io.github.dumahuch.pogodaapp.ui.pages.HourLine
import io.github.dumahuch.pogodaapp.ui.pages.Mark
import io.github.dumahuch.pogodaapp.ui.pages.NowCard
import io.github.dumahuch.pogodaapp.ui.pages.SourceNote
import io.github.dumahuch.pogodaapp.ui.pages.StepGauge
import io.github.dumahuch.pogodaapp.ui.pages.WeekHeader
import io.github.dumahuch.pogodaapp.ui.pages.byHour
import io.github.dumahuch.pogodaapp.ui.sunmoon.Card
import io.github.dumahuch.pogodaapp.ui.sunmoon.CardTitle
import io.github.dumahuch.pogodaapp.weather.Forecast
import io.github.dumahuch.pogodaapp.weather.HourDetails
import io.github.dumahuch.pogodaapp.weather.Place
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/*
 * Страницы ветра, осадков и влажности в едином стиле (claude/rules-style.md, 0.8.83; макет
 * https://claude.ai/artifact/KcpRCjaazEbEVi9YBNSPKP): «Сейчас» с символом справа, график по часам, «7 дней» строками,
 * неброское пояснение шкал и источников в конце.
 */

/** Всё, что нужно странице: прогноз, выбранный день, сегодня, сейчас, дни списка и выбор дня. */
internal class PageContext(
    val forecast: Forecast,
    val date: LocalDate,
    val today: LocalDate,
    val now: Instant,
    val dates: List<LocalDate>,
    val place: Place,
    val radar: RadarView,
    val onRetry: () -> Unit,
    val onSelect: (LocalDate) -> Unit,
) {
    val zone: ZoneId get() = forecast.zone
    val isToday: Boolean get() = date == today
    val nowIndex: Int? get() = if (isToday) now.atZone(zone).hour else null
}

/** Шкалы: ветер не уже 0…20 км/ч, влажность не уже 20 пунктов, столбики осадков не ниже 1,5 мм (как на «Главной»). */
private const val WIND_SCALE_KMH = 20.0
private const val MIN_HUMIDITY_SPAN = 20.0

/** Часы, которые показывает список направлений: сейчас, через 6 и через 12 часов (у другого дня 06, 12 и 18). */
private const val DIRECTION_STEP_HOURS = 6L
private val OTHER_DAY_HOURS = listOf(6, 12, 18)

/** Компас карточки «Направление», ветряк карточки «Сейчас» и круг осадков, dp. */
private const val DIRECTION_COMPASS_DP = 168
private const val WINDMILL_DP = 112
private const val RAIN_RING_DP = 168

@Composable
private fun hourlyTitle(ctx: PageContext): String {
    if (ctx.isToday) return stringResource(R.string.hourly_title)
    val names = stringArrayResource(R.array.days_short).toList()
    return stringResource(R.string.pg_hourly_day, dayName(ctx.date, names))
}

private fun hourOf(time: Instant, zone: ZoneId): Double = time.atZone(zone).let { it.hour + it.minute / 60.0 }

// ---------------------------------------------------------------- ветер

@Composable
internal fun WindPage(ctx: PageContext) {
    val zone = ctx.zone
    val forecast = ctx.forecast
    val palette = LocalPogodaPalette.current
    val hue = palette.hue(DataHue.Wind)
    val kmh = stringResource(R.string.kmh_unit)
    val strength = stringArrayResource(R.array.beaufort_names)
    val directions = stringArrayResource(R.array.wind_directions)
    val points = stringArrayResource(R.array.wind_points_short)
    val hours = remember(forecast, ctx.date) { MetricDays.detailsOf(forecast.hourDetails, zone, ctx.date) }
    val current = if (ctx.isToday) forecast.detailsAt(ctx.now) else null
    val speeds = remember(hours) { byHour(hours, zone, { it.time }) { it.windKmh } }
    val gusts = remember(hours) { byHour(hours, zone, { it.time }) { it.gustKmh } }
    val arrows = remember(hours) { byHour(hours, zone, { it.time }) { it.windDirection?.toDouble() }.map { it?.roundToInt() } }
    val peakHour = MetricDays.peakIndex(speeds)
    val gustHour = MetricDays.peakIndex(gusts)
    val shown = if (ctx.isToday) current?.windKmh?.roundToInt() else peakHour?.let { speeds[it]!!.roundToInt() }
    val gustShown = if (ctx.isToday) current?.gustKmh?.roundToInt() else gustHour?.let { gusts[it]!!.roundToInt() }
    val direction = if (ctx.isToday) current?.windDirection else MetricDays.dominantDirection(hours)
    val step = shown?.let { beaufortOf(it) }
    // Сильнейший порыв и сильнейший ветер подписаны на графике.
    val gustLabel = gustHour?.let {
        val value = gusts[it]!!
        PointLabel(it, value, "${stringResource(R.string.metric_up_to, "${value.roundToInt()}\u00A0$kmh")} ${stringResource(R.string.metric_at, hourClockText(it))}")
    }
    val peakLabel = peakHour?.let { PointLabel(it, speeds[it]!!, speeds[it]!!.roundToInt().toString()) }
    NowCard(
        title = stringResource(if (ctx.isToday) R.string.now else R.string.metric_day_max),
        value = shown?.toString() ?: "–",
        unit = kmh,
        word = step?.let { strength[it] },
        wordDot = step?.let { BeaufortColors[it] },
        note = listOfNotNull(
            direction?.let { directions[CompassPoint.of(it).ordinal] },
            gustShown?.let { stringResource(R.string.metric_gusts_short, "$it\u00A0$kmh") },
        ).joinToString(", ").ifEmpty { null },
        symbol = { Windmill(shown, WINDMILL_DP.dp) },
    ) {
        if (step != null) {
            Box(Modifier.padding(top = 12.dp)) {
                BeaufortScale(step, gustShown?.let { beaufortOf(it) }, stringResource(R.string.metric_marker_now))
            }
        }
        val known = speeds.filterNotNull()
        if (known.size >= 2) {
            CardDivider()
            CardHeader(
                hourlyTitle(ctx),
                listOf(
                    Triple(Mark.Line, hue.from, stringResource(R.string.metric_legend_wind)),
                    Triple(Mark.Band, hue.from, stringResource(R.string.metric_legend_gusts)),
                ),
            )
            val top = maxOf(WIND_SCALE_KMH, (gusts + speeds).filterNotNull().max())
            HourLine(
                speeds, ctx.nowIndex, hue, 0.0, top, listOfNotNull(gustLabel, peakLabel), Modifier.padding(top = 8.dp),
                band = gusts, arrows = arrows,
                description = "${stringResource(R.string.tile_wind_now)}, ${hourlyTitle(ctx)}: ${known.min().roundToInt()}–${known.max().roundToInt()}\u00A0$kmh",
            )
        }
    }

    // Направление: большой компас со скоростью и список «сейчас / через 6 ч / через 12 ч».
    val moments: List<Pair<String, HourDetails?>> = if (ctx.isToday) {
        listOf(stringResource(R.string.now) to current) + (1L..2L).map { n ->
            val at = ctx.now.plus(Duration.ofHours(DIRECTION_STEP_HOURS * n))
            val details = forecast.detailsAt(at)
            (details?.let { axisClockText(it.time, zone) } ?: "") to details
        }
    } else {
        OTHER_DAY_HOURS.map { h -> axisHourText(h) to hours.firstOrNull { it.time.atZone(zone).hour == h } }
    }
    val compassFrom = moments.first().second?.windDirection ?: direction
    if (compassFrom != null) {
        Card {
            CardTitle(stringResource(R.string.pg_wind_direction))
            // Список моментов справа от компаса, пока направление («Западный») помещается целым; иначе под ним.
            BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                val names = moments.mapNotNull { it.second?.windDirection?.let { from -> directions[CompassPoint.of(from).ordinal] } }
                val words = maxOf(
                    longestWord(names, TextRole.strong()),
                    widestText(moments.map { it.first }, TextRole.captionStrong()),
                )
                val beside = words <= maxWidth - DIRECTION_COMPASS_DP.dp - 12.dp
                val list: @Composable (Modifier) -> Unit = { modifier ->
                    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        moments.forEach { (label, details) ->
                            val from = details?.windDirection ?: return@forEach
                            Column(Modifier.semantics(mergeDescendants = true) {}) {
                                Text(label, style = TextRole.captionStrong(palette.ink2), maxLines = 1)
                                FitText(directions[CompassPoint.of(from).ordinal], style = TextRole.strong(), maxLines = 1)
                                Text("${Math.floorMod(from, 360)}°", style = TextRole.caption(palette.ink2), maxLines = 1)
                            }
                        }
                    }
                }
                if (beside) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        WindCompass(compassFrom, DIRECTION_COMPASS_DP.dp)
                        list(Modifier.weight(1f))
                    }
                } else {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        WindCompass(compassFrom, DIRECTION_COMPASS_DP.dp)
                        list(Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }

    val perDay = remember(forecast, ctx.dates) { ctx.dates.map { MetricDays.detailsOf(forecast.hourDetails, zone, it) } }
    val highs = perDay.map { day -> day.mapNotNull { it.windKmh }.maxOrNull()?.roundToInt() }
    val highTexts = highs.map { high -> high?.let { "$it\u00A0$kmh" } ?: "–" }
    // Число не отрывается от своего предлога: «Böen / bis 118», а не «bis» отдельно от «118».
    val gustTexts = perDay.map { day ->
        day.mapNotNull { it.gustKmh }.maxOrNull()?.roundToInt()?.toString()?.let { stringResource(R.string.metric_gusts_short, it).replace(" $it", "\u00A0$it") }
    }
    val valueColumn = maxOf(
        DayValueWidth,
        widestText(highTexts, TextRole.strong()),
        longestWord(gustTexts.filterNotNull(), TextRole.caption()),
    )
    DaysCard(
        ctx.dates, ctx.today, ctx.date, ctx.onSelect,
        middleMin = levelWidth(highs.mapNotNull { high -> high?.let { strength[beaufortOf(it)] } }),
        endWidth = valueColumn + 8.dp + ARROW_COLUMN,
        title = stringResource(R.string.pg_days_wind),
        legend = {},
        middle = { i, modifier ->
            val s = highs[i]?.let { beaufortOf(it) }
            if (s != null) {
                LevelWord(strength[s], BeaufortColors[s], modifier)
            } else {
                Text("–", style = TextRole.strong(), modifier = modifier)
            }
        },
    ) { i ->
        DayValue(highTexts[i], gustTexts[i], valueColumn)
        Column(Modifier.width(ARROW_COLUMN), horizontalAlignment = Alignment.CenterHorizontally) {
            MetricDays.dominantDirection(perDay[i])?.let {
                WindArrow(it, 20.dp, palette.ink)
                Text(points[CompassPoint.of(it).ordinal], style = TextRole.captionStrong(palette.ink2), maxLines = 1)
            }
        }
    }
    SourceNote(stringResource(R.string.pg_wind_note))
}

private val ARROW_COLUMN = 40.dp

// ---------------------------------------------------------------- осадки

@Composable
internal fun kindName(kind: PrecipitationKind): String = stringResource(
    when (kind) {
        PrecipitationKind.Generic -> R.string.kind_generic
        PrecipitationKind.Rain -> R.string.kind_rain
        PrecipitationKind.Storm -> R.string.kind_storm
        PrecipitationKind.Snow -> R.string.kind_snow
        PrecipitationKind.Drizzle -> R.string.kind_drizzle
    },
)

@Composable
internal fun RainPage(ctx: PageContext) {
    val zone = ctx.zone
    val forecast = ctx.forecast
    val locale = LocalLocale.current.platformLocale
    val mm = stringResource(R.string.mm_unit)
    val mmH = stringResource(R.string.pg_mm_h)
    val points = remember(forecast, ctx.date) { forecast.hoursOf(ctx.date) }
    val day = forecast.days.firstOrNull { it.date == ctx.date }
    val total = day?.precipitationMm ?: points.sumOf { it.precipitationMm }
    val whenWords = stringArrayResource(R.array.metric_parts_when)
    val wetParts = MetricDays.wetParts(points, zone).map { whenWords[it] }
    val drizzle = points.any { it.drizzle }
    val willRain = (total >= MIN_NOTICEABLE_MM || drizzle) && wetParts.isNotEmpty()
    val kind = (points.firstOrNull { it.precipitationMm >= MIN_NOTICEABLE_MM } ?: points.firstOrNull { it.drizzle })?.let { PrecipitationKind.of(it) }
    val headline = if (willRain && kind != null) {
        val and = stringResource(R.string.metric_and)
        val joined = if (wetParts.size > 1) wetParts.dropLast(1).joinToString(", ") + " $and " + wetParts.last() else wetParts.first()
        stringResource(R.string.metric_kind_when, kindName(kind), joined)
    } else {
        stringResource(R.string.next24_none)
    }
    val intensityWords = stringArrayResource(R.array.rain_intensity)
    val chanceWords = stringArrayResource(R.array.rain_chance)
    val dayNames = stringArrayResource(R.array.days_short).toList()
    val spell = if (ctx.isToday) {
        remember(forecast, ctx.now) { MetricDays.nextSpell(forecast.hours, ctx.now) }
    } else {
        remember(points) { MetricDays.spells(points).maxByOrNull { it.totalMm } }
    }
    val spellText = spell?.let {
        val start = it.start.atZone(zone).toLocalDate()
        val prefix = if (start == ctx.date) "" else dayName(start, dayNames) + ", "
        prefix + stringResource(R.string.pg_rain_spell, clockText(it.start, zone), clockText(it.end, zone), intensityWords[rainLevel(it.peakMm)])
    }
    val amounts = remember(points) { byHour(points, zone, { it.time }) { p -> p.precipitationMm.takeIf { it >= MIN_NOTICEABLE_MM } ?: 0.0 } }
    val chances = remember(points) { byHour(points, zone, { it.time }) { p -> p.precipitationProbability?.toDouble() } }
    // Час мороси без миллиметров: в кольце не «сухо», а «морось».
    val drizzleHours = remember(points) { byHour(points, zone, { it.time }) { p -> if (p.drizzle) 1.0 else null } }
    val sunrise = day?.sunrise?.let { hourOf(it, zone) }
    val sunset = day?.sunset?.let { hourOf(it, zone) }
    RainRingPicker(amounts, ctx.nowIndex) { selected, ring ->
        val chance = day?.precipitationProbability
        val description = stringResource(if (drizzleHours.getOrNull(selected) != null) R.string.pg_rain_drizzle else R.string.pg_rain_dry)
        NowCard(
            title = stringResource(if (ctx.isToday) R.string.today else R.string.metric_day),
            value = dayPrecipitationText(total, locale).ifEmpty { if (willRain) traceText(locale) else "0" },
            unit = mm,
            word = headline,
            note = spellText ?: stringResource(R.string.metric_no_rain_ahead),
            symbol = if (points.isEmpty()) {
                null
            } else {
                {
                    RainRing(
                        amounts, selected, ctx.nowIndex, sunrise, sunset, { precipitationText(it, locale) },
                        description, mmH,
                        chances.getOrNull(selected)?.let { percentText(it.roundToInt()) },
                        Modifier.size(RAIN_RING_DP.dp).then(ring),
                    )
                }
            },
            beside = {
                if (chance != null) {
                    Facts(
                        Fact(stringResource(R.string.metric_chance), percentText(chance), chanceWords[RainChance.of(chance).ordinal]),
                        null,
                        Modifier.padding(top = 12.dp),
                    )
                }
            },
        )
    }
    if (ctx.isToday) RadarCard(ctx.radar, ctx.now, zone, drizzleNow = forecast.current.drizzle, onRetry = ctx.onRetry)

    val perDay = remember(forecast, ctx.dates) {
        ctx.dates.map { d -> byHour(forecast.hoursOf(d), zone, { it.time }) { p -> p.precipitationMm.takeIf { it >= MIN_NOTICEABLE_MM } ?: 0.0 } }
    }
    val totals = remember(forecast, ctx.dates) {
        ctx.dates.map { d -> forecast.days.firstOrNull { it.date == d }?.precipitationMm ?: forecast.hoursOf(d).sumOf { it.precipitationMm } }
    }
    val drizzleDays = remember(forecast, ctx.dates) {
        ctx.dates.map { d -> forecast.days.firstOrNull { it.date == d }?.isDrizzle == true }
    }
    val dry = stringResource(R.string.pg_rain_dry)
    val totalTexts = ctx.dates.indices.map { i -> dayAmountText(totals[i], drizzleDays[i], locale).let { if (it.isEmpty()) dry else "$it\u00A0$mm" } }
    val chanceTexts = ctx.dates.map { d -> forecast.days.firstOrNull { it.date == d }?.precipitationProbability?.let(::percentText) ?: "–" }
    val hourlyHead = stringResource(R.string.hourly_title)
    val totalHead = stringResource(R.string.pg_week_total_chance)
    val totalColumn = columnWidth(totalTexts, TextRole.strong(), "", TOTAL_COLUMN)
    val chanceColumn = columnWidth(chanceTexts, TextRole.body(), "", CHANCE_COLUMN)
    val hue = LocalPogodaPalette.current.hue(DataHue.Rain)
    val descriptions = perDay.map { dayBarsDescription(it) }
    DaysCard(
        ctx.dates, ctx.today, ctx.date, ctx.onSelect,
        middleMin = maxOf(BARS_MIN, longestWord(listOf(hourlyHead), weekHeadStyle())),
        endWidth = totalColumn + 8.dp + chanceColumn,
        // Одна подпись на оба столбца чисел: «За сутки, вероятность».
        legend = { below -> WeekHeader(if (below) "" else hourlyHead, totalHead, null, totalColumn + 8.dp + chanceColumn, 0.dp) },
        middle = { i, modifier -> DayBars(perDay[i], hue, descriptions[i], modifier) },
    ) { i ->
        Text(totalTexts[i], style = TextRole.strong(), modifier = Modifier.width(totalColumn), textAlign = TextAlign.End, maxLines = 1)
        Text(chanceTexts[i], style = TextRole.body(), modifier = Modifier.width(chanceColumn), textAlign = TextAlign.Center, maxLines = 1)
    }
    SourceNote(stringResource(R.string.pg_rain_note))
}

private val TOTAL_COLUMN = 56.dp
private val CHANCE_COLUMN = 48.dp

/** Уже этого столбики суток не читаются. */
private val BARS_MIN = 60.dp

/** Для чтения с экрана: час с наибольшим количеством осадков (остальное в строке дня: сумма и вероятность). */
@Composable
internal fun dayBarsDescription(values: List<Double?>): String {
    val peak = values.withIndex().filter { (it.value ?: 0.0) >= MIN_NOTICEABLE_MM }.maxByOrNull { it.value ?: 0.0 }
        ?: return stringResource(R.string.a11y_rain_none)
    val amount = "${dayPrecipitationText(peak.value ?: 0.0, LocalLocale.current.platformLocale)}\u00A0${stringResource(R.string.mm_unit)}"
    return stringResource(R.string.a11y_rain_peak, hourClockText(peak.index), amount)
}

// ---------------------------------------------------------------- влажность

@Composable
internal fun HumidityPage(ctx: PageContext) {
    val zone = ctx.zone
    val forecast = ctx.forecast
    val locale = LocalLocale.current.platformLocale
    val palette = LocalPogodaPalette.current
    val km = stringResource(R.string.km_unit)
    val dewLabel = stringResource(R.string.hour_dew_point)
    val visibilityLevels = stringArrayResource(R.array.visibility_levels)
    val mugginess = stringArrayResource(R.array.mugginess_levels)
    val comfortable = stringResource(R.string.metric_comfortable)
    val hours = remember(forecast, ctx.date) { MetricDays.detailsOf(forecast.hourDetails, zone, ctx.date) }
    val current: HourDetails? = if (ctx.isToday) forecast.detailsAt(ctx.now) else null
    val humidity = if (ctx.isToday) current?.humidity else hours.mapNotNull { it.humidity }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
    val dew = if (ctx.isToday) current?.dewPointC else hours.mapNotNull { it.dewPointC }.takeIf { it.isNotEmpty() }?.average()
    val sight = if (ctx.isToday) current?.visibilityM else hours.mapNotNull { it.visibilityM }.minOrNull()
    fun feelOf(d: Double) = Mugginess.ofDewPoint(d)?.let { mugginess[it.ordinal] } ?: comfortable
    fun feelColor(d: Double) = DewColors[Mugginess.ofDewPoint(d)?.let { it.ordinal + 1 } ?: 0]
    fun mean(details: List<HourDetails>, range: IntRange): Int? = MetricDays.meanOver(details, zone, range) { it.humidity?.toDouble() }?.roundToInt()
    val hue = palette.hue(DataHue.Humidity)
    val values = remember(hours) { byHour(hours, zone, { it.time }) { it.humidity?.toDouble() } }
    val known = values.filterNotNull()
    // Наибольшая и наименьшая влажность подписаны на графике.
    val labels = if (known.size < 2) {
        emptyList()
    } else {
        val high = values.indices.filter { values[it] != null }.maxBy { values[it]!! }
        val low = values.indices.filter { values[it] != null }.minBy { values[it]!! }
        listOf(high to true, low to false).map { (hour, above) ->
            val value = values[hour]!!
            PointLabel(hour, value, "${percentText(value.roundToInt())} ${stringResource(R.string.metric_at, hourClockText(hour))}", above)
        }
    }
    NowCard(
        title = stringResource(if (ctx.isToday) R.string.now else R.string.metric_day),
        value = humidity?.toString() ?: "–",
        unit = "%",
        word = dew?.let { feelOf(it) },
        wordDot = dew?.let { feelColor(it) },
        note = dew?.let { "$dewLabel ${temperatureText(it)}" },
        legend = emptyList(),
        symbol = dew?.let { point -> { StepGauge(dewFraction(point), DewBands, DewColors) } },
    ) {
        val dayMean = mean(hours, MetricDays.DAYTIME_HOURS)
        val nightMean = mean(hours, MetricDays.NIGHT_HOURS)
        if (dayMean != null && nightMean != null) {
            CardDivider()
            Facts(
                Fact(stringResource(R.string.metric_daytime_tile), percentText(dayMean), stringResource(R.string.metric_daytime_hours)),
                Fact(stringResource(R.string.metric_night_tile), percentText(nightMean), stringResource(R.string.metric_night_hours)),
            )
        }
        if (known.size >= 2) {
            val low = known.min()
            val high = known.max()
            val span = maxOf(MIN_HUMIDITY_SPAN, high - low)
            val bottom = ((low + high) / 2 - span / 2).coerceAtLeast(0.0)
            CardDivider()
            CardHeader(hourlyTitle(ctx), pastFutureLegend(ctx.isToday, hue))
            HourLine(
                values, ctx.nowIndex, hue, bottom, bottom + span, labels, Modifier.padding(top = 8.dp),
                description = "${stringResource(R.string.tile_humidity)}, ${hourlyTitle(ctx)}: ${low.roundToInt()}–${high.roundToInt()}\u00A0%",
            )
        }
    }

    if (sight != null) {
        val level = VisibilityLevel.ofMeters(sight)
        Card {
            CardTitle(stringResource(R.string.metric_visibility))
            Row(Modifier.padding(top = 4.dp, bottom = 8.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${visibilityText(sight, locale)}\u00A0$km", style = TextRole.headline(), maxLines = 1)
                Text(continuationCase(visibilityLevels[level.ordinal], locale), style = TextRole.body(palette.ink2))
            }
            VisibilityScale(level.ordinal, VisibilityLevel.entries.size)
        }
    }

    val perDay = remember(forecast, ctx.dates) { ctx.dates.map { MetricDays.detailsOf(forecast.hourDetails, zone, it) } }
    val feels = perDay.map { day ->
        val fog = day.mapNotNull { it.visibilityM }.minOrNull()?.let { it < FOG_BELOW_M } == true
        val dewHigh = day.mapNotNull { it.dewPointC }.maxOrNull()
        val word = if (fog) stringResource(R.string.metric_fog) else dewHigh?.let { feelOf(it) }
        word?.let { it to if (fog || dewHigh == null) palette.ink2 else feelColor(dewHigh) }
    }
    val dayMeans = perDay.map { mean(it, MetricDays.DAYTIME_HOURS) }
    val nightMeans = perDay.map { mean(it, MetricDays.NIGHT_HOURS) }
    val list: @Composable () -> Unit = {
        val feelsHead = stringResource(R.string.pg_week_feels)
        val dayHead = stringResource(R.string.metric_daytime_tile)
        val nightHead = stringResource(R.string.metric_night_tile)
        val dayTexts = dayMeans.map { it?.let(::percentText) ?: "–" }
        val nightTexts = nightMeans.map { it?.let(::percentText) ?: "–" }
        val percentStyle = TextRole.strong()
        val percentColumn = maxOf(columnWidth(dayTexts, percentStyle, dayHead, PERCENT_COLUMN), columnWidth(nightTexts, percentStyle, nightHead, PERCENT_COLUMN))
        DaysCard(
            ctx.dates, ctx.today, ctx.date, ctx.onSelect,
            middleMin = maxOf(levelWidth(feels.mapNotNull { it?.first }), longestWord(listOf(feelsHead), weekHeadStyle())),
            endWidth = percentColumn * 2 + 8.dp,
            legend = { below -> WeekHeader(if (below) "" else feelsHead, dayHead, nightHead, percentColumn, percentColumn) },
            middle = { i, modifier ->
                val feel = feels[i]
                if (feel != null) {
                    LevelWord(feel.first, feel.second, modifier)
                } else {
                    Text("–", style = TextRole.strong(), modifier = modifier)
                }
            },
        ) { i ->
            Text(dayTexts[i], style = percentStyle, modifier = Modifier.width(percentColumn), textAlign = TextAlign.End, maxLines = 1)
            Text(nightTexts[i], style = percentStyle, modifier = Modifier.width(percentColumn), textAlign = TextAlign.Center, maxLines = 1)
        }
    }
    val same = wholeWeek(feels.map { it?.first })
    val nights = nightMeans.filterNotNull()
    if (same == null || nights.isEmpty() || dayMeans.any { it == null }) {
        list()
    } else {
        val color = feels.first()!!.second
        WeekLevelCard(
            title = stringResource(R.string.pg_days_humidity),
            word = sentenceCase(stringResource(R.string.pg_week_same, continuationCase(same, locale)), locale),
            wordDot = color,
            // Столбики это дневная влажность, ночную называет строка.
            note = stringResource(R.string.pg_humidity_week, nights.min().toString(), percentText(nights.max())),
            dates = ctx.dates,
            bars = dayMeans.map { DayLevel(percentText(it!!), it / 100f) },
            colors = hue.from to hue.to,
            today = ctx.today,
            selected = ctx.date,
            onSelect = ctx.onSelect,
            rows = list,
        )
    }
    SourceNote(stringResource(R.string.pg_humidity_note))
}

private val PERCENT_COLUMN = 48.dp

/** Туман: видимость меньше километра (ступень Met Office «очень плохая»). */
private const val FOG_BELOW_M = 1_000.0
