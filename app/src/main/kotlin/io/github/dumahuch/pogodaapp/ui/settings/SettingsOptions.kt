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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.components.LineIconView
import io.github.dumahuch.pogodaapp.ui.components.LineIcons
import io.github.dumahuch.pogodaapp.ui.dimmed
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.pogodaText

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
 * Заголовок группы в карточках «Вид» и «Уведомления» (0.8.68): мелкие жирные заглавные буквы, у всех групп кроме первой тонкая
 * линия на всю ширину и увеличенный отступ сверху, чтобы группы не сливались в сплошной текст.
 */
@Composable
internal fun GroupHeading(text: String, first: Boolean = false) {
    val ink2 = LocalPogodaPalette.current.ink2
    Column(Modifier.fillMaxWidth().padding(top = if (first) 8.dp else 16.dp)) {
        if (!first) Rule(start = 16.dp, strong = true)
        FitText(
            text.uppercase(),
            // При крупном шрифте без разрядки: с ней длинное слово заголовка не входило в строку и рвалось.
            pogodaText(11.5f, 700, color = ink2, letterSpacing = if (largeFont()) 0.sp else 0.8.sp),
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp, top = if (first) 0.dp else 16.dp, bottom = 4.dp)
                .semantics { heading() },
            minScale = FIT_MIN_SCALE_SETTINGS,
        )
    }
}

/** Тонкая линия-разделитель: от [start] до правого поля 16 dp. [strong] между группами, обычная как во всех карточках. */
@Composable
internal fun Rule(start: Dp, strong: Boolean = false) {
    val palette = LocalPogodaPalette.current
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = start, end = 16.dp)
            .height(1.dp)
            .background(if (strong) palette.ink2.copy(alpha = GROUP_RULE_ALPHA) else palette.glassLine),
    )
}

/** Прозрачность линии между группами: заметнее обычного разделителя. */
private const val GROUP_RULE_ALPHA = 0.28f

@Composable
internal fun SectionHeading(text: String) {
    FitText(
        text,
        pogodaText(15f, 600),
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp).semantics { heading() },
        minScale = FIT_MIN_SCALE_SETTINGS,
    )
}

/**
 * Строка с галочкой для выбора нескольких из списка; нажатие по всей строке (высота не меньше 48 dp). У строк настроек нет
 * подсветки нажатия, наведения и фокуса (0.7.15): при прокрутке длинных карточек на строках появлялись серые полосы (Дима 11.11.2026).
 */
@Composable
internal fun CheckOption(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val palette = LocalPogodaPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .focusRing(RoundedCornerShape(Radius.Medium))
            .toggleable(value = checked, interactionSource = null, indication = null, role = Role.Checkbox, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FitText(title, pogodaText(16f, if (checked) 600 else 500), Modifier.weight(1f), minScale = FIT_MIN_SCALE_SETTINGS)
        if (checked) {
            LineIconView(LineIcons.Check, 22.dp, palette.accent)
        } else {
            Spacer(Modifier.size(22.dp))
        }
    }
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
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = pogodaText(16f, 500), modifier = Modifier.weight(1f))
        Text(text, style = pogodaText(16f, 600, color = palette.accent))
    }
}

/** Выключатель: название, пояснение и переключатель справа. Нажатие по всей строке; недоступная строка бледнее. */
@Composable
internal fun ToggleOption(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    val palette = LocalPogodaPalette.current
    val large = largeFont()
    val name: @Composable () -> Unit = {
        FitText(
            title,
            pogodaText(16f, 500, color = if (enabled) Color.Unspecified else dimmed(LocalContentColor.current, false)),
            minScale = FIT_MIN_SCALE_SETTINGS,
        )
    }
    val explanation: @Composable () -> Unit = {
        FitText(hint, pogodaText(13f, 400, color = dimmed(palette.ink2, enabled)), minScale = FIT_MIN_SCALE_SETTINGS)
    }
    val switch: @Composable () -> Unit = {
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = palette.accent,
                checkedBorderColor = palette.accent,
                uncheckedThumbColor = palette.ink2,
                uncheckedTrackColor = Color.Transparent,
                uncheckedBorderColor = palette.ink2,
                disabledCheckedThumbColor = dimmed(Color.White, enabled),
                disabledCheckedTrackColor = dimmed(palette.accent, enabled),
                disabledCheckedBorderColor = dimmed(palette.accent, enabled),
                disabledUncheckedThumbColor = dimmed(palette.ink2, enabled),
                disabledUncheckedTrackColor = Color.Transparent,
                disabledUncheckedBorderColor = dimmed(palette.ink2, enabled),
            ),
        )
    }
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .focusRing(RoundedCornerShape(Radius.Medium))
            .toggleable(value = checked, interactionSource = null, indication = null, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            // При крупном шрифте поля уже: «Benachrichtigungsleiste» в узком окне не хватало одной буквы.
            .padding(horizontal = if (large) 10.dp else 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        // При крупном шрифте название и пояснение идут во всю ширину: рядом с переключателем длинное слово не помещалось.
        if (large) {
            name()
            explanation()
            Box(Modifier.align(Alignment.End)) { switch() }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    name()
                    explanation()
                }
                switch()
            }
        }
    }
}

/** Сдвиг пунктов подгруппы вправо от обычного поля. */
internal val SUB_INDENT = 12.dp

/**
 * Один вариант: название, пояснение и галочка у выбранного. Нажатие по всей строке (высота не меньше 60 dp).
 * [nested]: пункт подгруппы (0.8.68): сдвинут вправо, текст и интервал меньше, высота 52 dp, чтобы пункты читались одной группой.
 */
@Composable
internal fun ChoiceOption(title: String, hint: String, selected: Boolean, onClick: () -> Unit, nested: Boolean = false) {
    val palette = LocalPogodaPalette.current
    val titleSize = if (nested) 15f else 16f
    val hintSize = if (nested) 12f else 13f
    val lineHeight = if (nested) 1.15f else 1.25f
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (nested) 52.dp else 60.dp)
            .focusRing(RoundedCornerShape(Radius.Medium))
            .selectable(selected = selected, interactionSource = null, indication = null, role = Role.RadioButton, onClick = onClick)
            .padding(start = if (nested) SUB_INDENT + 16.dp else 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (nested) 1.dp else 2.dp)) {
            FitText(title, pogodaText(titleSize, if (selected) (if (nested) 700 else 600) else 500, lineHeight = lineHeight), minScale = FIT_MIN_SCALE_SETTINGS)
            FitText(hint, pogodaText(hintSize, 400, color = palette.ink2, lineHeight = lineHeight), minScale = FIT_MIN_SCALE_SETTINGS)
        }
        if (selected) {
            LineIconView(LineIcons.Check, 22.dp, palette.accent)
        } else {
            Spacer(Modifier.size(22.dp))
        }
    }
}
