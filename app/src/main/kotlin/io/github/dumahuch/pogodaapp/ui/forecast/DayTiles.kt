package io.github.dumahuch.pogodaapp.ui.forecast

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.booleanResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import androidx.compose.ui.graphics.Brush
import io.github.dumahuch.pogodaapp.forecast.MIN_NOTICEABLE_MM
import io.github.dumahuch.pogodaapp.ui.pages.SymbolBeside
import io.github.dumahuch.pogodaapp.ui.DataHue
import io.github.dumahuch.pogodaapp.ui.LocalScreenClock
import io.github.dumahuch.pogodaapp.ui.drawGlowBar
import io.github.dumahuch.pogodaapp.ui.hue
import io.github.dumahuch.pogodaapp.ui.hueEdge
import io.github.dumahuch.pogodaapp.ui.metric.BeaufortColors
import io.github.dumahuch.pogodaapp.ui.metric.Windmill
import io.github.dumahuch.pogodaapp.ui.metric.dayBarsDescription
import io.github.dumahuch.pogodaapp.ui.pages.DayBars
import io.github.dumahuch.pogodaapp.ui.pages.SparkLine
import io.github.dumahuch.pogodaapp.ui.pages.byHour
import io.github.dumahuch.pogodaapp.forecast.CompassPoint
import io.github.dumahuch.pogodaapp.forecast.MetricDays
import io.github.dumahuch.pogodaapp.forecast.Mugginess
import io.github.dumahuch.pogodaapp.forecast.PrecipitationKind
import io.github.dumahuch.pogodaapp.forecast.PressureDay
import io.github.dumahuch.pogodaapp.forecast.PressureLevel
import io.github.dumahuch.pogodaapp.forecast.PressureUnits
import io.github.dumahuch.pogodaapp.forecast.beaufortOf
import io.github.dumahuch.pogodaapp.forecast.continuationCase
import io.github.dumahuch.pogodaapp.forecast.dayPrecipitationKind
import io.github.dumahuch.pogodaapp.forecast.dayPrecipitationText
import io.github.dumahuch.pogodaapp.forecast.sentenceCase
import io.github.dumahuch.pogodaapp.forecast.traceText
import io.github.dumahuch.pogodaapp.home.temperatureText
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.components.FitText
import io.github.dumahuch.pogodaapp.ui.components.LevelWord
import io.github.dumahuch.pogodaapp.ui.components.LocalGlass
import io.github.dumahuch.pogodaapp.ui.components.OnGlass
import io.github.dumahuch.pogodaapp.ui.components.glassCard
import io.github.dumahuch.pogodaapp.ui.details.BigValue
import io.github.dumahuch.pogodaapp.ui.details.PAGE_SIDES_DP
import io.github.dumahuch.pogodaapp.ui.details.detailColumns
import io.github.dumahuch.pogodaapp.ui.metric.DewBands
import io.github.dumahuch.pogodaapp.ui.metric.DewColors
import io.github.dumahuch.pogodaapp.ui.metric.dewFraction
import io.github.dumahuch.pogodaapp.ui.metric.kindName
import io.github.dumahuch.pogodaapp.ui.metric.rainLevel
import io.github.dumahuch.pogodaapp.ui.pages.StepGauge
import io.github.dumahuch.pogodaapp.ui.pages.pressureLevelLabel
import io.github.dumahuch.pogodaapp.ui.pages.trendLabel
import io.github.dumahuch.pogodaapp.weather.DayForecast
import io.github.dumahuch.pogodaapp.weather.Forecast
import io.github.dumahuch.pogodaapp.weather.HourDetails
import io.github.dumahuch.pogodaapp.weather.HourPoint
import kotlin.math.roundToInt

/*
 * Подробности дня (0.8.106, решение Димы 26.11.2026): плитки Осадки, Ветер, Давление, Влажность и Облачность на всю
 * ширину. «Световой день», «УФ» и «Ощущается как» убраны. Значения за сутки считаются по часам этого дня из прогноза
 * Open-Meteo; слова и цвета те же, что на страницах показателей. Плитки не нажимаются.
 */

