package io.github.dumahuch.pogodaapp.ui.forecast

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.RangeSpan
import io.github.dumahuch.pogodaapp.forecast.TemperatureRange
import io.github.dumahuch.pogodaapp.forecast.WeekSummaries
import io.github.dumahuch.pogodaapp.forecast.dayAmountText
import io.github.dumahuch.pogodaapp.home.HomeUiState
import io.github.dumahuch.pogodaapp.home.isStormWet
import io.github.dumahuch.pogodaapp.home.temperatureText
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.components.DayRowsSkeleton
import io.github.dumahuch.pogodaapp.ui.components.LineIcons
import io.github.dumahuch.pogodaapp.ui.components.LocalGlass
import io.github.dumahuch.pogodaapp.ui.components.OnGlass
import io.github.dumahuch.pogodaapp.ui.components.bottomContentPadding
import io.github.dumahuch.pogodaapp.ui.components.glassCard
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.home.HomeActions
import io.github.dumahuch.pogodaapp.ui.home.NoPermissionTop
import io.github.dumahuch.pogodaapp.ui.home.SmallWeatherGlyph
import io.github.dumahuch.pogodaapp.ui.home.StateCard
import io.github.dumahuch.pogodaapp.ui.home.StateTop
import io.github.dumahuch.pogodaapp.ui.home.conditionName
import io.github.dumahuch.pogodaapp.ui.largeFont
import io.github.dumahuch.pogodaapp.ui.pogodaText
import io.github.dumahuch.pogodaapp.ui.sky.ReportSkyScroll
import io.github.dumahuch.pogodaapp.ui.surfaceNested
import io.github.dumahuch.pogodaapp.weather.DayForecast
import io.github.dumahuch.pogodaapp.weather.Forecast
import java.time.Instant
import java.time.LocalDate
import java.util.Locale

/** Дней в неделе: на «Прогнозе» две недели, вторая начинается с восьмого дня. */
private const val WEEK_DAYS = 7

/**
 * Вкладка «Прогноз»: список дней с переключателем «7 дней» и «14 дней» и карточка осадков на ближайшие сутки.
 * Нажатие на день открывает его подробности ([DayDetailScreen]). Макет: страница «Осадки» в живом макете.
 * Если места или данных нет, показывается та же карточка состояния, что на «Главной».
 */
@Composable
fun ForecastScreen(
    state: HomeUiState,
    permanentlyDenied: Boolean,
    week: Int,
    actions: HomeActions,
    onWeek: (Int) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLocale.current.platformLocale
    val dayNames = stringArrayResource(R.array.days_short).toList()
    val scroll = rememberScrollState()
    ReportSkyScroll(scroll)
    Column(
        modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(scroll),
    ) {
        val today = (state as? HomeUiState.Content)?.let { Instant.now().atZone(it.forecast.zone).toLocalDate() }
        val dateLine = today?.let { "${dayName(it, dayNames)}, ${fullDate(it, locale)}" }
        PageTitle(stringResource(R.string.tab_forecast), dateLine, Modifier.padding(start = 20.dp, top = 12.dp, end = 20.dp))
        Spacer(Modifier.height(12.dp))
        when (state) {
            HomeUiState.Loading -> OnGlass(LocalGlass.current) {
                Box(
                    Modifier
                        .padding(horizontal = 20.dp)
                        .fillMaxWidth()
                        .glassCard(RoundedCornerShape(24.dp), LocalGlass.current),
                ) { DayRowsSkeleton(rows = 7) }
            }

            is HomeUiState.Content -> {
                val todayDate = checkNotNull(today)
                val upcoming = upcomingDays(state.forecast, todayDate)
                if (upcoming.isEmpty()) {
                    StateCard(
                        icon = LineIcons.Calendar,
                        title = stringResource(R.string.forecast_missing_title),
                        text = stringResource(R.string.forecast_missing_text),
                        buttonLabel = stringResource(R.string.retry),
                        onButton = actions.onRetry,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                } else {
                    // Второй недели может не быть (прогноз из памяти или всего семь дней): тогда показываем только первую.
                    val shownWeek = if (hasNextWeek(upcoming.size)) week else 0
                    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        WeekSummaries.of(upcoming.drop(shownWeek * WEEK_DAYS))?.let { WeekSummaryCard(it, todayDate, outlook = shownWeek > 0) }
                        DaysCard(days = upcoming, week = shownWeek, onWeek = onWeek, onOpenDay = onOpenDay)
                    }
                }
            }

            HomeUiState.NoPermission -> NoPermissionTop(permanentlyDenied, actions)
            HomeUiState.LocationUnavailable -> StateTop(
                icon = LineIcons.NavigationOff,
                title = stringResource(R.string.locfail_title),
                text = stringResource(R.string.locfail_text),
                buttonLabel = stringResource(R.string.retry),
                onButton = actions.onRetry,
                secondaryLabel = stringResource(R.string.places_find),
                onSecondary = actions.onFindCity,
            )
            HomeUiState.NoData -> StateTop(
                icon = LineIcons.CloudOff,
                title = stringResource(R.string.nodata_title),
                text = stringResource(R.string.nodata_text),
                buttonLabel = stringResource(R.string.retry),
                onButton = actions.onRetry,
            )
        }
        Spacer(Modifier.height(bottomContentPadding()))
    }
}

