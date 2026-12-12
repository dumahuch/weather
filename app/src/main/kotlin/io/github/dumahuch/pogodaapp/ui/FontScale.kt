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

/** Крупный ли шрифт: раскладка для него своя. */
fun isLargeFont(fontScale: Float): Boolean = fontScale >= LARGE_FONT_SCALE

/** Во сколько раз растут колонки и высоты ленты часов при шрифте [fontScale]. */
fun hourStripScale(fontScale: Float): Float = if (isLargeFont(fontScale)) LARGE_STRIP_SCALE else 1f

/** Крупный ли шрифт сейчас. */
@Composable
@ReadOnlyComposable
fun largeFont(): Boolean = isLargeFont(LocalDensity.current.fontScale)