/** Полукруг на плитке дня, как на плитках «Подробно», и ветряк рядом с числом. */
private val TILE_GAUGE = 100.dp
private val TILE_WINDMILL = 56.dp

/** Облачность делится на ясно до 25 %, переменная до 60 %, дальше пасмурно (выбрано Claude). */
private const val CLEAR_BELOW_PERCENT = 25
private const val PARTLY_BELOW_PERCENT = 60

/** Данные дня для плиток: часы с подробностями и почасовые точки. */
private class DayData(val forecast: Forecast, val day: DayForecast) {
    val details: List<HourDetails> = MetricDays.detailsOf(forecast.hourDetails, forecast.zone, day.date)
    val points: List<HourPoint> = forecast.hoursOf(day.date)
}

@Composable
internal fun DayTiles(forecast: Forecast, day: DayForecast, modifier: Modifier = Modifier) {
    val data = remember(forecast, day) { DayData(forecast, day) }
    val tiles: List<@Composable (Modifier) -> Unit> = listOf(
        { PrecipitationDayTile(data, it) },
        { WindDayTile(data, it) },
        { PressureDayTile(data, it) },
        { HumidityDayTile(data, it) },
    )
    BoxWithConstraints(modifier) {
        // Та же граница, что на «Подробно»: в узком окне с крупным шрифтом в половине ширины числа обрезались (22.12.2026).
        val oneColumn = detailColumns(maxWidth.value + PAGE_SIDES_DP, LocalDensity.current.fontScale) == 1
        Column(verticalArrangement = Arrangement.spacedBy(TILE_SPACING)) {
            if (oneColumn) {
                tiles.forEach { tile -> tile(Modifier.fillMaxWidth()) }
            } else {
                // Плитки одного ряда одной высоты: по самой высокой.
                tiles.chunked(2).forEach { row ->
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(TILE_SPACING)) {
                        row.forEach { tile -> tile(Modifier.weight(1f).fillMaxHeight()) }
                    }
                }
            }
            CloudDayTile(data, oneColumn, Modifier.fillMaxWidth())
        }
    }
}

private val TILE_SPACING = 8.dp

/** Ширина слоёв облаков рядом со словами плитки. */
private val CLOUD_LAYERS_WIDTH = 210.dp

/** Одна фраза о дне под значком: когда осадки и какой ветер («Дождь днём. Слабый ветер, юго-западный.»). */
@Composable
internal fun dayPhrase(forecast: Forecast, day: DayForecast): String {
    val locale = LocalLocale.current.platformLocale
    val data = remember(forecast, day) { DayData(forecast, day) }
    val whenWords = stringArrayResource(R.array.metric_parts_when)
    val wet = MetricDays.wetParts(data.points, forecast.zone).map { whenWords[it] }
    val kind = dayPrecipitationKind(day.precipitationMm, data.points, day.condition)
    val rain = if (kind == null) {
        stringResource(R.string.next24_none)
    } else if (wet.isEmpty()) {
        // Осадки за сутки есть, а по часам их время не найти (часов нет или осадки слабой моросью): вид без времени.
        kindName(kind)
    } else {
        val and = stringResource(R.string.metric_and)
        val joined = if (wet.size > 1) wet.dropLast(1).joinToString(", ") + " $and " + wet.last() else wet.first()
        stringResource(R.string.metric_kind_when, kindName(kind), joined)
    }
    val strength = stringArrayResource(R.array.beaufort_names)[beaufortOf(day.windMaxKmh.roundToInt())]
    val directions = stringArrayResource(R.array.wind_directions)
    val direction = MetricDays.dominantDirection(data.details)?.let { continuationCase(directions[CompassPoint.of(it).ordinal], locale) }
    val wind = listOfNotNull(strength, direction).joinToString(", ")
    return "$rain. $wind."
}

