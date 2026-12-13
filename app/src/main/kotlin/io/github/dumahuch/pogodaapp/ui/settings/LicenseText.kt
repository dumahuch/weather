package io.github.dumahuch.pogodaapp.ui.settings

/** Абзац текста лицензии: [heading] истина у заголовка («PREAMBLE», «TERMINATION»), его в окне показывают жирнее. */
internal data class LicenseParagraph(val text: String, val heading: Boolean = false)

private val LIST_ITEM = Regex("""^(\d+\)|\([a-z]\)|\* ).*""")

/**
 * Текст лицензии без жёстких переносов: файлы лицензий набраны строками по 70–80 знаков, на узком окне и крупном шрифте
 * каждая такая строка ломается ещё раз и текст выходит рваным. Абзацы (их разделяют пустые строки, линии из дефисов,
 * заголовки из заглавных букв и пункты «1)», «(a)» и «* ») остаются абзацами, строки внутри абзаца склеиваются пробелом. Слова и их
 * порядок не меняются, исчезают только линии из дефисов и пустые строки (проверяет `LicenseTextTest`).
 */
internal fun reflowLicense(text: String): List<LicenseParagraph> {
    val result = mutableListOf<LicenseParagraph>()
    val current = StringBuilder()
    fun flush() {
        if (current.isNotEmpty()) {
            result += LicenseParagraph(current.toString())
            current.clear()
        }
    }
    for (raw in text.lines()) {
        val line = raw.trim()
        when {
            line.isEmpty() || isRule(line) -> flush()
            current.isEmpty() && isHeading(line) -> result += LicenseParagraph(line, heading = true)
            else -> {
                if (LIST_ITEM.matches(line)) flush()
                if (current.isNotEmpty()) current.append(' ')
                current.append(line)
            }
        }
    }
    flush()
    return result
}

/** Линия-разделитель из дефисов, знаков равенства или подчёркиваний. */
private fun isRule(line: String): Boolean = line.length >= 3 && line.all { it == '-' || it == '=' || it == '_' || it == '*' }

/** Заголовок: короткая строка без строчных букв и без точки в конце, первая в абзаце. */
private fun isHeading(line: String): Boolean =
    line.length <= 40 && line.any { it.isLetter() } && line.none { it.isLowerCase() } && !line.endsWith('.')
