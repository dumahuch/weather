package io.github.dumahuch.pogodaapp.ui.sky

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.dumahuch.pogodaapp.R

/** Скорость запуска по записям системы ([StartTimes]): снимок этой строки заменяет замер с компьютера. */
@Composable
internal fun StartSection() {
    val context = LocalContext.current
    val starts = remember { StartTimes.cold(context) }
    Caption(stringResource(R.string.check_start_title))
    Info(
        if (starts.isEmpty()) {
            stringResource(R.string.check_start_none)
        } else {
            stringResource(R.string.check_start_times, starts.size, StartTimes.median(starts), starts.min(), starts.max())
        },
    )
}
