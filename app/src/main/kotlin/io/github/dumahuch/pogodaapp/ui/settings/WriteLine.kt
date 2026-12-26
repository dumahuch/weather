package io.github.dumahuch.pogodaapp.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.crash.DeveloperContact

/** Строка «Написать разработчику» в «О приложении»: открывает почту, где версия и модель телефона уже вписаны. */
@Composable
internal fun WriteLine() {
    val context = LocalContext.current
    val contact = remember(context) { DeveloperContact(context.applicationContext) }
    if (!contact.hasAddress) return
    ActionOption(
        title = stringResource(R.string.about_write_title),
        hint = stringResource(R.string.about_write_text),
        enabled = true,
        accent = true,
        onClick = contact::write,
    )
}
