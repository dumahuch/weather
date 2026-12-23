package io.github.dumahuch.pogodaapp.layout

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.dumahuch.pogodaapp.ui.LocalScreenClock
import io.github.dumahuch.pogodaapp.ui.PogodaTheme
import io.github.dumahuch.pogodaapp.ui.home.HOUR_COLUMN_TAG
import io.github.dumahuch.pogodaapp.ui.home.HomeActions
import io.github.dumahuch.pogodaapp.ui.home.HomeScreen
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Свайп блока погоды на «завтра» и обратно; лента «По часам» при этом стоит на месте. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class HomeDaysTest : LayoutTestBase() {

    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)

    private fun all() = nodes(rule.onRoot(useUnmergedTree = true).fetchSemanticsNode())

    private fun tomorrowOnScreen() = all().any { node ->
        val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
        text.startsWith("Завтра ·") && node.boundsInRoot.width > 0f
    }

    private fun stripTop() = all().first { it.config.getOrNull(SemanticsProperties.TestTag) == HOUR_COLUMN_TAG }.boundsInRoot.top

    private fun drag(from: Float, to: Float) {
        rule.onRoot().performTouchInput {
            swipe(Offset(width * from, height * 0.3f), Offset(width * to, height * 0.3f), durationMillis = 200)
        }
        rule.waitForIdle()
    }

    private fun onHome(check: (ActivityScenario<ComponentActivity>) -> Unit) {
        RuntimeEnvironment.setQualifiers(LayoutCase(LayoutWindow(412, 915), 1f, "ru").qualifiers)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            val state = LayoutFixtures.content()
            scenario.onActivity { activity ->
                activity.setContent {
                    CompositionLocalProvider(LocalScreenClock provides { LayoutFixtures.NOON }) {
                        PogodaTheme { HomeScreen(state, false, false, HomeActions({}, {}, {}, {})) }
                    }
                }
            }
            rule.waitForIdle()
            check(scenario)
        }
    }

    @Test
    fun swipeShowsTomorrowOnceAndComesBack() = onHome {
        val strip = stripTop()
        assertEquals("в начале сегодня", false, tomorrowOnScreen())
        drag(0.85f, 0.15f)
        assertEquals("после свайпа завтра", true, tomorrowOnScreen())
        drag(0.85f, 0.15f)
        assertEquals("дальше завтра листать некуда", true, tomorrowOnScreen())
        assertEquals("лента не сдвинулась", strip, stripTop(), 1f)
        drag(0.15f, 0.85f)
        assertEquals("обратно сегодня", false, tomorrowOnScreen())
    }

    @Test
    fun dotsDoTheSameAndLeavingTheAppReturnsToToday() = onHome { scenario ->
        rule.onNodeWithContentDescription("Показать завтра").performClick()
        rule.waitForIdle()
        assertEquals(true, tomorrowOnScreen())
        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.moveToState(Lifecycle.State.RESUMED)
        rule.waitForIdle()
        assertEquals("после возвращения сегодня", false, tomorrowOnScreen())
    }
}
