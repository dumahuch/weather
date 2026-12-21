package io.github.dumahuch.pogodaapp.layout

import androidx.compose.runtime.Composable
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.dumahuch.pogodaapp.home.HomeUiState
import io.github.dumahuch.pogodaapp.ui.details.DetailsScreen
import io.github.dumahuch.pogodaapp.ui.forecast.ForecastScreen
import io.github.dumahuch.pogodaapp.ui.home.HomeActions
import io.github.dumahuch.pogodaapp.ui.home.HomeScreen
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Экраны «Главная», «Подробно» и «Прогноз» по сетке окон, шрифтов и языков (Robolectric + Roborazzi, без телефона).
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
    fun homeRussian() = runScreen("home", "ru") { HomeScreen(it, false, false, actions) }

    @Test
    fun homeGerman() = runScreen("home", "de") { HomeScreen(it, false, false, actions) }

    @Test
    fun homeEnglish() = runScreen("home", "en") { HomeScreen(it, false, false, actions) }

    @Test
    fun forecastRussian() = runScreen("forecast", "ru") { ForecastScreen(it, false, 0, actions, {}, {}) }

    @Test
    fun forecastGerman() = runScreen("forecast", "de") { ForecastScreen(it, false, 0, actions, {}, {}) }

    @Test
    fun forecastEnglish() = runScreen("forecast", "en") { ForecastScreen(it, false, 0, actions, {}, {}) }

    private fun runScreen(screen: String, language: String, content: @Composable (HomeUiState) -> Unit) =
        runGrid(screen, language) { content(LayoutFixtures.content()) }
}
