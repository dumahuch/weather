package io.github.dumahuch.pogodaapp.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.DayComparison
import io.github.dumahuch.pogodaapp.forecast.Metric
import io.github.dumahuch.pogodaapp.forecast.SkyNote
import io.github.dumahuch.pogodaapp.forecast.Tomorrow
import io.github.dumahuch.pogodaapp.forecast.continuationCase
import io.github.dumahuch.pogodaapp.forecast.skyToday
import io.github.dumahuch.pogodaapp.home.HeroIcon
import io.github.dumahuch.pogodaapp.home.HomeUiState
import io.github.dumahuch.pogodaapp.home.heroDigitsSize
import io.github.dumahuch.pogodaapp.home.heroIconFor
import io.github.dumahuch.pogodaapp.home.isStormWet
import io.github.dumahuch.pogodaapp.home.isStrongWind
import io.github.dumahuch.pogodaapp.home.temperatureDigits
import io.github.dumahuch.pogodaapp.home.temperatureText
import io.github.dumahuch.pogodaapp.tour.TourTarget
import io.github.dumahuch.pogodaapp.ui.DataHue
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.LocalScreenClock
import io.github.dumahuch.pogodaapp.ui.QuietInk
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.components.LineIcons
import io.github.dumahuch.pogodaapp.ui.forecast.percentText
import io.github.dumahuch.pogodaapp.ui.scaled
import io.github.dumahuch.pogodaapp.ui.tour.tourAnchor
import io.github.dumahuch.pogodaapp.weather.Condition
import kotlin.math.roundToInt

// Блок погоды «Главной»: общий вид страницы, сегодня и завтра. Листает их [HomeDays].

/** Раскладка блока: в две колонки на широком окне и крупнее на очень широком. */
internal data class DayFrame(val twoColumns: Boolean = false, val expanded: Boolean = false)

/** Что показывает одна страница блока. [icon] пусто при ясной погоде; [night]: небо за блоком ночное. */
internal class DayFace(
    val temperature: Double,
    val icon: HeroIcon?,
    val night: Boolean,
    val title: String,
    val max: Double,
    val min: Double,
    val note: String,
    val captions: List<Caption>,
)

/**
 * Одна страница (вариант «В», всё по центру): огромная температура со значком справа, состояние, максимум и минимум,
 * строка второстепенного текста и строка показателей. Лента «По часам» стоит ниже и не сдвигается.
 */
@Composable
internal fun DayBlock(
    face: DayFace,
    heroScale: Float,
    frame: DayFrame,
    heroModifier: Modifier = Modifier,
    sideModifier: Modifier = Modifier,
    captionsModifier: Modifier = Modifier,
    onOpenMetric: (Metric) -> Unit = {},
) {
    val palette = LocalPogodaPalette.current
    val noteColor = QuietInk.text(palette.ink, palette.infoBackdrop)
    val expanded = frame.expanded
    val hero: @Composable (Modifier) -> Unit = { modifier ->
        HeroBlock(
            digits = temperatureDigits(face.temperature),
            digitsSize = heroDigitsSize(face.temperature),
            description = temperatureText(face.temperature),
            icon = face.icon,
            iconStyle = LocalWeatherIconStyle.current,
            night = face.night,
            modifier = modifier,
            scale = heroScale,
        )
    }
    if (frame.twoColumns) {
        // Широкое окно (вариант 2, Дима 20.12.2026): слева температура со значком, справа слова и показатели, всё слева
        // направо по строкам. Узкие окна остаются прежними: по центру в одну колонку.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = HOME_SIDE_PADDING).then(heroModifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(HERO_COLUMN_SHARE)) { hero(Modifier) }
            Column(Modifier.weight(1f - HERO_COLUMN_SHARE).then(sideModifier).padding(start = 8.dp)) {
                Text(face.title, style = TextRole.headline().scaled(if (expanded) WIDE_TITLE else WIDE_TITLE_LOW))
                HighLowRow(face.max, face.min, Modifier.padding(top = 6.dp), textScale = if (expanded) 1.5f else 1.25f)
                Text(
                    text = face.note,
                    style = TextRole.body(noteColor).scaled(if (expanded) WIDE_NOTE else 1f),
                    modifier = Modifier.padding(top = 4.dp),
                )
                CaptionRow(face.captions, Modifier.padding(top = 8.dp).then(captionsModifier), onOpen = onOpenMetric)
            }
        }
        return
    }
    Column(Modifier.fillMaxWidth()) {
        hero(heroModifier)
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                face.title,
                style = TextRole.headline(),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp),
            )
            HighLowRow(face.max, face.min, Modifier.padding(top = 6.dp))
            Text(
                text = face.note,
                style = TextRole.body(noteColor),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
            // Отступ 8 dp: у самих показателей отступ по высоте стал на 4 dp больше (см. [CaptionRow]), строка стоит там же.
            CaptionRow(face.captions, Modifier.padding(top = 8.dp).then(captionsModifier), onOpen = onOpenMetric)
        }
    }
}