@Composable
private fun PrecipitationDayTile(data: DayData, modifier: Modifier) {
    val locale = LocalLocale.current.platformLocale
    val total = data.day.precipitationMm
    val peak = data.points.maxOfOrNull { it.precipitationMm } ?: 0.0
    val kind = dayPrecipitationKind(total, data.points, data.day.condition)
    val name = when (kind) {
        null -> stringResource(R.string.day_no_precip)
        // Вид неизвестен: вместо второго слова «Осадки» под заголовком «Осадки» их сила.
        PrecipitationKind.Generic -> sentenceCase(stringArrayResource(R.array.rain_intensity)[rainLevel(peak)], locale)
        else -> kindName(kind)
    }
    val word = data.day.precipitationProbability?.takeIf { kind != null }
        ?.let { stringResource(R.string.pressure_trend_level, name, percentText(it)) } ?: name
    val amounts = remember(data) {
        byHour(data.points, data.forecast.zone, { it.time }) { p -> p.precipitationMm.takeIf { it >= MIN_NOTICEABLE_MM } ?: 0.0 }
    }
    val hue = LocalPogodaPalette.current.hue(DataHue.Rain)
    val description = dayBarsDescription(amounts)
    DayTile(
        title = stringResource(R.string.tile_precipitation),
        value = dayPrecipitationText(total, locale).ifEmpty { if (kind != null) traceText(locale) else "0" },
        unit = stringResource(R.string.mm_unit),
        word = word,
        modifier = modifier,
        symbol = { DayBars(amounts, hue, description, Modifier.fillMaxWidth(), axisHeight = 16.dp) },
    )
}

@Composable
private fun WindDayTile(data: DayData, modifier: Modifier) {
    val kmh = stringResource(R.string.kmh_unit)
    val speed = data.day.windMaxKmh.roundToInt()
    val step = beaufortOf(speed)
    val directions = stringArrayResource(R.array.wind_directions)
    val direction = MetricDays.dominantDirection(data.details)?.let { directions[CompassPoint.of(it).ordinal] }
    DayTile(
        title = stringResource(R.string.tile_wind),
        value = speed.toString(),
        unit = kmh,
        word = stringArrayResource(R.array.beaufort_names)[step],
        wordDot = BeaufortColors[step],
        sub = listOfNotNull(direction, stringResource(R.string.gusts_up_to, data.day.gustMaxKmh.roundToInt(), kmh))
            .joinToString("\n"),
        modifier = modifier,
        besideValue = { Windmill(speed, TILE_WINDMILL) },
    )
}

@Composable
private fun PressureDayTile(data: DayData, modifier: Modifier) {
    val zone = data.forecast.zone
    val hpa = PressureDay.noon(data.details, zone)
    // В русском интерфейсе миллиметры ртутного столба (решение Димы 20.11), уровень считается в гПа.
    val mmHg = booleanResource(R.bool.pressure_mmhg)
    if (hpa == null) {
        DayTile(stringResource(R.string.tile_pressure), "–", modifier = modifier)
        return
    }
    val hue = LocalPogodaPalette.current.hue(DataHue.Pressure)
    val values = remember(data, mmHg) { byHour(data.details, zone, { it.time }) { h -> h.pressureHpa?.let { PressureUnits.shown(it, mmHg) } } }
    val now = LocalScreenClock.current().atZone(zone)
    DayTile(
        title = stringResource(R.string.tile_pressure),
        value = PressureUnits.shown(hpa, mmHg).roundToInt().toString(),
        unit = stringResource(R.string.pg_pressure_short),
        word = stringResource(pressureLevelLabel(PressureLevel.ofHpa(hpa.roundToInt()))),
        wordDot = hue.from,
        sub = PressureDay.trend(data.details)?.let { stringResource(trendLabel(it)) },
        modifier = modifier,
        symbol = { SparkLine(values, now.hour.takeIf { now.toLocalDate() == data.day.date }, hue, Modifier.fillMaxWidth().height(48.dp)) },
    )
}