/**
 * Дни от сегодняшнего: прогноз из памяти может быть старым, и его вчерашние дни показывать незачем.
 * Пусто, если прогноза по дням нет совсем (сохранён версией до 0.3.0) или он устарел больше чем на две недели.
 */
internal fun upcomingDays(forecast: Forecast, today: LocalDate): List<DayForecast> =
    forecast.days.dropWhile { it.date.isBefore(today) }

/** Крупный заголовок страницы и справа от него дата; при крупном шрифте дата под заголовком (им вдвоём тесно). */
@Composable
internal fun PageTitle(title: String, date: String?, modifier: Modifier = Modifier) {
    val palette = LocalPogodaPalette.current
    val titleStyle = pogodaText(34f, 300, lineHeight = 1.1f, letterSpacing = (-0.68f).sp)
    val dateStyle = pogodaText(13f, 500, color = palette.ink2)
    if (largeFont()) {
        Column(modifier.fillMaxWidth().heightIn(min = 40.dp)) {
            Text(title, style = titleStyle, modifier = Modifier.semantics { heading() })
            if (date != null) Text(date, style = dateStyle)
        }
        return
    }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(title, style = titleStyle, modifier = Modifier.semantics { heading() })
        if (date != null) {
            Text(
                date,
                style = dateStyle,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
    }
}

/** Есть ли вторая неделя: дней больше семи. Иначе переключателя нет, а по нажатию на неё была бы пустая карточка. */
internal fun hasNextWeek(daysCount: Int): Boolean = daysCount > WEEK_DAYS

/** Карточка со списком дней одной недели плашками, как «7 дней» на страницах показателей. [week]: 0 эта неделя, 1 следующая. */
@Composable
private fun DaysCard(
    days: List<DayForecast>,
    week: Int,
    onWeek: (Int) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) = OnGlass(LocalGlass.current) {
    val palette = LocalPogodaPalette.current
    val shown = remember(days, week) { days.drop(week * WEEK_DAYS).take(WEEK_DAYS) }
    val spans = remember(shown) { TemperatureRange.layout(shown) }
    val today = remember(days) { days.first().date }
    // Колонки по самому длинному тексту недели (не уже прежних): полоски стоят ровно, цифры и «Сегодня» не обрезаются.
    val columns = dayColumns(shown, today)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Строка в два яруса, если в одну не помещается (крупный шрифт, узкое окно; 17.12.2026: «Сегод» и «10ᶜ» на 320 dp).
        val tiered = largeFont() || columns.oneRow > maxWidth - DaysCardSides
        Column(
            Modifier
                .fillMaxWidth()
                .glassCard(RoundedCornerShape(24.dp), LocalGlass.current)
                .padding(DayRowInset),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (hasNextWeek(days.size)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = DayRowInset).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    WeekSwitch(week, onWeek)
                }
            }
            shown.forEachIndexed { index, day ->
                DayRow(
                    day = day,
                    isToday = day.date == today,
                    span = spans[index],
                    columns = columns,
                    tiered = tiered,
                    onClick = { onOpenDay(day.date) },
                )
            }
        }
    }
}

/** Поле карточки до плашки дня и такое же поле внутри плашки. */
private val DayRowInset = 8.dp

/** Поля карточки дней и плашки слева и справа вместе. */
private val DaysCardSides = DayRowInset * 4

