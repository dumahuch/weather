package io.github.dumahuch.pogodaapp.ui.forecast

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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
import io.github.dumahuch.pogodaapp.ui.pogodaText
import io.github.dumahuch.pogodaapp.ui.sky.ReportSkyScroll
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

/** Крупный заголовок страницы и справа от него дата. */
@Composable
internal fun PageTitle(title: String, date: String?, modifier: Modifier = Modifier) {
    val palette = LocalPogodaPalette.current
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(title, style = pogodaText(34f, 300, lineHeight = 1.1f, letterSpacing = (-0.68f).sp))
        if (date != null) {
            Text(
                date,
                style = pogodaText(13f, 500, color = palette.ink2),
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
    }
}

/** Есть ли вторая неделя: дней больше семи. Иначе переключателя нет, а по нажатию на неё была бы пустая карточка. */
internal fun hasNextWeek(daysCount: Int): Boolean = daysCount > WEEK_DAYS

/** Карточка со списком дней одной недели. [week]: 0 эта неделя, 1 следующая. */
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
    Column(
        modifier
            .fillMaxWidth()
            .glassCard(RoundedCornerShape(24.dp), LocalGlass.current)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        if (hasNextWeek(days.size)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                WeekSwitch(week, onWeek)
            }
        }
        shown.forEachIndexed { index, day ->
            if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(palette.glassLine))
            DayRow(
                day = day,
                isToday = day.date == today,
                span = spans[index],
                onClick = { onOpenDay(day.date) },
            )
        }
    }
}

/** Переключатель «Эта неделя» / «Следующая неделя» (Дима 26.11.2026: вместо «7 дней» / «14 дней», чтобы дни не повторялись). */
@Composable
private fun WeekSwitch(week: Int, onWeek: (Int) -> Unit) {
    val palette = LocalPogodaPalette.current
    val options = listOf(0 to R.string.forecast_this_week, 1 to R.string.forecast_next_week)
    Row(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(palette.glassLine)
            .padding(3.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { (index, label) ->
            val selected = index == week
            Box(
                Modifier
                    .heightIn(min = 48.dp)
                    .widthIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .then(if (selected) Modifier.background(palette.button2) else Modifier)
                    .focusRing(RoundedCornerShape(Radius.Medium))
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onWeek(index) })
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(label),
                    style = pogodaText(13f, 600, color = if (selected) palette.ink else palette.ink2),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * Строка дня: название и дата, значок, вероятность и количество осадков, наименьшая температура,
 * полоска температур и наибольшая температура. Одинаковая на обеих неделях.
 */
@Composable
private fun DayRow(
    day: DayForecast,
    isToday: Boolean,
    span: RangeSpan,
    onClick: () -> Unit,
) {
    val palette = LocalPogodaPalette.current
    val locale = LocalLocale.current.platformLocale
    val dayNames = stringArrayResource(R.array.days_short).toList()
    val name = if (isToday) stringResource(R.string.today) else dayName(day.date, dayNames)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .focusRing(RoundedCornerShape(Radius.Medium))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Column(Modifier.width(DayColumnWidth)) {
            Text(name, style = pogodaText(15f, 700, lineHeight = 1.15f), maxLines = 1, softWrap = false)
            Text(
                shortDate(day.date, locale),
                style = pogodaText(11f, 500, color = palette.ink2, lineHeight = 1.15f),
                maxLines = 1,
                softWrap = false,
            )
        }
        Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) {
            SmallWeatherGlyph(
                day.condition,
                isDay = true,
                wet = isStormWet(day.precipitationMm),
                size = 24.dp,
                description = if (day.isDrizzle) stringResource(R.string.wx_drizzle) else conditionName(day.condition),
                drizzle = day.isDrizzle,
            )
        }
        PrecipitationCell(day, locale, Modifier.width(PrecipitationColumnWidth))
        Text(
            temperatureText(day.min),
            style = pogodaText(15f, 500, color = palette.ink2, tabular = true),
            textAlign = TextAlign.End,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(TemperatureColumnWidth),
        )
        RangeBar(span, Modifier.weight(1f))
        Text(
            temperatureText(day.max),
            style = pogodaText(15f, 700, tabular = true),
            textAlign = TextAlign.End,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(TemperatureColumnWidth),
        )
    }
}

private val DayColumnWidth = 62.dp
private val PrecipitationColumnWidth = 66.dp
private val TemperatureColumnWidth = 36.dp

/** Вероятность осадков (жирным) и их количество в миллиметрах. */
@Composable
private fun PrecipitationCell(day: DayForecast, locale: Locale, modifier: Modifier) {
    val palette = LocalPogodaPalette.current
    val probability = day.precipitationProbability?.let { percentText(it) } ?: "–"
    val amount = dayAmountText(day.precipitationMm, day.isDrizzle, locale)
    val unit = stringResource(R.string.mm_unit)
    Column(modifier) {
        Text(probability, style = pogodaText(13f, 700, lineHeight = 1.15f, tabular = true), maxLines = 1, softWrap = false)
        Text(
            if (amount.isEmpty()) "–" else "$amount $unit",
            style = pogodaText(11f, 500, color = palette.ink2, lineHeight = 1.15f, tabular = true),
            maxLines = 1,
            softWrap = false,
        )
    }
}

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
