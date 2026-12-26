package io.github.dumahuch.pogodaapp.ui.crash

import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.crash.CrashKeeper
import io.github.dumahuch.pogodaapp.crash.DeveloperContact
import io.github.dumahuch.pogodaapp.crash.PendingCrash
import io.github.dumahuch.pogodaapp.ui.components.PlateButton
import io.github.dumahuch.pogodaapp.ui.components.PlateWindow
import io.github.dumahuch.pogodaapp.ui.pogodaText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Спрашивает об отчёте, если в прошлый раз приложение закрылось с ошибкой; об одном падении только один раз. */
@Composable
internal fun CrashPrompt() {
    val context = LocalContext.current
    val keeper = remember(context) { CrashKeeper(context.applicationContext) }
    var crash by remember { mutableStateOf<PendingCrash?>(null) }
    LaunchedEffect(keeper) { crash = withContext(Dispatchers.IO) { keeper.pending() } }
    val shown = crash ?: return
    val contact = remember(context) { DeveloperContact(context.applicationContext) }
    val close = {
        keeper.forget(shown)
        crash = null
    }
    CrashWindow(
        crash = shown,
        onMail = if (contact.hasAddress) ({ contact.mailReport(shown); close() }) else null,
        onShare = { contact.shareReport(shown); close() },
        onClose = close,
    )
}

/** Окно с вопросом: что случилось, что уйдёт в отчёте, сам отчёт по нажатию. Без [onMail] отправить можно только через «Поделиться». */
@Composable
internal fun CrashWindow(crash: PendingCrash, onMail: (() -> Unit)?, onShare: () -> Unit, onClose: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val at = remember(crash) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).format(crash.at.atZone(ZoneId.systemDefault()))
    }
    val later = stringResource(R.string.crash_later)
    val share = stringResource(R.string.crash_share)
    val mail = stringResource(R.string.crash_mail)
    PlateWindow(
        title = stringResource(R.string.crash_title),
        onClose = onClose,
        buttons = listOfNotNull(PlateButton(later, onClose), PlateButton(share, onShare), onMail?.let { PlateButton(mail, it) }),
    ) { plate ->
        Text(stringResource(R.string.crash_text, at), style = pogodaText(15f, 400, color = plate.ink, lineHeight = 1.4f))
        Text(stringResource(R.string.crash_privacy), style = pogodaText(13f, 400, color = plate.ink2, lineHeight = 1.4f))
        Text(
            stringResource(if (open) R.string.crash_hide_report else R.string.crash_show_report),
            style = pogodaText(13f, 600, color = plate.accent),
            modifier = Modifier.clickable(role = Role.Button) { open = !open },
        )
        if (open) {
            SelectionContainer {
                Text(crash.report, style = pogodaText(11f, 400, color = plate.ink2, lineHeight = 1.4f).copy(fontFamily = FontFamily.Monospace))
            }
        }
    }
}