/**
 * Погода сейчас: температура со значком, состояние, максимум и минимум календарного дня, «Ощущается как» и строка
 * показателей (влажность, ветер, что ещё ожидается сегодня).
 */
@Composable
internal fun TodayBlock(
    state: HomeUiState.Content,
    heroScale: Float,
    frame: DayFrame,
    heroModifier: Modifier,
    sideModifier: Modifier,
    onOpenMetric: (Metric) -> Unit,
) {
    val forecast = state.forecast
    val current = forecast.current
    val now = LocalScreenClock.current()
    val details = remember(forecast, now) { forecast.detailsAt(now) }
    val condition = current.condition
    val drizzleNow = condition == Condition.Rain && current.drizzle
    // На экране проверки значок «что ожидается» следует за подставленной погодой, как и большой.
    val shown = LocalHeroConditionOverride.current ?: condition
    // Что ещё ожидается сегодня; идущий дождь, виденный радаром, не теряется, даже если в часах его нет.
    val sky = remember(forecast, now, shown, drizzleNow) { skyToday(forecast, now, shown, drizzleNow) }
    val dash = "–"
    val kmh = stringResource(R.string.kmh_unit)
    val humidityText = details?.humidity?.let(::percentText) ?: dash
    val windText = details?.windKmh?.let { "${it.roundToInt()}\u00A0$kmh" } ?: dash
    val skyTime = sky?.let { skyTimeText(it.time) } ?: dash
    val skyDescription = sky?.let { "${skyKindName(it)}: $skyTime" } ?: dash
    val captions = listOf(
        Caption(
            LineIcons.Drop,
            DataHue.Humidity,
            humidityText,
            "${stringResource(R.string.tile_humidity)} $humidityText",
            metric = Metric.Humidity,
            level = details?.humidity?.let { it / 100f },
        ),
        Caption(LineIcons.Wind, DataHue.Wind, windText, "${stringResource(R.string.tile_wind_now)} $windText", metric = Metric.Wind),
        Caption(
            LineIcons.Rain,
            DataHue.Rain,
            skyTime,
            skyDescription,
            wide = true,
            metric = Metric.Precipitation,
            glyph = sky?.let(::skyGlyph),
        ),
    )
    val heroDay = LocalHeroSolarHourOverride.current?.let { it in DAY_FROM_HOUR..DAY_TO_HOUR } ?: current.isDay
    DayBlock(
        DayFace(
            temperature = current.temperature,
            icon = heroIconFor(
                shown,
                isDay = heroDay,
                windy = LocalHeroWindOverride.current ?: isStrongWind(details?.windKmh),
                wet = LocalHeroWetOverride.current ?: isStormWet(current.precipitationMm),
                // Экран проверки подставляет вид без мороси (если не нажата «Морось»): тогда значок по подставленному виду.
                drizzle = LocalHeroDrizzleOverride.current || (LocalHeroConditionOverride.current == null && drizzleNow),
            ),
            night = !heroDay,
            title = if (drizzleNow) stringResource(R.string.wx_drizzle) else conditionName(condition),
            max = forecast.today.max,
            min = forecast.today.min,
            note = "${stringResource(R.string.feels_like)} ${temperatureText(current.feelsLike)}",
            captions = captions,
        ),
        heroScale,
        frame,
        heroModifier,
        sideModifier,
        Modifier.tourAnchor(TourTarget.Captions),
        onOpenMetric,
    )
}

