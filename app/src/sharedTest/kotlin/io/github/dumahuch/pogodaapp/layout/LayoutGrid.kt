package io.github.dumahuch.pogodaapp.layout

/** Размер окна в dp. */
data class LayoutWindow(val widthDp: Int, val heightDp: Int)

/** Одно сочетание проверки: окно, масштаб шрифта и язык интерфейса. */
data class LayoutCase(val window: LayoutWindow, val fontScale: Float, val language: String) {
    val name: String get() = "${window.widthDp}x${window.heightDp}_f${fontScale}_$language"

    /** Строка для Robolectric (порядок как в ресурсах Android): язык, окно, светлая тема, 420 dpi как у Pixel. */
    val qualifiers: String get() = "$language-w${window.widthDp}dp-h${window.heightDp}dp-notnight-420dpi"

    companion object {
        /** 420 dpi это 2,625 px на dp. */
        const val DENSITY = 2.625f
    }
}

/**
 * Сетка проверки вёрстки: окна от старого узкого телефона до широкого окна книжки, три размера шрифта.
 * Окна не привязаны к моделям: узкое, обычное, вытянутое, почти квадратное, широкое.
 */
object LayoutGrid {
    val windows = listOf(
        LayoutWindow(320, 640),
        LayoutWindow(360, 780),
        LayoutWindow(412, 915),
        LayoutWindow(412, 1010),
        LayoutWindow(380, 390),
        LayoutWindow(600, 700),
        LayoutWindow(840, 1000),
    )
    val fonts = listOf(1.0f, 1.3f, 2.0f)

    fun cases(language: String): List<LayoutCase> =
        windows.flatMap { window -> fonts.map { font -> LayoutCase(window, font, language) } }
}
