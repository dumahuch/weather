package io.github.dumahuch.pogodaapp.widget

import android.content.Context
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** Виджет «Обычно» на небе размером [widthDp] на [heightDp] с погодой этого телефона, для показа в приложении; пусто, если прогноза ещё нет. */
internal fun widgetSample(context: Context, widthDp: Int, heightDp: Int): ImageBitmap? = try {
    val updater = WidgetUpdater(context.applicationContext)
    updater.model()?.let { model ->
        updater.bitmap(model, WidgetFrame(WidgetLayouts.pick(widthDp, heightDp), widthDp, heightDp), WidgetStyle()).asImageBitmap()
    }
} catch (e: RuntimeException) {
    Log.w("PogodaWidget", "Не удалось нарисовать виджет для показа", e)
    null
}
