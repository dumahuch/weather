package io.github.dumahuch.pogodaapp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalDensity

/*
 * Крупный шрифт системы (design-system-details §4, макет 11.12.2026): до 1,3 раскладка не меняется, со следующей ступени
 * Android (1,5) плитки встают в одну колонку, строки переносятся, жёстких высот и обрезки у нужного текста нет.
 */

/** С этого размера шрифта системы раскладка перестраивается: у Pixel ступени 1,3, 1,5, 1,8, 2,0. */
const val LARGE_FONT_SCALE = 1.5f

/** Лента «По часам» при крупном шрифте шире и выше во столько раз: текст растёт полностью (Дима 11.12.2026, вариант 1). */
const val LARGE_STRIP_SCALE = 1.6f

/** С этой ширины окна (dp) «Главная» встаёт в две колонки, а лента «По часам» крупнее (книжка, планшет; Дима 20.12.2026, вариант 2). */
const val WIDE_WINDOW_DP = 600f

/** С этой ширины окна (dp) лента «По часам» ещё крупнее (широкое окно). */
const val EXPANDED_WINDOW_DP = 840f

/** Во сколько раз лента «По часам» крупнее на окне 600 dp и шире, и на окне 840 dp и шире (по макету варианта 2). */
const val WIDE_STRIP_SCALE = 1.3f
const val EXPANDED_STRIP_SCALE = 1.5f

/** Широкое ли окно: «Главная» в две колонки (слева температура, справа слова и показатели). */
/**
 * Допуск на границах ширины: ширина окна в dp получается делением пикселей на плотность и бывает 599,99 вместо 600
 * (так было на эмуляторе 21.12.2026, окно 600 dp встало телефонной раскладкой).
 */
private const val WINDOW_EDGE_TOLERANCE_DP = 0.5f

fun isWideWindow(widthDp: Float): Boolean = widthDp >= WIDE_WINDOW_DP - WINDOW_EDGE_TOLERANCE_DP

/** Очень широкое окно (840 dp и шире): слова справа и лента «По часам» ещё крупнее. */
fun isExpandedWindow(widthDp: Float): Boolean = widthDp >= EXPANDED_WINDOW_DP - WINDOW_EDGE_TOLERANCE_DP

/**
 * Во сколько раз значки погоды в ленте «По часам» крупнее из-за ширины окна (макет варианта 2, Дима 21.12.2026):
 * 40 dp от 600 dp и 52 dp от 840 dp вместо 24 dp. Под них лента выше, график опускается (см. HourlyStrip).
 */
const val WIDE_GLYPH_SCALE = 40f / 24f
const val EXPANDED_GLYPH_SCALE = 52f / 24f

fun hourGlyphWindowScale(widthDp: Float): Float = when {
    isExpandedWindow(widthDp) -> EXPANDED_GLYPH_SCALE
    isWideWindow(widthDp) -> WIDE_GLYPH_SCALE
    else -> 1f
}

/** Две колонки на «Главной» (слева температура, справа слова и показатели): широкое окно и не крупный шрифт; при крупном шрифте прежняя раскладка. */
fun usesTwoColumns(widthDp: Float, fontScale: Float): Boolean = isWideWindow(widthDp) && !isLargeFont(fontScale)

/** Во сколько раз лента «По часам» крупнее из-за ширины окна: 1 на телефоне, 1,3 от 600 dp, 1,5 от 840 dp. */
fun hourStripWindowScale(widthDp: Float): Float = when {
    isExpandedWindow(widthDp) -> EXPANDED_STRIP_SCALE
    isWideWindow(widthDp) -> WIDE_STRIP_SCALE
    else -> 1f
}

/**
 * Низкое ли окно для «Карты»: кнопки слоёв столбцом не оставляют места панели времени (почти квадратный внешний экран;
 * при крупном шрифте и узкий старый телефон).
 */
fun isShortMapWindow(heightDp: Float, fontScale: Float): Boolean = heightDp < 520f || (isLargeFont(fontScale) && heightDp < 700f)

/** Входит ли на «Карту» карточка «Радар молчит» вместе с легендой, кнопками слоёв и панелью времени. */
fun fitsRadarCard(heightDp: Float, fontScale: Float): Boolean = heightDp >= 700f * fontScale

/** Крупный ли шрифт: раскладка для него своя. */
fun isLargeFont(fontScale: Float): Boolean = fontScale >= LARGE_FONT_SCALE

/** Во сколько раз растут колонки и высоты ленты часов при шрифте [fontScale]. */
fun hourStripScale(fontScale: Float): Float = if (isLargeFont(fontScale)) LARGE_STRIP_SCALE else 1f

/** Крупный ли шрифт сейчас. */
@Composable
@ReadOnlyComposable
fun largeFont(): Boolean = isLargeFont(LocalDensity.current.fontScale)
