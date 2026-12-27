package io.github.dumahuch.pogodaapp.ui.forecast

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.lerp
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
import androidx.compose.ui.util.lerp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.RangeSpan
import io.github.dumahuch.pogodaapp.forecast.TemperatureRange
import io.github.dumahuch.pogodaapp.forecast.TemperatureTone
import io.github.dumahuch.pogodaapp.forecast.WeekSummaries
import io.github.dumahuch.pogodaapp.forecast.dayAmountText
import io.github.dumahuch.pogodaapp.home.HomeUiState
import io.github.dumahuch.pogodaapp.home.isStormWet
import io.github.dumahuch.pogodaapp.home.temperatureText
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.LocalScreenClock
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.components.DayRowsSkeleton
import io.github.dumahuch.pogodaapp.ui.components.LineIcons
import io.github.dumahuch.pogodaapp.ui.components.LocalGlass
import io.github.dumahuch.pogodaapp.ui.components.OnGlass
import io.github.dumahuch.pogodaapp.ui.components.RowLine
import io.github.dumahuch.pogodaapp.ui.components.RowOverhang
import io.github.dumahuch.pogodaapp.ui.components.RowShape
import io.github.dumahuch.pogodaapp.ui.components.bottomContentPadding
import io.github.dumahuch.pogodaapp.ui.components.glassCard
import io.github.dumahuch.pogodaapp.ui.components.lineBelow
import io.github.dumahuch.pogodaapp.ui.components.listRow
import io.github.dumahuch.pogodaapp.ui.components.scrollEdgeFade
import io.github.dumahuch.pogodaapp.ui.components.systemButtonsHeight
import io.github.dumahuch.pogodaapp.ui.drawGlowBar
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.home.HomeActions
import io.github.dumahuch.pogodaapp.ui.home.NoPermissionTop
import io.github.dumahuch.pogodaapp.ui.home.SmallWeatherGlyph
import io.github.dumahuch.pogodaapp.ui.home.StateCard
import io.github.dumahuch.pogodaapp.ui.home.StateTop
import io.github.dumahuch.pogodaapp.ui.home.conditionName
import io.github.dumahuch.pogodaapp.ui.largeFont
import io.github.dumahuch.pogodaapp.ui.sky.ReportSkyScroll
import io.github.dumahuch.pogodaapp.ui.sunmoon.rgb
import io.github.dumahuch.pogodaapp.weather.DayForecast
import io.github.dumahuch.pogodaapp.weather.Forecast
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
            .scrollEdgeFade(scroll, under = systemButtonsHeight())
            .verticalScroll(scroll),
    ) {
        val today = (state as? HomeUiState.Content)?.let { LocalScreenClock.current().atZone(it.forecast.zone).toLocalDate() }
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
                        val summary = WeekSummaries.of(upcoming.drop(shownWeek * WEEK_DAYS))
                        val onSwitch = onWeek.takeIf { hasNextWeek(upcoming.size) }
                        // Карточка с переключателем остаётся и тогда, когда дней второй недели слишком мало для фразы.
                        if (summary != null || onSwitch != null) WeekSummaryCard(summary, todayDate, shownWeek, onSwitch)
                        DaysCard(days = upcoming, week = shownWeek, onOpenDay = onOpenDay)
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
    val titleStyle = TextRole.Screen
    val dateStyle = TextRole.body(palette.ink2)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Дата рядом с заголовком, только если между ними остаётся просвет («Sonne & Mond» и дата на окне 360 dp стояли
        // вплотную, 24.12.2026); иначе и при крупном шрифте она под заголовком.
        val room = with(LocalDensity.current) { (maxWidth - TitleDateGap).roundToPx() }
        val below = largeFont() ||
            (date != null && measurer.measure(title, titleStyle).size.width + measurer.measure(date, dateStyle).size.width > room)
        if (below) {
            Column(Modifier.fillMaxWidth().heightIn(min = 40.dp)) {
                Text(title, style = titleStyle, modifier = Modifier.semantics { heading() })
                if (date != null) Text(date, style = dateStyle)
            }
        } else {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 40.dp),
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
    }
}

/** Наименьший просвет между заголовком страницы и датой в одной строке. */
private val TitleDateGap = 12.dp

/** Есть ли вторая неделя: дней больше семи. Иначе переключателя нет, а по нажатию на неё была бы пустая карточка. */
internal fun hasNextWeek(daysCount: Int): Boolean = daysCount > WEEK_DAYS