@Composable
private fun HumidityDayTile(data: DayData, modifier: Modifier) {
    val humidity = data.details.mapNotNull { it.humidity }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
    // Ощущение по самой высокой точке росы дня, как в списке дней страницы влажности.
    val dew = data.details.mapNotNull { it.dewPointC }.maxOrNull()
    val fog = data.details.mapNotNull { it.visibilityM }.minOrNull()?.let { it < FOG_BELOW_M } == true
    val mugginess = stringArrayResource(R.array.mugginess_levels)
    val step = dew?.let { Mugginess.ofDewPoint(it) }
    val word = when {
        fog -> stringResource(R.string.metric_fog)
        dew != null -> step?.let { mugginess[it.ordinal] } ?: stringResource(R.string.metric_comfortable)
        else -> null
    }
    DayTile(
        title = stringResource(R.string.tile_humidity),
        value = humidity?.toString() ?: "–",
        unit = if (humidity != null) "%" else null,
        word = word,
        wordDot = dew?.takeIf { !fog }?.let { DewColors[step?.let { s -> s.ordinal + 1 } ?: 0] },
        sub = dew?.let { "${stringResource(R.string.hour_dew_point)} ${temperatureText(it)}" },
        modifier = modifier,
        symbol = dew?.let { { StepGauge(dewFraction(it), DewBands, DewColors, width = TILE_GAUGE) } },
    )
}

/** Туман: видимость меньше километра (ступень Met Office «очень плохая»), как на странице влажности. */
private const val FOG_BELOW_M = 1_000.0

@Composable
private fun CloudDayTile(data: DayData, narrow: Boolean, modifier: Modifier) {
    val cover = data.points.mapNotNull { it.cloudCover }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
    val low = data.details.mapNotNull { it.cloudLowPercent }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
    val mid = data.details.mapNotNull { it.cloudMidPercent }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
    val high = data.details.mapNotNull { it.cloudHighPercent }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
    val word = cover?.let {
        stringResource(
            when {
                it < CLEAR_BELOW_PERCENT -> R.string.wx_clear
                it < PARTLY_BELOW_PERCENT -> R.string.wx_partly
                else -> R.string.wx_cloudy
            },
        )
    }
    // Сверху вниз как в небе: верхние, средние, нижние.
    val layers = if (low != null && mid != null && high != null) {
        listOf(R.string.cloud_high to high, R.string.cloud_mid to mid, R.string.cloud_low to low)
    } else {
        null
    }
    DayTile(
        title = stringResource(R.string.tile_clouds),
        value = cover?.toString() ?: "–",
        unit = if (cover != null) "%" else null,
        word = word,
        modifier = modifier,
        symbol = layers?.let { { CloudLayers(it, narrow) } },
        symbolAtEnd = !narrow,
    )
}

/**
 * Три полоски слоёв облаков с подписью слева и процентом справа: что за слой, видно без пояснений. При [narrow]
 * (узкое окно с крупным шрифтом) подпись и процент над полоской, полоска во всю ширину.
 */
@Composable
private fun CloudLayers(layers: List<Pair<Int, Int>>, narrow: Boolean) {
    val palette = LocalPogodaPalette.current
    val nameStyle = TextRole.caption(palette.ink2)
    val percentStyle = TextRole.strong()
    val hue = palette.hue(DataHue.Cloud)
    val edge = palette.hueEdge(hue)
    // Колонки названия и процента растут вместе со шрифтом: «Средние» и знак «%» не обрезаются.
    val grow = LocalDensity.current.fontScale.coerceAtLeast(1f)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        layers.forEach { (label, percent) ->
            val bar: @Composable (Modifier) -> Unit = { barModifier ->
                Canvas(barModifier.height(8.dp)) {
                    val radius = CornerRadius(size.height / 2)
                    drawRoundRect(palette.ink.copy(alpha = 0.14f), Offset.Zero, size, radius)
                    val width = size.width * percent.coerceIn(0, 100) / 100f
                    if (width > 0f) {
                        val brush = Brush.horizontalGradient(listOf(hue.from, hue.to), startX = 0f, endX = size.width)
                        drawGlowBar(brush, hue.from, edge, Offset.Zero, Size(maxOf(width, size.height), size.height))
                    }
                }
            }
            if (narrow) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(label), style = nameStyle)
                        Text(percentText(percent), style = percentStyle)
                    }
                    bar(Modifier.fillMaxWidth())
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(label), style = nameStyle, modifier = Modifier.width(64.dp * grow), maxLines = 1)
                    bar(Modifier.weight(1f))
                    Text(percentText(percent), style = percentStyle, modifier = Modifier.width(42.dp * grow), textAlign = TextAlign.End, maxLines = 1)
                }
            }
        }
    }
}

