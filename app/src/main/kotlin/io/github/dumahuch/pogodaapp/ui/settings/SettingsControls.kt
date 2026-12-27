package io.github.dumahuch.pogodaapp.ui.settings

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.components.LineIconView
import io.github.dumahuch.pogodaapp.ui.components.LineIcons
import io.github.dumahuch.pogodaapp.ui.focusRing

/*
 * Элементы выбора «Настроек» (макет «Единый вид», доска 19, принят Димой 27.12.2026): «выбрать, а не вычитывать».
 * Переключатель, капсулы из двух или трёх вариантов и плашки явлений. Выбранное светлее и обведено.
 */

private val PillShape = RoundedCornerShape(14.dp)

/** Заливка и кромка выбранного: белые, на светлом небе плотнее, на тёмном еле заметные. */
@Composable
private fun chosenFill(): Color = Color.White.copy(alpha = 0.36f - 0.22f * LocalPogodaPalette.current.smoke.coerceIn(0f, 1f))

@Composable
private fun chosenLine(): Color = Color.White.copy(alpha = 0.6f - 0.35f * LocalPogodaPalette.current.smoke.coerceIn(0f, 1f))

/** Поле вокруг подписи внутри капсулы. */
private val SegmentSides = 8.dp

/**
 * Один из двух-трёх вариантов: равные капсулы в ряд. Если какая-то подпись не входит в свою долю (крупный шрифт, узкое
 * окно), капсулы встают друг под другом.
 */
@Composable
internal fun Segmented(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val style = TextRole.strong()
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        val room = with(LocalDensity.current) { (maxWidth / labels.size - SegmentSides * 2).toPx() }
        val inRow = labels.all { measurer.measure(it, style).size.width <= room }
        val pill: @Composable (Int, Modifier) -> Unit = { index, place ->
            val on = index == selected
            val palette = LocalPogodaPalette.current
            Box(
                place
                    .heightIn(min = 48.dp)
                    .focusRing(PillShape)
                    .selectable(selected = on, interactionSource = null, indication = null, role = Role.RadioButton) { onSelect(index) }
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 40.dp)
                        .then(if (on) Modifier.background(chosenFill(), PillShape).border(1.dp, chosenLine(), PillShape) else Modifier)
                        .padding(horizontal = SegmentSides, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(labels[index], style = TextRole.strong(if (on) palette.ink else palette.ink2), textAlign = TextAlign.Center)
                }
            }
        }
        if (inRow) {
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                labels.indices.forEach { pill(it, Modifier.weight(1f)) }
            }
        } else {
            Column(Modifier.fillMaxWidth().selectableGroup()) {
                labels.indices.forEach { pill(it, Modifier.fillMaxWidth()) }
            }
        }
    }
}

/** Плашки явлений: включённые светлее и с галочкой, выключенные одним тонким контуром. */
@Composable
internal fun Chips(labels: List<String>, checked: (Int) -> Boolean, onChange: (Int, Boolean) -> Unit) {
    val palette = LocalPogodaPalette.current
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { index, label ->
            val on = checked(index)
            Box(
                Modifier
                    .heightIn(min = 48.dp)
                    .focusRing(PillShape)
                    .toggleable(value = on, interactionSource = null, indication = null, role = Role.Checkbox) { onChange(index, it) },
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    Modifier
                        .heightIn(min = 40.dp)
                        .then(if (on) Modifier.background(chosenFill(), PillShape) else Modifier)
                        .border(1.dp, if (on) chosenLine() else palette.ink.copy(alpha = OFF_LINE), PillShape)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (on) LineIconView(LineIcons.Check, 16.dp, palette.accent, strokeWidth = 2.4f)
                    Text(label, style = if (on) TextRole.strong(palette.ink) else TextRole.body(palette.ink))
                }
            }
        }
    }
}

private const val OFF_LINE = 0.2f

private val SwitchDayTop = Color(0xFF1F6FC4)
private val SwitchDayBottom = Color(0xFF1A5AA0)
private val SwitchNightTop = Color(0xFF4E9BEA)
private val SwitchNightBottom = Color(0xFF2F78CC)
private val TrackShape = RoundedCornerShape(14.dp)

/**
 * Переключатель 48 × 28: включён синий переходом одного цвета и белый кружок, выключен контур и маленькая точка. Ореола нет:
 * свечение оставлено данным. Только рисунок, нажимается вся строка.
 */
@Composable
internal fun PlainSwitch(checked: Boolean) {
    val palette = LocalPogodaPalette.current
    val smoke = palette.smoke.coerceIn(0f, 1f)
    val knob by animateDpAsState(if (checked) 20.dp else 12.dp, label = "switch-knob")
    val start by animateDpAsState(if (checked) 24.dp else 8.dp, label = "switch-move")
    val track = if (checked) {
        Modifier.background(
            Brush.verticalGradient(listOf(lerp(SwitchDayTop, SwitchNightTop, smoke), lerp(SwitchDayBottom, SwitchNightBottom, smoke))),
            TrackShape,
        )
    } else {
        Modifier.border(2.dp, palette.ink, TrackShape)
    }
    Box(Modifier.size(48.dp, 28.dp).then(track), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.offset(x = start).size(knob).background(if (checked) Color.White else palette.ink, CircleShape))
    }
}