/** Карточка со списком дней одной недели: строки через линию, подложка у «Сегодня». [week]: 0 эта неделя, 1 следующая. */
@Composable
private fun DaysCard(
    days: List<DayForecast>,
    week: Int,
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
        // И во второй ярус всё не входит (крупный шрифт на 320 dp, мороз «−11°»): температуры отдельной строкой.
        val split = tiered && columns.secondTier > maxWidth - DaysCardSides
        Column(
            Modifier
                .fillMaxWidth()
                .glassCard(RoundedCornerShape(24.dp), LocalGlass.current)
                .padding(RowOverhang),
        ) {
            val todayIndex = shown.indexOfFirst { it.date == today }
            shown.forEachIndexed { index, day ->
                DayRow(
                    day = day,
                    isToday = day.date == today,
                    span = spans[index],
                    columns = columns,
                    tiered = tiered,
                    split = split,
                    onClick = { onOpenDay(day.date) },
                )
                if (index < shown.lastIndex) RowLine(Modifier.padding(horizontal = RowOverhang), lineBelow(index, todayIndex))
            }
        }
    }
}

/** Поля карточки дней и строки в ней слева и справа вместе. */
private val DaysCardSides = RowOverhang * 4

/** Наименьшая высота строки дня. */
private val DayRowHeight = 56.dp

/**
 * Строка дня: название и дата, значок, вероятность и количество осадков, наименьшая температура,
 * полоска температур и наибольшая температура. Одинаковая на обеих неделях. При [tiered] (крупный шрифт или тесно)
 * строка в два яруса: сверху день и дата, снизу всё остальное (макет 11.12.2026). При [split] и второму ярусу тесно:
 * температуры уходят в третий.
 */
@Composable
private fun DayRow(
    day: DayForecast,
    isToday: Boolean,
    span: RangeSpan,
    columns: DayColumns,
    tiered: Boolean,
    split: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPogodaPalette.current
    val locale = LocalLocale.current.platformLocale
    val dayNames = stringArrayResource(R.array.days_short).toList()
    val name = if (isToday) stringResource(R.string.today) else dayName(day.date, dayNames)
    val nameStyle = DayNameStyle
    val dateStyle = DayDateStyle.copy(color = palette.ink2)
    val rowModifier = Modifier
        .fillMaxWidth()
        .heightIn(min = DayRowHeight)
        .listRow(isToday, palette)
        .focusRing(RowShape)
        .clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = RowOverhang)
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
                if (!split) DayTemperatures(day, span, columns.temperature)
            }
            if (split) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DayTemperatures(day, span, columns.temperature)
                }
            }
        }
        return
    }
    Row(rowModifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DayRowGap)) {
        Column(Modifier.width(columns.name)) {
            Text(name, style = nameStyle, maxLines = 1, softWrap = false)
            Text(shortDate(day.date, locale), style = dateStyle, maxLines = 1, softWrap = false)
        }
        DayGlyph(day, GlyphSize)
        PrecipitationCell(day, locale, Modifier.width(maxOf(columns.precipitation, PrecipitationColumnWidth)))
        DayTemperatures(day, span, maxOf(columns.temperature, TemperatureColumnWidth))
    }
}

/** Значок погоды дня. */
@Composable
private fun DayGlyph(day: DayForecast, size: Dp) {
    SmallWeatherGlyph(
        day.condition,
        isDay = true,
        wet = isStormWet(day.precipitationMm),
        size = size,
        description = if (day.isDrizzle) stringResource(R.string.wx_drizzle) else conditionName(day.condition),
        drizzle = day.isDrizzle,
    )
}