/** Переключатель «Эта неделя» / «Следующая неделя» (Дима 26.11.2026: вместо «7 дней» / «14 дней», чтобы дни не повторялись). */
@Composable
private fun WeekSwitch(week: Int, onWeek: (Int) -> Unit) {
    val palette = LocalPogodaPalette.current
    val options = listOf(0 to R.string.forecast_this_week, 1 to R.string.forecast_next_week)
    val group = Modifier
        .clip(RoundedCornerShape(14.dp))
        .background(palette.glassLine)
        .padding(3.dp)
        .selectableGroup()
    if (largeFont()) {
        // Крупный шрифт: варианты друг под другом во всю ширину; в половине ширины «Следующая» рвалась посреди слова (стенд 12.12).
        Column(Modifier.fillMaxWidth().then(group), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            options.forEach { (index, label) -> WeekOption(stringResource(label), index == week, Modifier.fillMaxWidth()) { onWeek(index) } }
        }
        return
    }
    Row(group, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEach { (index, label) -> WeekOption(stringResource(label), index == week, Modifier) { onWeek(index) } }
    }
}

/** Один вариант переключателя недель. */
@Composable
private fun WeekOption(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val palette = LocalPogodaPalette.current
    Box(
        modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .then(if (selected) Modifier.background(palette.button2) else Modifier)
            .focusRing(RoundedCornerShape(Radius.Medium))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = pogodaText(13f, 600, color = if (selected) palette.ink else palette.ink2),
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Строка дня: название и дата, значок, вероятность и количество осадков, наименьшая температура,
 * полоска температур и наибольшая температура. Одинаковая на обеих неделях. При [tiered] (крупный шрифт или тесно)
 * строка в два яруса: сверху день и дата, снизу всё остальное (макет 11.12.2026).
 */
@Composable
private fun DayRow(
    day: DayForecast,
    isToday: Boolean,
    span: RangeSpan,
    columns: DayColumns,
    tiered: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPogodaPalette.current
    val locale = LocalLocale.current.platformLocale
    val dayNames = stringArrayResource(R.array.days_short).toList()
    val name = if (isToday) stringResource(R.string.today) else dayName(day.date, dayNames)
    val nameStyle = DayNameStyle
    val dateStyle = DayDateStyle.copy(color = palette.ink2)
    val shape = RoundedCornerShape(Radius.Medium)
    val rowModifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 52.dp)
        .clip(shape)
        .background(palette.surfaceNested())
        .focusRing(shape)
        .clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = DayRowInset)
        .semantics(mergeDescendants = true) {}
    if (tiered) {
        Column(rowModifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, style = nameStyle, modifier = Modifier.alignByBaseline())
                Text(shortDate(day.date, locale), style = dateStyle, modifier = Modifier.alignByBaseline())
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DayGlyph(day, LargeGlyphSize)
                PrecipitationCell(day, locale, Modifier.width(columns.precipitation))
                DayTemperatures(day, span, columns.temperature)
            }
        }
        return
    }
    Row(rowModifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DayRowGap)) {
        Column(Modifier.width(columns.name)) {
            Text(name, style = nameStyle, maxLines = 1, softWrap = false)
            Text(shortDate(day.date, locale), style = dateStyle, maxLines = 1, softWrap = false)
        }
        DayGlyph(day, 24.dp)
        PrecipitationCell(day, locale, Modifier.width(maxOf(columns.precipitation, PrecipitationColumnWidth)))
        DayTemperatures(day, span, maxOf(columns.temperature, TemperatureColumnWidth))
    }
}

/** Значок погоды дня в ячейке чуть шире самого значка. */
@Composable
private fun DayGlyph(day: DayForecast, size: Dp) {
    Box(Modifier.width(size + 2.dp), contentAlignment = Alignment.Center) {
        SmallWeatherGlyph(
            day.condition,
            isDay = true,
            wet = isStormWet(day.precipitationMm),
            size = size,
            description = if (day.isDrizzle) stringResource(R.string.wx_drizzle) else conditionName(day.condition),
            drizzle = day.isDrizzle,
        )
    }
}

/** Наименьшая температура, полоска дня и наибольшая; колонки цифр шириной [width]. */
@Composable
private fun RowScope.DayTemperatures(day: DayForecast, span: RangeSpan, width: Dp) {
    val palette = LocalPogodaPalette.current
    Text(
        temperatureText(day.min),
        style = pogodaText(15f, 500, color = palette.ink2, tabular = true),
        textAlign = TextAlign.End,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.width(width),
    )
    RangeBar(span, Modifier.weight(1f))
    Text(
        temperatureText(day.max),
        style = pogodaText(15f, 700, tabular = true),
        textAlign = TextAlign.End,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.width(width),
    )
}

