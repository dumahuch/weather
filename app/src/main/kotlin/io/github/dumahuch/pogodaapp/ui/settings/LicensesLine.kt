package io.github.dumahuch.pogodaapp.ui.settings

import android.content.res.AssetManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.components.PlateButton
import io.github.dumahuch.pogodaapp.ui.components.PlateWindow
import io.github.dumahuch.pogodaapp.ui.pogodaText
import java.io.IOException

/** Файлы с полными текстами лицензий шрифтов, значков и библиотек (`assets/licenses`); копии `third_party/`, их сверяет `LicenseFilesTest`. */
internal val LICENSE_FILES = listOf("OFL-Manrope.txt", "OFL-Bai-Jamjuree.txt", "OFL-Google-Sans-Flex.txt", "LICENSE-Lucide.txt", "Apache-2.0.txt", "BSD-2-MapLibre.txt")

/**
 * Строка «Лицензии» в «О приложении»: кратко, чьи шрифты, значки и библиотеки в приложении и на каких условиях; по нажатию
 * открывается окно с полными текстами лицензий шрифтов и значков (OFL и ISC требуют, чтобы текст шёл вместе с файлами).
 * Окно, а не раскрытие в карточке: тексты длиннее экрана, на стеклянной карточке такой высоты капли и иней строили
 * карту в десятки мегабайт и приложение вылетало (стенд 13.12.2026). Названия лицензий не переводятся.
 */
@Composable
internal fun LicensesLine() {
    val palette = LocalPogodaPalette.current
    var open by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = { open = true })
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(stringResource(R.string.about_licenses_title), style = pogodaText(16f, 500))
        Text(stringResource(R.string.about_licenses_text), style = pogodaText(13f, 400, color = palette.ink2))
        Text(
            stringResource(R.string.about_licenses_show),
            style = pogodaText(13f, 600, color = palette.accent),
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    if (open) LicensesWindow(onClose = { open = false })
}

/** Окно с полными текстами. Читаются из `assets` только при открытии, жёсткие переносы строк склеены ([reflowLicense]). */
@Composable
private fun LicensesWindow(onClose: () -> Unit) {
    val assets = LocalContext.current.assets
    val texts = remember(assets) { LICENSE_FILES.map { reflowLicense(readLicense(assets, it)) } }
    PlateWindow(
        title = stringResource(R.string.about_licenses_title),
        onClose = onClose,
        buttons = listOf(PlateButton(stringResource(R.string.about_licenses_close), onClose)),
        spacing = 24.dp,
    ) { plate ->
        texts.forEach { license ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                license.forEach { part ->
                    Text(
                        part.text,
                        style = if (part.heading) pogodaText(12f, 700, color = plate.ink, lineHeight = 1.4f) else pogodaText(12f, 400, color = plate.ink2, lineHeight = 1.4f),
                    )
                }
            }
        }
    }
}

/** Текст лицензии из `assets/licenses`; нет файла: пустая строка (приложение не падает, пустой блок виден на проверке). */
private fun readLicense(assets: AssetManager, name: String): String = try {
    assets.open("licenses/$name").bufferedReader(Charsets.UTF_8).use { it.readText().trim() }
} catch (e: IOException) {
    ""
}
