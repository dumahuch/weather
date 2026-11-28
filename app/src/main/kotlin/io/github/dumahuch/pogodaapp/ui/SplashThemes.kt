package io.github.dumahuch.pogodaapp.ui

import android.app.Activity
import android.util.Log
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.ui.sky.SkySnapshotStorage

/**
 * Цвет заставки при запуске приложения (0.8.123). Заставку рисует система до первого кадра приложения, цвет у неё
 * задан темой заранее, поэтому ночью при запуске с нуля мигала светло-голубая заливка (замер 28.11.2026: 0,25–0,36 с).
 * Приложение при уходе с экрана выбирает из пяти тем ту, чей цвет ближе всего к последнему небу, и система запоминает
 * её для следующего запуска. Выбрать тему может только открытое приложение: если небо сменилось, пока оно было закрыто,
 * заставка остаётся прежней. Имена стилей (Theme.PogodaApp.Splash.*) менять нельзя: система хранит их по имени.
 */
internal object SplashThemes {

    /** Цвета ступеней (RGB): ночь, сумерки, тёплый (рассвет и закат), серый (пасмурно), день. Как в colors.xml. */
    val colors: IntArray = intArrayOf(0x1F2431, 0x3B3552, 0xA07A78, 0x7F8A98, 0x9DBFDD)

    private val themes: IntArray = intArrayOf(
        R.style.Theme_PogodaApp_Splash_Night,
        R.style.Theme_PogodaApp_Splash_Dusk,
        R.style.Theme_PogodaApp_Splash_Warm,
        R.style.Theme_PogodaApp_Splash_Gray,
        R.style.Theme_PogodaApp_Splash_Day,
    )

    /** Номер ступени, ближайшей по цвету к [rgb] (расстояние в RGB). */
    fun nearestIndex(rgb: Int): Int {
        val r = (rgb shr 16) and 0xFF
        val g = (rgb shr 8) and 0xFF
        val b = rgb and 0xFF
        var best = 0
        var bestDistance = Long.MAX_VALUE
        colors.forEachIndexed { i, c ->
            val dr = r - ((c shr 16) and 0xFF)
            val dg = g - ((c shr 8) and 0xFF)
            val db = b - (c and 0xFF)
            val distance = (dr * dr + dg * dg + db * db).toLong()
            if (distance < bestDistance) {
                bestDistance = distance
                best = i
            }
        }
        return best
    }

    /** Ставит заставку следующего запуска по последнему снимку неба; без снимка ничего не меняет. */
    fun applyForNextLaunch(activity: Activity) {
        try {
            val average = SkySnapshotStorage.averageRgb(activity) ?: return
            activity.splashScreen.setSplashScreenTheme(themes[nearestIndex(average)])
        } catch (e: RuntimeException) {
            Log.w("PogodaApp", "Тема заставки не выбрана", e)
        }
    }
}