/**
 * Ширина колонок дня, осадков и температур по самому длинному тексту (см. [dayColumns]) и сколько займёт строка
 * в один ярус ([oneRow]: колонки, значок, полоска не уже [MinRangeBar] и промежутки).
 */
private class DayColumns(val name: Dp, val precipitation: Dp, val temperature: Dp) {
    val oneRow: Dp = name + maxOf(precipitation, PrecipitationColumnWidth) + maxOf(temperature, TemperatureColumnWidth) * 2 +
        26.dp + MinRangeBar + DayRowGap * 5
}

/** Полоска температур в строке в один ярус не уже этого. */
private val MinRangeBar = 40.dp

/** Промежуток между колонками строки дня. */
private val DayRowGap = 7.dp

/** Колонки по самому длинному тексту показанных дней тем же стилем, что в строке: ничего не обрезается, полоски ровно. */
@Composable
private fun dayColumns(days: List<DayForecast>, today: LocalDate): DayColumns {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val locale = LocalLocale.current.platformLocale
    val unit = stringResource(R.string.mm_unit)
    val todayName = stringResource(R.string.today)
    val dayNames = stringArrayResource(R.array.days_short).toList()
    return remember(days, density, locale, unit, todayName, dayNames) {
        fun width(text: String, style: TextStyle) = measurer.measure(text, style, softWrap = false, maxLines = 1).size.width
        val name = days.maxOfOrNull {
            val title = if (it.date == today) todayName else dayName(it.date, dayNames)
            maxOf(width(title, DayNameStyle), width(shortDate(it.date, locale), DayDateStyle))
        } ?: 0
        val precipitation = days.maxOfOrNull { maxOf(width(probabilityLine(it), ProbabilityStyle), width(amountLine(it, locale, unit), AmountStyle)) } ?: 0
        val temperature = days.maxOfOrNull { maxOf(width(temperatureText(it.min), TemperatureStyle), width(temperatureText(it.max), TemperatureStyle)) } ?: 0
        with(density) { DayColumns(maxOf(name.toDp() + 2.dp, DayColumnWidth), precipitation.toDp() + 2.dp, temperature.toDp() + 2.dp) }
    }
}

/** Значок дня при крупном шрифте: значки растут не больше чем в 1,3 раза (design-system-details §4). */
private val LargeGlyphSize = 30.dp

private val DayColumnWidth = 62.dp
private val PrecipitationColumnWidth = 66.dp
private val TemperatureColumnWidth = 36.dp

/** Вероятность осадков (жирным) и их количество в миллиметрах. */
@Composable
private fun PrecipitationCell(day: DayForecast, locale: Locale, modifier: Modifier) {
    val palette = LocalPogodaPalette.current
    val unit = stringResource(R.string.mm_unit)
    Column(modifier) {
        Text(probabilityLine(day), style = ProbabilityStyle, maxLines = 1, softWrap = false)
        Text(amountLine(day, locale, unit), style = AmountStyle.copy(color = palette.ink2), maxLines = 1, softWrap = false)
    }
}

/** Вероятность осадков текстом или «–». */
private fun probabilityLine(day: DayForecast): String = day.precipitationProbability?.let { percentText(it) } ?: "–"

/** Количество осадков с единицей или «–». */
private fun amountLine(day: DayForecast, locale: Locale, unit: String): String =
    dayAmountText(day.precipitationMm, day.isDrizzle, locale).let { if (it.isEmpty()) "–" else "$it $unit" }

private val ProbabilityStyle = pogodaText(13f, 700, lineHeight = 1.15f, tabular = true)
private val AmountStyle = pogodaText(11f, 500, lineHeight = 1.15f, tabular = true)
private val TemperatureStyle = pogodaText(15f, 700, tabular = true)
private val DayNameStyle = pogodaText(15f, 700, lineHeight = 1.15f)
private val DayDateStyle = pogodaText(11f, 500, lineHeight = 1.15f)

/** Полоска температур дня на общей шкале: от синего (холодно) к оранжевому (тепло). */
@Composable
private fun RangeBar(span: RangeSpan, modifier: Modifier = Modifier) {
    val palette = LocalPogodaPalette.current
    Canvas(modifier.height(5.dp)) {
        val radius = CornerRadius(size.height / 2f)
        drawRoundRect(palette.glassLine, size = size, cornerRadius = radius)
        val start = span.start * size.width
        val width = span.width * size.width
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(palette.accent, palette.warning),
                startX = start,
                endX = start + width,
            ),
            topLeft = Offset(start, 0f),
            size = Size(width, size.height),
            cornerRadius = radius,
        )
    }
}
