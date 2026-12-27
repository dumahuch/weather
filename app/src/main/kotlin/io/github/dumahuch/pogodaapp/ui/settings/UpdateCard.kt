package io.github.dumahuch.pogodaapp.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.CapsuleShape
import io.github.dumahuch.pogodaapp.ui.components.GlassCardBox
import io.github.dumahuch.pogodaapp.ui.components.LocalGlass
import io.github.dumahuch.pogodaapp.ui.components.OnGlass
import io.github.dumahuch.pogodaapp.ui.dimmed
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.update.UpdateStatus
import io.github.dumahuch.pogodaapp.update.UpdateUi
import java.util.Locale

private val ButtonDay = Color(0xFF15202E)
private val ButtonNight = Color(0xFFF2F6FA)

/** Уже этой ширины карточки (на единицу размера шрифта) посылка убирается: тексту и кнопке нужно место. */
private const val PICTURE_MIN_WIDTH_DP = 270f

/**
 * Карточка обновления наверху «Настроек», пока вышла новая версия (макет «Единый вид», доска 19): посылка на парашюте,
 * что будет, и кнопка. Во время скачивания и установки пишет, где дело; после сбоя посылки нет, остаётся причина и
 * повтор той же кнопкой.
 */
@Composable
internal fun UpdateCard(update: UpdateUi, onInstall: () -> Unit) {
    val offer = update.offer ?: return
    val megabytes = remember(offer.size) { String.format(Locale.getDefault(), "%.1f", offer.size / BYTES_PER_MB) }
    val text = when (update.status) {
        UpdateStatus.Downloading -> stringResource(R.string.settings_update_downloading, update.progress)
        UpdateStatus.Installing -> stringResource(R.string.settings_update_installing)
        UpdateStatus.NeedsPermission -> stringResource(R.string.settings_update_permission)
        UpdateStatus.Failed -> stringResource(R.string.settings_update_failed, update.error.orEmpty())
        else -> stringResource(R.string.settings_update_install_hint, megabytes)
    }
    val glass = LocalGlass.current
    val palette = glass.palette
    val dark = palette.smoke < 0.5f
    OnGlass(glass) {
        GlassCardBox(RoundedCornerShape(24.dp), glass, Modifier.fillMaxWidth()) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val picture = update.status != UpdateStatus.Failed &&
                    maxWidth >= (PICTURE_MIN_WIDTH_DP * LocalDensity.current.fontScale).dp
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (picture) {
                        Image(painterResource(R.drawable.update_parcel), null, Modifier.width(74.dp), contentScale = ContentScale.FillWidth)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.settings_updates_summary_available, offer.version),
                            style = TextRole.value(palette.ink),
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(text, style = TextRole.caption(palette.ink2))
                        Box(
                            Modifier
                                .focusRing(CapsuleShape)
                                .clickable(enabled = !update.busy, interactionSource = null, indication = null, role = Role.Button, onClick = onInstall)
                                .heightIn(min = 48.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                stringResource(R.string.settings_update_install, offer.version),
                                style = TextRole.strong(if (dark) Color.White else ButtonDay),
                                modifier = Modifier
                                    .background(dimmed(if (dark) ButtonDay else ButtonNight, !update.busy), CapsuleShape)
                                    .padding(horizontal = 18.dp, vertical = 11.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val BYTES_PER_MB = 1024.0 * 1024.0
