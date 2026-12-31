package io.github.dumahuch.pogodaapp.layout

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import io.github.dumahuch.pogodaapp.home.HourlyGeometry
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.dumahuch.pogodaapp.home.HomeUiState
import io.github.dumahuch.pogodaapp.ui.LocalScreenClock
import io.github.dumahuch.pogodaapp.ui.PogodaTheme
import io.github.dumahuch.pogodaapp.ui.components.BottomBarHeight
import io.github.dumahuch.pogodaapp.ui.home.HOUR_COLUMN_TAG
import io.github.dumahuch.pogodaapp.ui.home.HomeActions
import io.github.dumahuch.pogodaapp.ui.home.HomeScreen
import io.github.dumahuch.pogodaapp.weather.AlertKind
import io.github.dumahuch.pogodaapp.weather.AlertLevel
import io.github.dumahuch.pogodaapp.weather.AlertSet
import io.github.dumahuch.pogodaapp.weather.WeatherAlert
import java.time.temporal.ChronoUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Открытый час при двух предупреждениях и дожде впереди (самая высокая лента): низ панели не прячется под нижней
 * панелью (снимок Димы 23.12.2026). Предупреждения на это время убраны; если места всё равно мало, страница
 * прокручивается сама и потом возвращается.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class HourPanelTest : LayoutTestBase() {

    @Test
    fun panelIsAboveTheDockOnAUsualPhone() = check(LayoutWindow(412, 892), 1f)

    @Test
    fun pageScrollsToThePanelOnASmallScreen() = check(LayoutWindow(320, 568), 1.3f)

    /** Пока дождя на ленте не видно, карточка ниже; дошли до него прокруткой, и она подрастает, но не уходит под нижнюю панель. */
    @Test
    fun theCardGrowsWhenTheRainComesIntoView() {
        RuntimeEnvironment.setQualifiers(LayoutCase(LayoutWindow(412, 892), 1f, "ru").qualifiers)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            show(scenario, 1f)
            val dry = firstHour().size.height
            rule.onAllNodesWithTag(HOUR_COLUMN_TAG, useUnmergedTree = true)[18].performScrollTo()
            settle()
            val wet = firstHour()
            assertEquals("лента выросла под воду", (HourlyGeometry.HEIGHT - HourlyGeometry.HEIGHT_DRY) * LayoutCase.DENSITY, (wet.size.height - dry).toFloat(), 2f)
            assertTrue("низ карточки над нижней панелью", wet.positionInRoot.y + wet.size.height <= dockTop())
        }
    }

    private fun firstHour() = rule.onAllNodesWithTag(HOUR_COLUMN_TAG, useUnmergedTree = true)[0].fetchSemanticsNode()

    private fun dockTop() =
        rule.onRoot(useUnmergedTree = true).fetchSemanticsNode().size.height - (BottomBarHeight.value + DOCK_GAP_DP) * LayoutCase.DENSITY

    private fun show(scenario: ActivityScenario<ComponentActivity>, fontScale: Float) {
        val state = rainyWithTwoAlerts()
        scenario.onActivity { activity ->
            activity.setContent {
                val base = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(base.density, fontScale),
                    LocalScreenClock provides { LayoutFixtures.NOON },
                ) {
                    PogodaTheme { HomeScreen(state, false, false, HomeActions({}, {}, {}, {})) }
                }
            }
        }
        settle()
    }

    private fun check(window: LayoutWindow, fontScale: Float) {
        RuntimeEnvironment.setQualifiers(LayoutCase(window, fontScale, "ru").qualifiers)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            show(scenario, fontScale)
            assertTrue("до нажатия предупреждения видны", alertsOnScreen() > 0)
            val alerts = alertsOnScreen()
            val top = placeTop()

            tapFirstHour()
            assertEquals("при открытом часе предупреждений нет", 0, alertsOnScreen())
            val dock = dockTop()
            val last = all().last { "мм\u00A0рт.\u00A0ст." in text(it) }.boundsInRoot
            assertTrue("строка давления на экране", last.height > 0f)
            assertTrue("низ панели ${last.bottom} выше нижней панели $dock", last.bottom <= dock)

            tapFirstHour()
            assertEquals("после закрытия предупреждения вернулись", alerts, alertsOnScreen())
            assertEquals("страница вернулась на место", top, placeTop(), 1f)
        }
    }

    private fun settle() {
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(SETTLE_MS)
        rule.waitForIdle()
    }

    private fun tapFirstHour() {
        rule.onAllNodesWithTag(HOUR_COLUMN_TAG, useUnmergedTree = true)[0].performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)

    private fun all() = nodes(rule.onRoot(useUnmergedTree = true).fetchSemanticsNode())

    private fun text(node: SemanticsNode) =
        node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()

    private fun alertsOnScreen() = all().count { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { "Уровень" in it } == true
    }

    private fun placeTop() = all().first { text(it) == "Hannover" }.positionInRoot.y

    private fun rainyWithTwoAlerts(): HomeUiState.Content {
        val content = LayoutFixtures.content()
        val strip = content.strip.mapIndexed { i, hour -> if (i in 18..20) hour.copy(precipitationMm = 0.8) else hour }
        val now = LayoutFixtures.NOON
        val alerts = listOf(AlertKind.Fog, AlertKind.Frost).map { kind ->
            WeatherAlert(
                kind.name, AlertLevel.Minor, kind, now.minus(1, ChronoUnit.HOURS), now.plus(6, ChronoUnit.HOURS), now,
                "", "", "", "", null, null,
            )
        }
        return content.copy(strip = strip, alerts = AlertSet(null, alerts))
    }

    private companion object {
        /** Нижняя панель рисуется на столько выше края окна (см. `bottomContentPadding`). */
        const val DOCK_GAP_DP = 6f

        /** Раскрытие панели, пауза и прокрутка с запасом. */
        const val SETTLE_MS = 2_000L
    }
}
