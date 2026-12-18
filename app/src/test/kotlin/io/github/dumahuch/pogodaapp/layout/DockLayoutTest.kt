package io.github.dumahuch.pogodaapp.layout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.dumahuch.pogodaapp.ui.components.AppTab
import io.github.dumahuch.pogodaapp.ui.components.Dock
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Нижняя панель вкладок по той же сетке: четыре панели друг под другом, в каждой выбрана своя вкладка. Проверяется
 * то, чего не видит проба текста: все вкладки на месте, не меньше 48 dp в ширину (нажимаемая цель), целиком внутри
 * окна с полем 8 dp (на 320 dp при шрифте 2,0 последняя вкладка вылезала за край, прогон на телефоне 18.12.2026).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class DockLayoutTest : LayoutTestBase() {
    @Test
    fun dockRussian() = runDock("ru")

    @Test
    fun dockGerman() = runDock("de")

    @Test
    fun dockEnglish() = runDock("en")

    private fun runDock(language: String) = runGrid("dock", language, extra = ::checkTabs) {
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppTab.entries.forEach { tab -> Dock(selected = tab, onSelect = {}) }
        }
    }

    private fun checkTabs(root: SemanticsNode, case: LayoutCase): List<LayoutFinding> {
        val tabs = mutableListOf<SemanticsNode>()
        collectTabs(root, tabs)
        val found = mutableListOf<LayoutFinding>()
        val expected = AppTab.entries.size * AppTab.entries.size
        if (tabs.size != expected) found += LayoutFinding("DOCK-COUNT", "вкладок ${tabs.size} из $expected")
        val density = LayoutCase.DENSITY
        val window = root.size.width.toFloat()
        for (tab in tabs) {
            val box = tab.boundsInRoot
            if (box.width < MIN_TAB_DP * density - 1f) found += LayoutFinding("DOCK-SMALL", "ширина ${(box.width / density).toInt()} dp")
            if (box.left < SIDE_DP * density - 1f || box.right > window - SIDE_DP * density + 1f) {
                found += LayoutFinding("DOCK-EDGE", "вкладка ${(box.left / density).toInt()}..${(box.right / density).toInt()} dp в окне ${(window / density).toInt()} dp")
            }
        }
        return found
    }

    private fun collectTabs(node: SemanticsNode, into: MutableList<SemanticsNode>) {
        if (node.config.getOrNull(SemanticsProperties.Role) == Role.Tab) into += node
        node.children.forEach { collectTabs(it, into) }
    }

    private companion object {
        const val MIN_TAB_DP = 48f
        const val SIDE_DP = 8f
    }
}
