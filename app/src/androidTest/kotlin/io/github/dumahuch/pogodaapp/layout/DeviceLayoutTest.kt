package io.github.dumahuch.pogodaapp.layout

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.Locales
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.then
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.dumahuch.pogodaapp.home.HomeUiState
import io.github.dumahuch.pogodaapp.ui.LocalScreenClock
import io.github.dumahuch.pogodaapp.ui.PogodaTheme
import io.github.dumahuch.pogodaapp.ui.details.DetailsScreen
import io.github.dumahuch.pogodaapp.ui.forecast.ForecastScreen
import io.github.dumahuch.pogodaapp.ui.home.HomeActions
import io.github.dumahuch.pogodaapp.ui.home.HomeScreen
import io.github.dumahuch.pogodaapp.ui.map.MapLayer
import io.github.dumahuch.pogodaapp.ui.settings.SECTION_ABOUT
import io.github.dumahuch.pogodaapp.ui.settings.SECTION_NOTIFICATIONS
import io.github.dumahuch.pogodaapp.ui.settings.SECTION_UPDATES
import io.github.dumahuch.pogodaapp.ui.settings.SECTION_VIEW
import io.github.dumahuch.pogodaapp.ui.settings.SETTINGS_NONE
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Экраны «Главная», «Подробно», «Прогноз», «Настройки» и наложения «Карты» по той же сетке окон, шрифтов и языков, что и проверка на JVM, но на
 * настоящем Android (эмулятор на ПК Димы, run-layout.bat). Размер окна, шрифт и язык подменяются внутри приложения,
 * часы анимаций стоят: ждать, пока небо замрёт, не нужно, поэтому прогон идёт минуты, а не часы.
 * Снимки (верх и конец страницы) и итог кладутся в files/layout отладочной сборки; находки пробы валят тест.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class DeviceLayoutTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val actions = HomeActions({}, {}, {}, {})

    @Test
    fun homeRussian() = runScreen("home", "ru") { HomeScreen(it, false, false, actions) }

    @Test
    fun homeGerman() = runScreen("home", "de") { HomeScreen(it, false, false, actions) }

    @Test
    fun homeEnglish() = runScreen("home", "en") { HomeScreen(it, false, false, actions) }

    @Test
    fun detailsRussian() = runScreen("details", "ru") { DetailsScreen(it, false, actions) }

    @Test
    fun detailsGerman() = runScreen("details", "de") { DetailsScreen(it, false, actions) }

    @Test
    fun detailsEnglish() = runScreen("details", "en") { DetailsScreen(it, false, actions) }

    @Test
    fun forecastRussian() = runScreen("forecast", "ru") { ForecastScreen(it, false, 0, actions, {}, {}) }

    @Test
    fun forecastGerman() = runScreen("forecast", "de") { ForecastScreen(it, false, 0, actions, {}, {}) }

    @Test
    fun forecastEnglish() = runScreen("forecast", "en") { ForecastScreen(it, false, 0, actions, {}, {}) }

    @Test
    fun settingsRussian() = runScreen("settings", "ru") { LayoutScreens.Settings(SETTINGS_NONE) }

    @Test
    fun settingsViewRussian() = runScreen("settingsView", "ru") { LayoutScreens.Settings(SECTION_VIEW) }

    @Test
    fun settingsNoticesRussian() = runScreen("settingsNotices", "ru") { LayoutScreens.Settings(SECTION_NOTIFICATIONS) }

    @Test
    fun settingsAboutRussian() = runScreen("settingsAbout", "ru") { LayoutScreens.Settings(SECTION_ABOUT) }

    @Test
    fun settingsUpdatesRussian() = runScreen("settingsUpdates", "ru") { LayoutScreens.Settings(SECTION_UPDATES) }

    @Test
    fun mapRainRussian() = runScreen("mapRain", "ru") { LayoutScreens.Map(MapLayer.CloudsAndRain) }

    @Test
    fun mapTemperatureRussian() = runScreen("mapTemperature", "ru") { LayoutScreens.Map(MapLayer.Temperature) }

    @Test
    fun settingsGerman() = runScreen("settings", "de") { LayoutScreens.Settings(SETTINGS_NONE) }

    @Test
    fun settingsViewGerman() = runScreen("settingsView", "de") { LayoutScreens.Settings(SECTION_VIEW) }

    @Test
    fun settingsNoticesGerman() = runScreen("settingsNotices", "de") { LayoutScreens.Settings(SECTION_NOTIFICATIONS) }

    @Test
    fun settingsAboutGerman() = runScreen("settingsAbout", "de") { LayoutScreens.Settings(SECTION_ABOUT) }

    @Test
    fun settingsUpdatesGerman() = runScreen("settingsUpdates", "de") { LayoutScreens.Settings(SECTION_UPDATES) }

    @Test
    fun mapRainGerman() = runScreen("mapRain", "de") { LayoutScreens.Map(MapLayer.CloudsAndRain) }

    @Test
    fun mapTemperatureGerman() = runScreen("mapTemperature", "de") { LayoutScreens.Map(MapLayer.Temperature) }

    @Test
    fun settingsEnglish() = runScreen("settings", "en") { LayoutScreens.Settings(SETTINGS_NONE) }

    @Test
    fun settingsViewEnglish() = runScreen("settingsView", "en") { LayoutScreens.Settings(SECTION_VIEW) }

    @Test
    fun settingsNoticesEnglish() = runScreen("settingsNotices", "en") { LayoutScreens.Settings(SECTION_NOTIFICATIONS) }

    @Test
    fun settingsAboutEnglish() = runScreen("settingsAbout", "en") { LayoutScreens.Settings(SECTION_ABOUT) }

    @Test
    fun settingsUpdatesEnglish() = runScreen("settingsUpdates", "en") { LayoutScreens.Settings(SECTION_UPDATES) }

    @Test
    fun mapRainEnglish() = runScreen("mapRain", "en") { LayoutScreens.Map(MapLayer.CloudsAndRain) }

    @Test
    fun mapTemperatureEnglish() = runScreen("mapTemperature", "en") { LayoutScreens.Map(MapLayer.Temperature) }

    private fun runScreen(screen: String, language: String, content: @Composable (HomeUiState) -> Unit) {
        val out = File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "layout")
            .apply { mkdirs() }
        val cases = LayoutGrid.cases(language)
        val state = LayoutFixtures.content()
        var current by mutableStateOf(cases.first())
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val case = current
            key(case) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(DpSize(case.window.widthDp.dp, case.window.heightDp.dp)) then
                        DeviceConfigurationOverride.FontScale(case.fontScale) then
                        DeviceConfigurationOverride.Locales(LocaleList(case.language)),
                ) {
                    CompositionLocalProvider(LocalScreenClock provides { LayoutFixtures.NOON }) {
                        PogodaTheme {
                            Box(Modifier.fillMaxSize().background(Color(0xFF9BC4E8)).testTag(SCREEN)) { content(state) }
                        }
                    }
                }
            }
        }
        val lines = mutableListOf<String>()
        val failed = mutableListOf<String>()
        for (case in cases) {
            current = case
            settle()
            val frame = rule.onNodeWithTag(SCREEN, useUnmergedTree = true)
            val node = frame.fetchSemanticsNode()
            val density = node.size.width.toFloat() / case.window.widthDp
            val probe = LayoutProbe(density).run(node)
            save(frame.captureToImage().asAndroidBitmap(), File(out, "${screen}_${case.name}_top.jpg"))
            if (probe.scrollable) {
                rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange), useUnmergedTree = true)
                    .onFirst()
                    .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, SCROLL_TO_END) }
                settle()
                save(frame.captureToImage().asAndroidBitmap(), File(out, "${screen}_${case.name}_end.jpg"))
            }
            val line = "$screen " + probe.summary(case)
            lines += line
            if (probe.findings.isNotEmpty()) failed += line
        }
        File(out, "summary-$screen-$language.txt").writeText(lines.joinToString("\n") + "\n")
        check(failed.isEmpty()) { "Раскладка «$screen» ($language): находок в ${failed.size} из ${lines.size} окон:\n" + failed.joinToString("\n") }
    }

    /** Часы анимаций стоят: прокручиваем их вперёд, пока блок погоды не вырастет и прокрутка не дойдёт до конца. */
    private fun settle() {
        rule.mainClock.advanceTimeBy(SETTLE_MS)
        rule.waitForIdle()
    }

    private fun save(bitmap: Bitmap, file: File) {
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
    }

    private companion object {
        const val SCREEN = "layout-screen"
        const val SETTLE_MS = 2_000L
        const val SCROLL_TO_END = 100_000f
        const val JPEG_QUALITY = 88
    }
}
