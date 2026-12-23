package io.github.dumahuch.pogodaapp.layout

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.dumahuch.pogodaapp.forecast.DayComparison
import io.github.dumahuch.pogodaapp.forecast.DayPartLabel
import io.github.dumahuch.pogodaapp.forecast.SkyKind
import io.github.dumahuch.pogodaapp.forecast.SkyNote
import io.github.dumahuch.pogodaapp.forecast.SkyTime
import io.github.dumahuch.pogodaapp.forecast.SkyToday
import io.github.dumahuch.pogodaapp.forecast.Tomorrow
import io.github.dumahuch.pogodaapp.home.HomeUiState
import io.github.dumahuch.pogodaapp.ui.CaptionHue
import io.github.dumahuch.pogodaapp.ui.components.LineIcons
import io.github.dumahuch.pogodaapp.ui.details.DetailsScreen
import io.github.dumahuch.pogodaapp.ui.forecast.DayDetailScreen
import io.github.dumahuch.pogodaapp.ui.forecast.ForecastScreen
import io.github.dumahuch.pogodaapp.ui.home.Caption
import io.github.dumahuch.pogodaapp.ui.home.CaptionGlyph
import io.github.dumahuch.pogodaapp.ui.home.CaptionRow
import io.github.dumahuch.pogodaapp.ui.home.DayFrame
import io.github.dumahuch.pogodaapp.ui.home.HomeActions
import io.github.dumahuch.pogodaapp.ui.home.HomeScreen
import io.github.dumahuch.pogodaapp.ui.home.TomorrowBlock
import io.github.dumahuch.pogodaapp.ui.home.skyTimeText
import io.github.dumahuch.pogodaapp.ui.isExpandedWindow
import io.github.dumahuch.pogodaapp.ui.map.MapLayer
import io.github.dumahuch.pogodaapp.ui.settings.SECTION_ABOUT
import io.github.dumahuch.pogodaapp.ui.settings.SECTION_NOTIFICATIONS
import io.github.dumahuch.pogodaapp.ui.settings.SECTION_UPDATES
import io.github.dumahuch.pogodaapp.ui.settings.SECTION_VIEW
import io.github.dumahuch.pogodaapp.ui.settings.SETTINGS_NONE
import io.github.dumahuch.pogodaapp.ui.usesTwoColumns
import io.github.dumahuch.pogodaapp.weather.Condition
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
            { runGrid(name, language, now) { HomeScreen(LayoutFixtures.content(now), false, false, actions) } }
        },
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
        )
        val times = listOf(SkyTime.AllDay, SkyTime.AllNight, SkyTime.Now, SkyTime.From(1)) + parts.map(SkyTime::Parts)
        runGrid("sky-captions", language) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (time in times) {
                    val text = skyTimeText(time)
                    CaptionRow(
                        listOf(
                            Caption(LineIcons.Drop, CaptionHue.Humidity, "100%", "100%"),
                            Caption(LineIcons.Wind, CaptionHue.Wind, "188\u00A0km/h", "188 km/h"),
                            Caption(LineIcons.Rain, CaptionHue.Precipitation, text, text, wide = true, glyph = CaptionGlyph(Condition.Rain)),
                        ),
                    )
                }
            }
        }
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
            ),
        )
    }

    /** Прогоняет все части до конца и только потом сообщает обо всех находках разом. */
    private fun runAll(parts: List<() -> Unit>) {
        val failures = parts.mapNotNull { runCatching(it).exceptionOrNull()?.message }
        check(failures.isEmpty()) { failures.joinToString("\n") }
    }

    private fun runScreen(screen: String, language: String, content: @Composable (HomeUiState) -> Unit) =
        runGrid(screen, language) { content(LayoutFixtures.content()) }
}