/**
 * Плитка дня (макет «Единый вид», доска 6): заголовок, крупное значение, слово (с точкой цвета ступени), пояснение и тот
 * же рисунок, что на странице показателя: внизу или, у плитки на всю ширину ([symbolAtEnd]), справа; маленький рисунок
 * [besideValue] (ветряк) стоит справа от числа.
 */
@Composable
private fun DayTile(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    word: String? = null,
    wordDot: Color? = null,
    sub: String? = null,
    besideValue: (@Composable () -> Unit)? = null,
    symbol: (@Composable () -> Unit)? = null,
    symbolAtEnd: Boolean = false,
) = OnGlass(LocalGlass.current) {
    val palette = LocalPogodaPalette.current
    val texts: @Composable (Modifier) -> Unit = { textModifier ->
        Column(textModifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = TextRole.cardTitle(palette.ink2), maxLines = 2)
            if (besideValue != null) {
                ValueAndPicture({ BigValue(value, unit) }, besideValue)
            } else {
                BigValue(value, unit)
            }
            if (word != null) {
                // Длинное слово («Orkanartiger») в половине ширины уменьшается, а не рвётся.
                if (wordDot != null) LevelWord(word, wordDot, maxLines = 3) else FitText(word, TextRole.strong(), maxLines = 3)
            }
            if (sub != null) Text(sub, style = TextRole.caption(palette.ink2))
        }
    }
    Column(
        modifier
            .glassCard(RoundedCornerShape(24.dp), LocalGlass.current)
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        if (symbolAtEnd && symbol != null) {
            // Слова рядом с рисунком не помещаются (крупный шрифт): рисунок уходит под них во всю ширину.
            SymbolBeside(symbol, Modifier.fillMaxWidth(), symbolWidth = CLOUD_LAYERS_WIDTH, centered = true) { texts(Modifier) }
        } else {
            texts(Modifier)
            if (symbol != null) {
                // Рисунок прижат к низу: соседняя плитка в ряду может быть выше.
                Spacer(Modifier.weight(1f).height(8.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { symbol() }
            }
        }
    }
}

/** Число и маленький рисунок справа от него; не помещаются (узкое окно, трёхзначная скорость): рисунок строкой ниже. */
@Composable
private fun ValueAndPicture(value: @Composable () -> Unit, picture: @Composable () -> Unit) {
    Layout(listOf({ Box { value() } }, { Box { picture() } }), Modifier.fillMaxWidth()) { (values, pictures), constraints ->
        val free = constraints.copy(minWidth = 0, minHeight = 0)
        val number = values.first().measure(free)
        val art = pictures.first().measure(free)
        val width = constraints.maxWidth
        val beside = number.width + PICTURE_GAP.roundToPx() + art.width <= width
        val height = if (beside) maxOf(number.height, art.height) else number.height + art.height
        layout(width, height) {
            number.placeRelative(0, if (beside) (height - number.height) / 2 else 0)
            art.placeRelative(if (beside) width - art.width else (width - art.width) / 2, if (beside) 0 else number.height)
        }
    }
}

private val PICTURE_GAP = 8.dp