/**
 * Погода завтра в том же виде: крупно дневной максимум, вместо «Ощущается как» сравнение с сегодня. Показатели не
 * нажимаются: их страницы рассказывают про сегодня. [night] про небо за блоком, а оно остаётся сегодняшним.
 */
@Composable
internal fun TomorrowBlock(tomorrow: Tomorrow, night: Boolean, heroScale: Float, frame: DayFrame, sideModifier: Modifier = Modifier) {
    val day = tomorrow.day
    val sky = tomorrow.sky
    val worst = tomorrow.worst
    val dash = "–"
    val humidityText = tomorrow.humidity?.let(::percentText) ?: dash
    val windText = "${day.windMaxKmh.roundToInt()}\u00A0${stringResource(R.string.kmh_unit)}"
    val skyTime = skyTimeText(worst.time)
    val glyph = skyGlyph(sky).copy(isDay = true)
    DayBlock(
        DayFace(
            temperature = day.max,
            icon = heroIconFor(glyph.condition, isDay = true, windy = isStrongWind(day.windMaxKmh), wet = glyph.wet, drizzle = glyph.drizzle),
            night = night,
            title = stringResource(R.string.tomorrow_sky, continuationCase(skyKindName(sky), LocalLocale.current.platformLocale)),
            max = day.max,
            min = day.min,
            note = comparisonText(tomorrow.comparison),
            captions = listOf(
                Caption(
                    LineIcons.Drop,
                    DataHue.Humidity,
                    humidityText,
                    "${stringResource(R.string.tile_humidity)} $humidityText",
                    level = tomorrow.humidity?.let { it / 100f },
                ),
                Caption(LineIcons.Wind, DataHue.Wind, windText, "${stringResource(R.string.tile_wind)} $windText"),
                Caption(
                    LineIcons.Rain,
                    DataHue.Rain,
                    skyTime,
                    "${skyKindName(worst)}: $skyTime",
                    wide = true,
                    glyph = skyGlyph(worst),
                ),
            ),
        ),
        heroScale,
        frame,
        sideModifier = sideModifier,
    )
}

/** Сравнение фактами, без «лучше» и «хуже»: «Теплее на 4°, дождь днём», «Почти как сегодня, тоже дождь весь день». */
@Composable
internal fun comparisonText(comparison: DayComparison): String {
    val note = when (val sky = comparison.note) {
        SkyNote.Same -> null
        SkyNote.Dry -> stringResource(R.string.compare_dry)
        is SkyNote.Expect -> {
            val words = "${skyWord(sky.sky)} ${skyTimePhrase(sky.sky.time)}"
            if (sky.also) stringResource(R.string.compare_also, words) else words
        }
        is SkyNote.Night -> {
            val night = stringResource(R.string.compare_night, skyWord(sky.night))
            sky.day?.let { "${skyWord(it)}, $night" } ?: night
        }
    }
    val degrees = comparison.degrees
    val also = (comparison.note as? SkyNote.Expect)?.also ?: (note == null)
    val warmth = when {
        degrees > 0 -> stringResource(R.string.compare_warmer, temperatureText(degrees.toDouble()))
        degrees < 0 -> stringResource(R.string.compare_colder, temperatureText(-degrees.toDouble()))
        also -> stringResource(R.string.compare_same_day)
        else -> stringResource(R.string.compare_same_warmth)
    }
    return if (note == null) warmth else "$warmth, $note"
}

/** Солнечные часы, между которыми на экране проверки считается день (для значка у температуры). */
private const val DAY_FROM_HOUR = 6.0
private const val DAY_TO_HOUR = 18.0

/** Широкое окно: название и фраза крупнее в стольких долях своей роли (раскрытое и низкое). */
private const val WIDE_TITLE = 2f
private const val WIDE_TITLE_LOW = 1.5f
private const val WIDE_NOTE = 1.2f
