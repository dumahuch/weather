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
import io.github.dumahuch.pogodaapp.ui.pogodaText
import java.io.IOException

/** Файлы с полными текстами лицензий шрифтов и значков (`assets/licenses`); копии `third_party/`, их сверяет `LicenseFilesTest`. */
internal val LICENSE_FILES = listOf("OFL-Manrope.txt", "OFL-Bai-Jamjuree.txt", "LICENSE-Lucide.txt")

/**
 * Строка «Лицензии» в «О приложении»: кратко, чьи шрифты, значки и библиотеки в приложении и на каких условиях; по нажатию
 * показываются полные тексты лицензий шрифтов и значков (OFL и ISC требуют, чтобы текст шёл вместе с файлами). Тексты читаются
 * из `assets` только при раскрытии. Названия лицензий не переводятся.
 */
@Composable
internal fun LicensesLine() {
    val palette = LocalPogodaPalette.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val assets = LocalContext.current.assets
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = { expanded = !expanded })
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(stringResource(R.string.about_licenses_title), style = pogodaText(16f, 500))
        Text(stringResource(R.string.about_licenses_text), style = pogodaText(13f, 400, color = palette.ink2))
        Text(
            stringResource(if (expanded) R.string.about_licenses_hide else R.string.about_licenses_show),
            style = pogodaText(13f, 600, color = palette.accent),
            modifier = Modifier.padding(top = 4.dp),
        )
        if (expanded) {
            val texts = remember(assets) { LICENSE_FILES.map { readLicense(assets, it) } }
            texts.forEach { text ->
                Text(text, style = pogodaText(11f, 400, color = palette.ink2), modifier = Modifier.padding(top = 12.dp))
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
