package io.github.dumahuch.pogodaapp.widget

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Виджет для внешнего экрана раскладушки Samsung Galaxy Z Flip (Flex Window; шаг 250, 14.12.2026). Рисует то же, что обычный
 * виджет, тем же рисовальщиком ([WidgetUpdater]): отдельный приёмник нужен только затем, чтобы система Samsung показала его в списке
 * виджетов внешнего экрана (`com.samsung.android.appwidget.provider`, `display="sub_screen"`, категория `keyguard`, размер не меньше
 * 352×339 dp по документации Samsung для Flip5, https://developer.samsung.com/galaxy-z/flex_window.html). На рабочий стол телефона
 * он не попадает: у него нет категории `home_screen`. Внешний экран почти квадратный, поэтому раскладка выбирается через
 * [WidgetLayouts.pickForCover]. На самом телефоне не проверен.
 */
class CoverWidgetProvider : WeatherWidgetProvider() {
    companion object {
        /** В манифесте приёмник выключен: на телефонах Samsung включается при запуске приложения, один раз. */
        fun enableOnSamsung(context: Context) {
            if (!Build.MANUFACTURER.equals("samsung", ignoreCase = true)) return
            val component = ComponentName(context, CoverWidgetProvider::class.java)
            val enabled = PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            if (context.packageManager.getComponentEnabledSetting(component) == enabled) return
            context.packageManager.setComponentEnabledSetting(component, enabled, PackageManager.DONT_KILL_APP)
        }
    }
}
