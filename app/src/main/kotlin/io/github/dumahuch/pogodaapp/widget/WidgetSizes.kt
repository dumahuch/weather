package io.github.dumahuch.pogodaapp.widget

import android.content.SharedPreferences
import android.util.SizeF
import kotlin.math.roundToInt

/**
 * Размеры виджетов для меню проверки (08.12.2026): какую раскладку выбрал виджет, по какому размеру и какие размеры сообщила
 * система. Клетки Pixel оценены по одному снимку, эти строки показывают настоящие числа на телефоне Димы.
 */
object WidgetSizes {
    private const val PREFIX = "size_"

    fun key(id: Int): String = "$PREFIX$id"

    /** «2×2 · 140×196 dp · система: 140×196, 304×94». */
    fun line(layout: WidgetLayout, widthDp: Int, heightDp: Int, system: List<Pair<Int, Int>>): String {
        val base = "${layout.cols}×${layout.rows} · $widthDp×$heightDp dp"
        return if (system.isEmpty()) base else base + " · " + system.joinToString(", ") { "${it.first}×${it.second}" }
    }

    fun remember(preferences: SharedPreferences, id: Int, layout: WidgetLayout, widthDp: Int, heightDp: Int, system: List<SizeF>) {
        val sizes = system.map { it.width.roundToInt() to it.height.roundToInt() }
        preferences.edit().putString(key(id), line(layout, widthDp, heightDp, sizes)).apply()
    }

    /** Все запомненные строки по номерам виджетов. */
    fun all(preferences: SharedPreferences): List<String> =
        preferences.all.filterKeys { it.startsWith(PREFIX) }.toSortedMap().values.mapNotNull { it as? String }
}
