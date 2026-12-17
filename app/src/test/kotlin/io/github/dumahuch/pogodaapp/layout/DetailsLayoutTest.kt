package io.github.dumahuch.pogodaapp.layout

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.dumahuch.pogodaapp.ui.PogodaTheme
import io.github.dumahuch.pogodaapp.ui.details.DetailsScreen
import io.github.dumahuch.pogodaapp.ui.home.HomeActions
import java.io.File
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Экран «Подробно» по сетке окон, шрифтов и языков (Robolectric + Roborazzi, без телефона). Снимки и итог по каждому
 * сочетанию кладутся в app/build/layout. Пока шаг 1: находки только записываются, тест не краснеет от вёрстки.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class DetailsLayoutTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    @Before
    fun registerActivity() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app.packageManager)
            .addActivityIfNotPresent(ComponentName(app.packageName, ComponentActivity::class.java.name))
    }

    @Test
    fun russian() = runGrid("ru")

    @Test
    fun german() = runGrid("de")

    @Test
    fun english() = runGrid("en")

    private fun runGrid(language: String) {
        val out = File("build/layout").apply { mkdirs() }
        val lines = mutableListOf<String>()
        for (case in LayoutGrid.cases(language)) {
            RuntimeEnvironment.setQualifiers(case.qualifiers)
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContent {
                        val base = LocalDensity.current
                        CompositionLocalProvider(LocalDensity provides Density(base.density, case.fontScale)) {
                            PogodaTheme {
                                Box(Modifier.fillMaxSize().background(Color(0xFF9BC4E8))) {
                                    DetailsScreen(LayoutFixtures.content(), false, HomeActions({}, {}, {}, {}))
                                }
                            }
                        }
                    }
                }
                rule.waitForIdle()
                val probe = LayoutProbe().run(rule.onRoot(useUnmergedTree = true).fetchSemanticsNode())
                rule.onRoot().captureRoboImage(File(out, case.name + ".png").path)
                lines += probe.summary(case)
            }
        }
        File(out, "summary-$language.txt").writeText(lines.joinToString("\n") + "\n")
    }
}
