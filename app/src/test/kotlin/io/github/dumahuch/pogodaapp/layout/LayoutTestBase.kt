package io.github.dumahuch.pogodaapp.layout

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.dumahuch.pogodaapp.ui.LocalScreenClock
import io.github.dumahuch.pogodaapp.ui.PogodaTheme
import java.io.File
import java.time.Instant
import org.junit.Before
import org.junit.Rule
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * Общий ход проверки вёрстки: для каждого сочетания окна, шрифта и языка поднимает окно, рисует экран, прогоняет
 * [LayoutProbe] и (при желании) свою проверку, кладёт снимок и итог в app/build/layout. Находки валят тест:
 * проверка вёрстки это условие слияния (шаг 254).
 */
abstract class LayoutTestBase {
    @get:Rule
    val rule = createEmptyComposeRule()

    @Before
    fun registerActivity() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app.packageManager)
            .addActivityIfNotPresent(ComponentName(app.packageName, ComponentActivity::class.java.name))
    }

    protected fun runGrid(
        screen: String,
        language: String,
        now: Instant = LayoutFixtures.NOON,
        extra: (SemanticsNode, LayoutCase) -> List<LayoutFinding> = { _, _ -> emptyList() },
        content: @Composable () -> Unit,
    ) {
        val out = File("build/layout").apply { mkdirs() }
        val lines = mutableListOf<String>()
        val failed = mutableListOf<String>()
        for (case in LayoutGrid.cases(language)) {
            RuntimeEnvironment.setQualifiers(case.qualifiers)
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContent {
                        val base = LocalDensity.current
                        CompositionLocalProvider(
                            LocalDensity provides Density(base.density, case.fontScale),
                            LocalScreenClock provides { now },
                        ) {
                            PogodaTheme {
                                Box(Modifier.fillMaxSize().background(Color(0xFF9BC4E8))) { content() }
                            }
                        }
                    }
                }
                rule.waitForIdle()
                val root = rule.onRoot(useUnmergedTree = true).fetchSemanticsNode()
                val probe = LayoutProbe().run(root)
                probe.findings += extra(root, case)
                rule.onRoot().captureRoboImage(File(out, "${screen}_${case.name}.png").path)
                val line = "$screen " + probe.summary(case)
                lines += line
                if (probe.findings.isNotEmpty()) failed += line
            }
        }
        File(out, "summary-$screen-$language.txt").writeText(lines.joinToString("\n") + "\n")
        check(failed.isEmpty()) { "Раскладка «$screen» ($language): находок в ${failed.size} из ${lines.size} окон:\n" + failed.joinToString("\n") }
    }
}
