package io.github.dumahuch.pogodaapp.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.sky.rememberAnimationsEnabled

/** Вкладки приложения в порядке нижней панели. */
enum class AppTab(val label: Int, val icon: LineIcon) {
    Home(R.string.tab_home, LineIcons.Home),
    Details(R.string.tab_details, LineIcons.Grid),
    Forecast(R.string.tab_forecast, LineIcons.Calendar),
    Map(R.string.tab_map, LineIcons.Map),
}

/** Вкладки нижней панели. Карта только по Германии: для другого места вкладки нет (шаг 280). */
fun tabsFor(germany: Boolean): List<AppTab> = if (germany) AppTab.entries else AppTab.entries - AppTab.Map

/** Высота нижней панели (кнопка 48 и по 6 отступа). */
val DockHeight = 60.dp

/** Отступы панели от краёв окна, когда подпись выбранной вкладки подгоняется под ширину. */
private val DockSideMargin = 8.dp

/** Ширина панели без подписи выбранной вкладки: поля плашки, значки с отступами и промежутки между вкладками. */
private fun dockBaseWidth(tabs: Int) = 6.dp * 2 + (13.dp * 2 + 24.dp) * tabs + 2.dp * (tabs - 1) + 8.dp

/**
 * Нижняя панель с вкладками [tabs]. Подпись выбранной вкладки показывается, только если панель с ней помещается
 * в окно с полями. На узком окне при крупном шрифте (320 dp, шрифт 2,0) подпись прячется, остаются плашка и значок:
 * иначе последняя вкладка вылезала за край панели (прогон на телефоне 18.12.2026).
 */
@Composable
fun Dock(
    selected: AppTab,
    onSelect: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
    rainFade: (() -> Float)? = null,
    tabs: List<AppTab> = AppTab.entries,
) = OnGlass(LocalGlass.current) {
    val glass = LocalGlass.current
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = TextRole.strong()
    val labelText = stringResource(selected.label)
    BoxWithConstraints(modifier) {
        val labelWidth = with(density) { measurer.measure(labelText, style, softWrap = false, maxLines = 1).size.width.toDp() }
        val showLabel = dockBaseWidth(tabs.size) + labelWidth <= maxWidth - DockSideMargin * 2
        Row(
            modifier = Modifier
                .glassButton(RoundedCornerShape(34.dp), glass, rainFade = rainFade)
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            tabs.forEach { tab ->
                DockButton(tab, selected = tab == selected, showLabel = showLabel, onClick = { onSelect(tab) })
            }
        }
    }
}

@Composable
private fun DockButton(tab: AppTab, selected: Boolean, showLabel: Boolean, onClick: () -> Unit) {
    val label = stringResource(tab.label)
    val palette = LocalPogodaPalette.current
    val shape = RoundedCornerShape(24.dp)
    // Выбранная вкладка не прыгает, а перетекает: плашка проявляется, подпись выезжает, значок темнеет.
    val animations by rememberAnimationsEnabled()
    val change = if (animations) tween<Float>(DOCK_MS) else snap<Float>()
    val on by animateFloatAsState(if (selected) 1f else 0f, change, label = "dockTab")
    val labelSize = if (animations) tween<IntSize>(DOCK_MS) else snap<IntSize>()
    Row(
        modifier = Modifier
            .height(48.dp)
            .widthIn(min = 48.dp)
            .clip(shape)
            .drawBehind { drawRect(palette.buttonOn, alpha = on) }
            .focusRing(shape)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .then(if (selected && showLabel) Modifier else Modifier.semantics { contentDescription = label })
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        LineIconView(tab.icon, 24.dp, lerp(palette.ink2, palette.ink, on))
        AnimatedVisibility(
            visible = selected && showLabel,
            // Подпись раскрывается от значка вправо и сжимается к нему: с правого края при раскрытии были видны только
            // хвосты слов («павная»), а значок налезал на текст (видео Димы 14.12.2026).
            enter = expandHorizontally(labelSize, expandFrom = Alignment.Start) + fadeIn(change),
            exit = shrinkHorizontally(labelSize, shrinkTowards = Alignment.Start) + fadeOut(change),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(8.dp))
                Text(label, style = TextRole.strong(), maxLines = 1, softWrap = false)
            }
        }
    }
}

/** Плашка выбранной вкладки переезжает за то же время, что окна при переходе вглубь (`PUSH_MS`). */
private const val DOCK_MS = 320