/** Наименьшая температура, полоска дня и наибольшая; колонки цифр шириной [width]. */
@Composable
private fun RowScope.DayTemperatures(day: DayForecast, span: RangeSpan, width: Dp) {
    val palette = LocalPogodaPalette.current
    Text(
        temperatureText(day.min),
        style = TextRole.body(palette.ink2),
        textAlign = TextAlign.End,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.width(width),
    )
    RangeBar(span, day.min, day.max, Modifier.weight(1f))
    Text(
        temperatureText(day.max),
        style = TemperatureStyle,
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
        GlyphSize + MinRangeBar + DayRowGap * 5

    /** Сколько занимает второй ярус: значок, осадки, температуры, полоска и промежутки. */
    val secondTier: Dp = LargeGlyphSize + precipitation + temperature * 2 + MinRangeBar + 8.dp * 4
}

/** Полоска температур в строке в один ярус не уже этого. */
private val MinRangeBar = 40.dp

/** Промежуток между колонками строки дня. */
private val DayRowGap = 8.dp

/** Колонки по самому длинному тексту показанных дней тем же стилем, что в строке: ничего не обрезается, полоски ровно. */
@Composable
private fun dayColumns(days: List<DayForecast>, today: LocalDate): DayColumns {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val locale = LocalLocale.current.platformLocale
    val unit = stringResource(R.string.mm_unit)
    val dry = stringResource(R.string.pg_rain_dry)
    val todayName = stringResource(R.string.today)
    val dayNames = stringArrayResource(R.array.days_short).toList()
    return remember(days, density, locale, unit, dry, todayName, dayNames) {
        fun width(text: String, style: TextStyle) = measurer.measure(text, style, softWrap = false, maxLines = 1).size.width
        val name = days.maxOfOrNull {
            val title = if (it.date == today) todayName else dayName(it.date, dayNames)
            maxOf(width(title, DayNameStyle), width(shortDate(it.date, locale), DayDateStyle))
        } ?: 0
        val precipitation = days.maxOfOrNull { maxOf(width(probabilityLine(it).orEmpty(), ProbabilityStyle), width(amountLine(it, locale, unit, dry), AmountStyle)) } ?: 0
        val temperature = days.maxOfOrNull { maxOf(width(temperatureText(it.min), TemperatureStyle), width(temperatureText(it.max), TemperatureStyle)) } ?: 0
        with(density) { DayColumns(maxOf(name.toDp() + 2.dp, DayColumnWidth), precipitation.toDp() + 2.dp, temperature.toDp() + 2.dp) }
    }
}

/** Значок дня. */
private val GlyphSize = 26.dp

/** Значок дня при крупном шрифте: значки растут не больше чем в 1,3 раза (design-system-details §4). */
private val LargeGlyphSize = 30.dp

private val DayColumnWidth = 64.dp
private val PrecipitationColumnWidth = 52.dp
private val TemperatureColumnWidth = 30.dp

/** Вероятность осадков и под ней их количество в миллиметрах или «сухо». */
@Composable
private fun PrecipitationCell(day: DayForecast, locale: Locale, modifier: Modifier) {
    val palette = LocalPogodaPalette.current
    val unit = stringResource(R.string.mm_unit)
    Column(modifier) {
        probabilityLine(day)?.let { Text(it, style = ProbabilityStyle, maxLines = 1, softWrap = false) }
        Text(amountLine(day, locale, unit, stringResource(R.string.pg_rain_dry)), style = AmountStyle.copy(color = palette.ink2), maxLines = 1, softWrap = false)
    }
}

/** Вероятность осадков текстом; пусто, если модель на этот день её не даёт. */
private fun probabilityLine(day: DayForecast): String? = day.precipitationProbability?.let { percentText(it) }

/** Количество осадков с единицей или [dry]. */
private fun amountLine(day: DayForecast, locale: Locale, unit: String, dry: String): String =
    dayAmountText(day.precipitationMm, day.isDrizzle, locale).let { if (it.isEmpty()) dry else "$it $unit" }

private val ProbabilityStyle = TextRole.strong()
private val AmountStyle = TextRole.caption()
private val TemperatureStyle = TextRole.strong()
private val DayNameStyle = TextRole.strong()
private val DayDateStyle = TextRole.caption()

/**
 * Полоска температур дня от [low] до [high] на общей для недели дорожке. Цвет по шкале «Карты» ([TemperatureTone]),
 * вокруг мягкий свет того же цвета, на светлом стекле тонкий тёмный контур.
 */
@Composable
private fun RangeBar(span: RangeSpan, low: Double, high: Double, modifier: Modifier = Modifier) {
    val palette = LocalPogodaPalette.current
    val smoke = palette.smoke.coerceIn(0f, 1f)
    val colors = remember(low, high, smoke) { List(BAR_SAMPLES) { rangeColor(low + (high - low) * it / (BAR_SAMPLES - 1), smoke) } }
    Canvas(modifier.height(8.dp)) {
        drawRoundRect(palette.ink.copy(alpha = lerp(TRACK_ON_LIGHT, TRACK_ON_DARK, smoke)), size = size, cornerRadius = CornerRadius(size.height / 2f))
        // День почти без перепада остаётся точкой в толщину полоски, а не пропадает.
        val width = maxOf(span.width * size.width, size.height)
        val start = (span.start * size.width).coerceAtMost(size.width - width)
        val middle = colors[BAR_SAMPLES / 2]
        drawGlowBar(
            brush = Brush.horizontalGradient(colors, startX = start, endX = start + width),
            glow = middle,
            edge = lerp(middle, Color.Black, BAR_EDGE_DARKER).copy(alpha = 1f - smoke),
            at = Offset(start, 0f),
            size = Size(width, size.height),
        )
    }
}

/** Цвет [celsius] на полоске между светлым небом ([smoke] 0) и тёмным (1). */
private fun rangeColor(celsius: Double, smoke: Float): Color =
    lerp(rgb(TemperatureTone.of(celsius, onLight = true)), rgb(TemperatureTone.of(celsius, onLight = false)), smoke)

/** Сколько точек шкалы берёт полоска: между ними цвет плавный. */
private const val BAR_SAMPLES = 5

/** Дорожка под полоской: доля цвета текста. */
private const val TRACK_ON_LIGHT = 0.15f
private const val TRACK_ON_DARK = 0.20f

/** Насколько контур темнее самой полоски. */
private const val BAR_EDGE_DARKER = 0.36f
