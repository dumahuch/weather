package io.github.dumahuch.pogodaapp.ui.settings

import io.github.dumahuch.pogodaapp.ui.components.FIT_MIN_SCALE_SETTINGS
import io.github.dumahuch.pogodaapp.ui.components.FitText
import io.github.dumahuch.pogodaapp.ui.largeFont
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.components.LineIconView
import io.github.dumahuch.pogodaapp.ui.components.LineIcons
import io.github.dumahuch.pogodaapp.ui.dimmed
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.pogodaText
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.rotate
import io.github.dumahuch.pogodaapp.ui.TextRole

import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/*
 * Строки и мелкие части экрана настроек (вынесены из SettingsScreen.kt, 28.11.2026: файл стоял на пределе 700 строк).
 */

/** Строка-кнопка: название (у главного действия цветом акцента), под ним состояние; недоступная бледнее. */
@Composable
internal fun ActionOption(title: String, hint: String, enabled: Boolean, onClick: () -> Unit, accent: Boolean = false) {
    val palette = LocalPogodaPalette.current
    val titleColor = if (accent) palette.accent else LocalContentColor.current
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .focusRing(RoundedCornerShape(Radius.Medium))
            .clickable(enabled = enabled, interactionSource = null, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        FitText(title, pogodaText(16f, if (accent) 600 else 500, color = dimmed(titleColor, enabled)), minScale = FIT_MIN_SCALE_SETTINGS)
        if (hint.isNotEmpty()) FitText(hint, pogodaText(13f, 400, color = dimmed(palette.ink2, enabled)), minScale = FIT_MIN_SCALE_SETTINGS)
    }
}

/** Строка раздела «О приложении»: источник и условие его использования. */
@Composable
internal fun SourceLine(title: String, text: String) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(title, style = pogodaText(16f, 500))
        Text(text, style = pogodaText(13f, 400, color = LocalPogodaPalette.current.ink2))
    }
}

/**
 * Заголовок группы в карточках «Вид» и «Уведомления»: обычными буквами, как у всех карточек (макет, доска 19); у всех групп
 * кроме первой тонкая линия на всю ширину, чтобы группы не сливались в сплошной текст.
 */
@Composable
internal fun GroupHeading(text: String, first: Boolean = false) {
    val palette = LocalPogodaPalette.current
    Column(Modifier.fillMaxWidth().padding(top = if (first) 8.dp else 12.dp)) {
        if (!first) GroupRule()
        FitText(
            text,
            TextRole.cardTitle(palette.ink2),
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp, top = if (first) 0.dp else 16.dp, bottom = 4.dp)
                .semantics { heading() },
            maxLines = 2,
            minScale = FIT_MIN_SCALE_SETTINGS,
        )
    }
}

/** Линия между группами настроек, с полями карточки. */
@Composable
internal fun GroupRule() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(1.dp)
            .background(LocalPogodaPalette.current.ink2.copy(alpha = GROUP_RULE_ALPHA)),
    )
}

/** Прозрачность линии между группами: заметнее обычного разделителя. */
private const val GROUP_RULE_ALPHA = 0.28f

/** Название настройки над капсулами или плашками. */
@Composable
internal fun SectionHeading(text: String) {
    FitText(
        text,
        TextRole.strong(),
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp).semantics { heading() },
        maxLines = 2,
        minScale = FIT_MIN_SCALE_SETTINGS,
    )
}

/** Строка со временем: название слева, время справа; нажатие открывает системное окно выбора времени (формат 12 или 24 часа как в системе). */
@Composable
internal fun TimeOption(title: String, minutes: Int, onPick: (Int) -> Unit) {
    val palette = LocalPogodaPalette.current
    val context = LocalContext.current
    val clock = remember(minutes) { LocalTime.of(minutes / 60, minutes % 60) }
    val text = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(clock)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .focusRing(RoundedCornerShape(Radius.Medium))
            .clickable(interactionSource = null, indication = null, role = Role.Button) {
                TimePickerDialog(
                    context,
                    { _, hour, minute -> onPick(hour * 60 + minute) },
                    minutes / 60,
                    minutes % 60,
                    DateFormat.is24HourFormat(context),
                ).show()
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, style = TextRole.strong(), modifier = Modifier.weight(1f))
        Text(text, style = TextRole.strong())
        LineIconView(LineIcons.ChevronDown, 18.dp, palette.ink, Modifier.rotate(-90f))
    }
}

/** Выключатель: название, пояснение и переключатель справа. Нажатие по всей строке. */
@Composable
internal fun ToggleOption(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val palette = LocalPogodaPalette.current
    val large = largeFont()
    val name: @Composable () -> Unit = { FitText(title, TextRole.strong(), maxLines = 2, minScale = FIT_MIN_SCALE_SETTINGS) }
    val explanation: @Composable () -> Unit = {
        FitText(hint, TextRole.caption(palette.ink2), minScale = FIT_MIN_SCALE_SETTINGS)
    }
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .focusRing(RoundedCornerShape(Radius.Medium))
            .toggleable(value = checked, interactionSource = null, indication = null, role = Role.Switch, onValueChange = onChange)
            // При крупном шрифте поля уже: «Benachrichtigungsleiste» в узком окне не хватало одной буквы.
            .padding(horizontal = if (large) 10.dp else 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        // При крупном шрифте название и пояснение идут во всю ширину: рядом с переключателем длинное слово не помещалось.
        if (large) {
            name()
            explanation()
            Box(Modifier.align(Alignment.End)) { PlainSwitch(checked) }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    name()
                    explanation()
                }
                PlainSwitch(checked)
            }
        }
    }
}

/** Один вариант в раскрытом списке: название и галочка у выбранного. Нажатие по всей строке (высота не меньше 48 dp). */
@Composable
internal fun ChoiceOption(title: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalPogodaPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .focusRing(RoundedCornerShape(Radius.Medium))
            .selectable(selected = selected, interactionSource = null, indication = null, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FitText(title, if (selected) TextRole.strong() else TextRole.body(), Modifier.weight(1f), maxLines = 2, minScale = FIT_MIN_SCALE_SETTINGS)
        if (selected) {
            LineIconView(LineIcons.Check, 20.dp, palette.accent)
        } else {
            Spacer(Modifier.size(20.dp))
        }
    }
}

/**
 * Строка «название, выбранное значение, стрелка», по нажатию под ней раскрываются варианты: редкая настройка не занимает
 * пол-экрана (макет, доска 19, «Заливка карточек»).
 */
@Composable
internal fun FoldedOption(title: String, value: String, options: @Composable ColumnScope.() -> Unit) {
    val palette = LocalPogodaPalette.current
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .focusRing(RoundedCornerShape(Radius.Medium))
                .clickable(interactionSource = null, indication = null, role = Role.Button) { open = !open }
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                FitText(title, TextRole.strong(), maxLines = 2, minScale = FIT_MIN_SCALE_SETTINGS)
                FitText(value, TextRole.caption(palette.ink2), maxLines = 2, minScale = FIT_MIN_SCALE_SETTINGS)
            }
            LineIconView(LineIcons.ChevronDown, 18.dp, palette.ink, Modifier.rotate(if (open) 180f else -90f))
        }
        AnimatedVisibility(open) {
            Column(Modifier.selectableGroup(), content = options)
        }
    }
}
