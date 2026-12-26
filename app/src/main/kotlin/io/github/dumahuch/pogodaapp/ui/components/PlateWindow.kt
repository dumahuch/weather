package io.github.dumahuch.pogodaapp.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.dumahuch.pogodaapp.settings.CardFill
import io.github.dumahuch.pogodaapp.ui.CapsuleShape
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.PogodaPalette
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.pogodaText

/** Высота окна: доля высоты экрана; остальное прокрутка внутри окна. */
private const val WINDOW_HEIGHT_SHARE = 0.85f

/** Кнопка внизу окна [PlateWindow]. */
internal class PlateButton(val label: String, val onClick: () -> Unit)

/**
 * Окно поверх экрана для длинного текста: сплошная плита без стекла, размытия, капель и тени (светлая при тёмном тексте
 * неба, иначе тёмная, цвета как у настройки «Заливка карточек»), содержимое прокручивается, кнопки всегда видны. Жест
 * «назад» и касание мимо окна вызывают [onClose]. Цвета текста внутри берутся из переданной палитры плиты.
 */
@Composable
internal fun PlateWindow(
    title: String,
    onClose: () -> Unit,
    buttons: List<PlateButton>,
    spacing: Dp = 12.dp,
    content: @Composable ColumnScope.(PogodaPalette) -> Unit,
) {
    val sky = LocalPogodaPalette.current
    val plate = sky.forCards(if (sky.darkInk) CardFill.SolidLight else CardFill.SolidDark)
    val maxHeight = (LocalConfiguration.current.screenHeightDp * WINDOW_HEIGHT_SHARE).dp
    val shape = RoundedCornerShape(Radius.Large)
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .clip(shape)
                .background(plate.glass)
                .border(1.dp, plate.glassLine, shape)
                .padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 8.dp),
        ) {
            Text(title, style = pogodaText(20f, 600, color = plate.ink), modifier = Modifier.semantics { heading() })
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(spacing),
            ) {
                content(plate)
            }
            // На узком окне и при крупном шрифте кнопки переходят на следующую строку, а не сжимаются.
            FlowRow(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.End) {
                buttons.forEach { button ->
                    Box(
                        Modifier
                            .heightIn(min = 48.dp)
                            .clip(CapsuleShape)
                            .clickable(role = Role.Button, onClick = button.onClick)
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(button.label, style = pogodaText(15f, 600, color = plate.accent))
                    }
                }
            }
        }
    }
}
