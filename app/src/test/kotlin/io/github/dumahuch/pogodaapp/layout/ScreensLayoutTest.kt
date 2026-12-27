package io.github.dumahuch.pogodaapp.layout

import io.github.dumahuch.pogodaapp.R
import androidx.test.core.app.ApplicationProvider
import android.app.Application
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.dumahuch.pogodaapp.forecast.DayComparison
import io.github.dumahuch.pogodaapp.forecast.DayPartLabel
import io.github.dumahuch.pogodaapp.forecast.Metric
import io.github.dumahuch.pogodaapp.forecast.SkyKind
import io.github.dumahuch.pogodaapp.forecast.SkyNote
import io.github.dumahuch.pogodaapp.forecast.SkyTime
import io.github.dumahuch.pogodaapp.forecast.SkyToday
import io.github.dumahuch.pogodaapp.forecast.Tomorrow
import io.github.dumahuch.pogodaapp.home.HomeUiState
import io.github.dumahuch.pogodaapp.home.heroDigitsSize
import io.github.dumahuch.pogodaapp.places.PinnedPlace
import io.github.dumahuch.pogodaapp.places.PlaceChoice
import io.github.dumahuch.pogodaapp.places.SearchResults
import io.github.dumahuch.pogodaapp.ui.DataHue
import io.github.dumahuch.pogodaapp.ui.components.LineIcons
import io.github.dumahuch.pogodaapp.ui.details.DetailsScreen
import io.github.dumahuch.pogodaapp.ui.forecast.DayDetailScreen
import io.github.dumahuch.pogodaapp.ui.forecast.ForecastScreen
import io.github.dumahuch.pogodaapp.ui.home.CAPTIONS_STACKED_TAG
import io.github.dumahuch.pogodaapp.ui.home.Caption
import io.github.dumahuch.pogodaapp.ui.home.CaptionGlyph
import io.github.dumahuch.pogodaapp.ui.home.CaptionRow
import io.github.dumahuch.pogodaapp.ui.home.DayFrame
import io.github.dumahuch.pogodaapp.ui.home.HOUR_COLUMN_TAG
import io.github.dumahuch.pogodaapp.ui.home.HomeActions
import io.github.dumahuch.pogodaapp.ui.home.HomeScreen
import io.github.dumahuch.pogodaapp.ui.home.HourlyFrame
import io.github.dumahuch.pogodaapp.ui.home.HourlyStrip
import io.github.dumahuch.pogodaapp.ui.home.TomorrowBlock
import io.github.dumahuch.pogodaapp.ui.home.rainAheadText
import io.github.dumahuch.pogodaapp.ui.home.skyTimeText
import io.github.dumahuch.pogodaapp.ui.hourGlyphWindowScale
import io.github.dumahuch.pogodaapp.ui.hourStripWindowScale
import io.github.dumahuch.pogodaapp.ui.isExpandedWindow
import io.github.dumahuch.pogodaapp.ui.map.FrameStatus
import io.github.dumahuch.pogodaapp.ui.map.MapLayer
import io.github.dumahuch.pogodaapp.ui.metric.MetricScreen
import io.github.dumahuch.pogodaapp.ui.pages.DetailPage
import io.github.dumahuch.pogodaapp.ui.pages.DetailPageScreen
import io.github.dumahuch.pogodaapp.ui.places.PlacesActions
import io.github.dumahuch.pogodaapp.ui.places.PlacesScreen
import io.github.dumahuch.pogodaapp.ui.places.PlacesUiState
import io.github.dumahuch.pogodaapp.ui.settings.SECTION_ABOUT
import io.github.dumahuch.pogodaapp.ui.settings.SECTION_NOTIFICATIONS
import io.github.dumahuch.pogodaapp.ui.settings.SECTION_UPDATES
import io.github.dumahuch.pogodaapp.ui.settings.SECTION_VIEW
import io.github.dumahuch.pogodaapp.ui.settings.SETTINGS_NONE
import io.github.dumahuch.pogodaapp.ui.sunmoon.SunMoonScreen
import io.github.dumahuch.pogodaapp.ui.usesTwoColumns
import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.PollenKind
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Экраны «Главная», «Подробно», «Прогноз» и страница дня по сетке окон, шрифтов и языков (Robolectric + Roborazzi, без телефона).
 * Снимки и итог по каждому сочетанию кладутся в app/build/layout. Любая находка (слово разорвано, текст обрезан,
 * вылез за окно, надписи наехали друг на друга) валит тест, а значит и слияние.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ScreensLayoutTest : LayoutTestBase() {
    private val actions = HomeActions({}, {}, {}, {})

    @Test
    fun detailsRussian() = runScreen("details", "ru") { DetailsScreen(it, false, actions) }

    @Test
    fun detailsGerman() = runScreen("details", "de") { DetailsScreen(it, false, actions) }

    @Test
    fun detailsEnglish() = runScreen("details", "en") { DetailsScreen(it, false, actions) }

    @Test
    fun homeRussian() = runHome("ru")

    @Test
    fun homeGerman() = runHome("de")

    @Test
    fun homeEnglish() = runHome("en")

    /** Днём и вечером: подписи «что ожидается» и лента часов у них разные. */
    private fun runHome(language: String) = runAll(
        listOf("home" to LayoutFixtures.NOON, "home-evening" to LayoutFixtures.EVENING).map { (name, now) ->
            { runGrid(name, language, now, ::homeFindings) { HomeScreen(LayoutFixtures.content(now), false, false, actions) } }
        },
    )

    /**
     * То, что не видно по тексту (S25 Ultra, 24.12.2026): при обычном шрифте на телефоне от 360 dp показатели не должны
     * уходить столбиком, а на высоком окне цифры температуры не должны сжиматься без предупреждений.
     */
    private fun homeFindings(root: SemanticsNode, case: LayoutCase): List<LayoutFinding> {
        val found = captionsStacked(root, case).toMutableList()
        if (case.fontScale == 1.0f && case.window.widthDp >= 360 && case.window.heightDp >= 750) {
            val digits = all(root).firstOrNull { textOf(it) == HERO_DIGITS }
            val results = mutableListOf<TextLayoutResult>()
            digits?.config?.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            val size = results.firstOrNull()?.layoutInput?.style?.fontSize?.value
            val normal = heroDigitsSize(HERO_DIGITS.toDouble())
            when {
                size == null -> found += LayoutFinding("NOHERO", case.name)
                size < normal * 0.95f -> found += LayoutFinding("SMALLHERO", "${size.toInt()} из $normal sp")
            }
        }
        return found
    }

    private fun captionsStacked(root: SemanticsNode, case: LayoutCase): List<LayoutFinding> {
        // В две колонки (от 600 dp) боковой столбец бывает уже телефона: там столбики законны.
        if (case.fontScale != 1.0f || case.window.widthDp !in 360..599) return emptyList()
        val stacked = all(root).count { it.config.getOrNull(SemanticsProperties.TestTag) == CAPTIONS_STACKED_TAG }
        return if (stacked > 0) listOf(LayoutFinding("STACKED", "$stacked")) else emptyList()
    }

    private fun all(node: SemanticsNode): Sequence<SemanticsNode> =
        sequenceOf(node) + node.children.asSequence().flatMap { all(it) }

    private fun textOf(node: SemanticsNode): String? = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }

    /** Телефон с тремя кнопками: места меньше на системные панели, страница заходит под кнопки. */
    @Test
    fun buttonsGerman() = runAll(
        listOf(
            {
                runGrid("home-buttons", "de", extra = ::homeFindings, buttons = true) {
                    HomeScreen(LayoutFixtures.content(), false, false, actions)
                }
            },
            { runGrid("sun-moon-buttons", "de", buttons = true) { SunMoonScreen(LayoutFixtures.pages(), {}) } },
        ),
    )

    @Test
    fun forecastRussian() = runForecast("ru")

    @Test
    fun forecastGerman() = runForecast("de")

    @Test
    fun forecastEnglish() = runForecast("en")

    /** Обе недели: у них разные слова в верхней карточке. */
    private fun runForecast(language: String) = runAll(
        listOf(0, 1).map { week ->
            { runGrid("forecast$week", language) { ForecastScreen(LayoutFixtures.twoWeeks(), false, week, actions, {}, {}) } }
        },
    )

    @Test
    fun dayRussian() = runDay("ru")

    @Test
    fun dayGerman() = runDay("de")

    @Test
    fun dayEnglish() = runDay("en")

    /** Страница дня (22.12.2026: в узком окне с крупным шрифтом обрезались числа на плитках, а проверки её не было). */
    private fun runDay(language: String) = runGrid("day", language) {
        val content = LayoutFixtures.twoWeeks()
        DayDetailScreen(content, content.forecast.days[1].date, {})
    }

    @Test
    fun settingsRussian() = runSettings("ru")

    @Test
    fun settingsGerman() = runSettings("de")

    @Test
    fun settingsEnglish() = runSettings("en")

    @Test
    fun mapRussian() = runMap("ru")

    @Test
    fun mapGerman() = runMap("de")

    @Test
    fun mapEnglish() = runMap("en")

    @Test
    fun skyCaptionsRussian() = runSkyCaptions("ru")

    @Test
    fun skyCaptionsGerman() = runSkyCaptions("de")

    @Test
    fun skyCaptionsEnglish() = runSkyCaptions("en")

    /**
     * Все варианты подписи «что ожидается» разом: на «Главной» виден только один, и какой, зависит от времени суток
     * (22.12.2026: по-английски «In the second half of the day» обрезалось только после полудня).
     */
    private fun runSkyCaptions(language: String) {
        val parts = listOf(
            listOf(DayPartLabel.FirstHalf),
            listOf(DayPartLabel.SecondHalf),
            listOf(DayPartLabel.MorningDay),
            listOf(DayPartLabel.Morning, DayPartLabel.Evening),
            listOf(DayPartLabel.Night, DayPartLabel.Day),
            listOf(DayPartLabel.Evening, DayPartLabel.Night),
            listOf(DayPartLabel.Day),
        )
        // «Nachmittags» и «Morgens und nachmittags» это самые длинные немецкие слова этой строки.
        val times = listOf(SkyTime.AllDay, SkyTime.AllNight, SkyTime.Now, SkyTime.From(1)) + parts.map(SkyTime::Parts)
        runGrid("sky-captions", language, extra = ::captionsStacked) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
                for (time in times) {
                    val text = skyTimeText(time)
                    CaptionRow(
                        listOf(
                            Caption(LineIcons.Drop, DataHue.Humidity, "100%", "100%"),
                            Caption(LineIcons.Wind, DataHue.Wind, "88\u00A0km/h", "88 km/h"),
                            Caption(LineIcons.Rain, DataHue.Rain, text, text, wide = true, glyph = CaptionGlyph(Condition.Rain)),
                        ),
                    )
                }
            }
        }
    }

    @Test
    fun hoursRussian() = runHours("ru")

    @Test
    fun hoursGerman() = runHours("de")

    @Test
    fun hoursEnglish() = runHours("en")

    /** «По часам» с дождём, снегом и открытым часом: самые длинные слова ветра и подпись, когда ждать дождя. */
    private fun runHours(language: String) = runGrid("hours", language, act = ::openHour) {
        val content = LayoutFixtures.rainyHours()
        val zone = content.forecast.zone
        BoxWithConstraints {
            val scale = hourStripWindowScale(maxWidth.value)
            val glyphs = hourGlyphWindowScale(maxWidth.value)
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 60.dp)) {
                HourlyFrame(note = rainAheadText(content.strip, zone)) {
                    HourlyStrip(content.strip, zone, details = content.forecast.hourDetails, windowScale = scale, glyphScale = glyphs)
                }
            }
        }
    }

    private fun openHour() {
        rule.onAllNodesWithTag(HOUR_COLUMN_TAG, useUnmergedTree = true)[2].performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    @Test
    fun tomorrowRussian() = runTomorrow("ru")

    @Test
    fun tomorrowGerman() = runTomorrow("de")

    @Test
    fun tomorrowEnglish() = runTomorrow("en")

    /** Страница «Завтра» целиком с самыми длинными названиями и сравнениями; ширина колонок та же, что на «Главной». */
    private fun runTomorrow(language: String) {
        val day = LayoutFixtures.content().forecast.days[1]
        val storm = SkyToday(SkyKind.Storm, SkyTime.Parts(listOf(DayPartLabel.SecondHalf)), isDay = true, stormWet = true)
        val drizzle = SkyToday(SkyKind.Rain, SkyTime.Parts(listOf(DayPartLabel.MorningDay)), isDay = true, drizzle = true)
        val clouds = SkyToday(SkyKind.Cloudy, SkyTime.AllDay, isDay = true, partly = true)
        val variants = listOf(
            Tomorrow(day.copy(max = -12.0, min = -18.0, windMaxKmh = 112.0), storm, storm, 100, DayComparison(-12, SkyNote.Expect(storm, also = true))),
            Tomorrow(day, drizzle, drizzle, 88, DayComparison(0, SkyNote.Expect(drizzle, also = false))),
            Tomorrow(day, clouds, clouds, null, DayComparison(0, SkyNote.Dry)),
            Tomorrow(day, drizzle, storm, 90, DayComparison(0, SkyNote.Night(storm, drizzle))),
        )
        runAll(
            variants.mapIndexed { i, tomorrow ->
                {
                    runGrid("tomorrow$i", language) {
                        BoxWithConstraints {
                            val frame = DayFrame(
                                usesTwoColumns(maxWidth.value, LocalDensity.current.fontScale),
                                isExpandedWindow(maxWidth.value),
                            )
                            Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 60.dp)) { TomorrowBlock(tomorrow, false, 1f, frame) }
                        }
                    }
                }
            },
        )
    }

    @Test
    fun sunMoonRussian() = runPages("sun-moon", "ru") { SunMoonScreen(it, {}) }

    @Test
    fun sunMoonGerman() = runPages("sun-moon", "de") { SunMoonScreen(it, {}) }

    @Test
    fun sunMoonEnglish() = runPages("sun-moon", "en") { SunMoonScreen(it, {}) }

    @Test
    fun pressureRussian() = runDetailPage(DetailPage.Pressure, "ru")

    @Test
    fun pressureGerman() = runDetailPage(DetailPage.Pressure, "de")

    @Test
    fun pressureEnglish() = runDetailPage(DetailPage.Pressure, "en")

    @Test
    fun uvRussian() = runDetailPage(DetailPage.Uv, "ru")

    @Test
    fun uvGerman() = runDetailPage(DetailPage.Uv, "de")

    @Test
    fun uvEnglish() = runDetailPage(DetailPage.Uv, "en")

    @Test
    fun airRussian() = runDetailPage(DetailPage.Air, "ru")

    @Test
    fun airGerman() = runDetailPage(DetailPage.Air, "de")

    @Test
    fun airEnglish() = runDetailPage(DetailPage.Air, "en")

    @Test
    fun pollenRussian() = runDetailPage(DetailPage.Pollen, "ru")

    @Test
    fun pollenGerman() = runDetailPage(DetailPage.Pollen, "de")

    @Test
    fun pollenEnglish() = runDetailPage(DetailPage.Pollen, "en")

    @Test
    fun metricRussian() = runMetrics("ru")

    @Test
    fun metricGerman() = runMetrics("de")

    @Test
    fun metricEnglish() = runMetrics("en")

    @Test
    fun placesRussian() = runPlaces("ru")

    @Test
    fun placesGerman() = runPlaces("de")

    @Test
    fun placesEnglish() = runPlaces("en")

    private fun runPages(name: String, language: String, content: @Composable (HomeUiState.Content) -> Unit) =
        runGrid(name, language) { content(LayoutFixtures.pages()) }

    private fun runDetailPage(page: DetailPage, language: String) = runPages(page.name.lowercase(), language) {
        DetailPageScreen(it, page, PollenKind.entries.toSet(), {})
    }

    private fun runMetrics(language: String) = runAll(
        Metric.entries.map { metric ->
            { runPages("metric-${metric.name.lowercase()}", language) { MetricScreen(it, metric, {}) } }
        },
    )

    /** Список мест с закреплёнными городами с длинными названиями. */
    private fun runPlaces(language: String) = runGrid("places", language) {
        val pinned = listOf(
            PinnedPlace("1", "Villingen-Schwenningen", "Baden-Württemberg", "Deutschland", 48.06, 8.46),
            PinnedPlace("2", "Санкт-Петербург", "Ленинградская область", "Россия", 59.94, 30.31),
        )
        PlacesScreen(
            PlacesUiState(PlaceChoice.Current, pinned, null, SearchResults.Idle, ""),
            PlacesActions({}, {}, {}, {}, { null }, {}, {}),
            searching = false,
            onSearching = {},
            onClose = {},
        )
    }

    /** Свёрнутые разделы и каждый раскрытый по очереди. */
    private fun runSettings(language: String) {
        val sections = mapOf(
            "settings" to SETTINGS_NONE,
            "settings-view" to SECTION_VIEW,
            "settings-notices" to SECTION_NOTIFICATIONS,
            "settings-about" to SECTION_ABOUT,
            "settings-updates" to SECTION_UPDATES,
        )
        runAll(sections.map { (name, section) -> { runGrid(name, language) { LayoutScreens.Settings(section) } } })
    }

    /** Наложения карты: слой с короткой легендой и слой с высокой. */
    private fun runMap(language: String) {
        runAll(
            listOf(
                { runGrid("map-rain", language) { LayoutScreens.Map(MapLayer.CloudsAndRain) } },
                { runGrid("map-temperature", language) { LayoutScreens.Map(MapLayer.Temperature) } },
                // Радар не ответил: вместо строки состояния карточка со сценкой.
                { runGrid("map-silent", language, extra = ::retryWhole) { LayoutScreens.Map(MapLayer.RainOnly, FrameStatus.Failed) } },
            ),
        )
    }

    /** Кнопка «Повторить» на карточке видна целиком: обрезанную по высоте общая проверка не замечает. */
    private fun retryWhole(root: SemanticsNode, case: LayoutCase): List<LayoutFinding> {
        val retry = ApplicationProvider.getApplicationContext<Application>().getString(R.string.retry)
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap { all(it) }
        return all(root)
            .filter { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == retry } == true }
            .filter { it.boundsInRoot.height < it.size.height - 1 }
            .map { LayoutFinding("CUT", "$retry ${case.name}") }
    }

    private companion object {
        /** Цифры температуры «сейчас» из [LayoutFixtures.content]. */
        const val HERO_DIGITS = "8"
    }

    /** Прогоняет все части до конца и только потом сообщает обо всех находках разом. */
    private fun runAll(parts: List<() -> Unit>) {
        val failures = parts.mapNotNull { runCatching(it).exceptionOrNull()?.message }
        check(failures.isEmpty()) { failures.joinToString("\n") }
    }

    private fun runScreen(screen: String, language: String, content: @Composable (HomeUiState) -> Unit) =
        runGrid(screen, language) { content(LayoutFixtures.content()) }
}
