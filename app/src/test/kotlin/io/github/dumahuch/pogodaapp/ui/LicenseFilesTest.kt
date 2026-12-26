package io.github.dumahuch.pogodaapp.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Тексты лицензий для экрана «Лицензии» лежат в `assets/licenses` копиями `third_party/`: расхождение значит, что одну забыли обновить. */
class LicenseFilesTest {

    private val names = listOf("OFL-Manrope.txt", "OFL-Bai-Jamjuree.txt", "OFL-Google-Sans-Flex.txt", "LICENSE-Lucide.txt", "Apache-2.0.txt", "BSD-2-MapLibre.txt")

    private fun file(vararg candidates: String): File =
        candidates.map { File(it) }.firstOrNull { it.isFile } ?: error("нет файла ${candidates.toList()}")

    @Test
    fun assetCopiesMatchThirdPartyOriginals() {
        for (name in names) {
            val asset = file("src/main/assets/licenses/$name", "app/src/main/assets/licenses/$name")
            val original = file("../third_party/$name", "third_party/$name")
            assertTrue("пустой текст $name", asset.length() > 0)
            assertEquals(name, original.readText(Charsets.UTF_8), asset.readText(Charsets.UTF_8))
        }
    }
}
