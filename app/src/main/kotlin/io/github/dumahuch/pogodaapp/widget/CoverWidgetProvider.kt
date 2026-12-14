package io.github.dumahuch.pogodaapp.widget

/**
 * Виджет для внешнего экрана раскладушки Samsung Galaxy Z Flip (Flex Window; шаг 250, 14.12.2026). Рисует то же, что обычный
 * виджет, тем же рисовальщиком ([WidgetUpdater]): отдельный приёмник нужен только затем, чтобы система Samsung показала его в списке
 * виджетов внешнего экрана (`com.samsung.android.appwidget.provider`, `display="sub_screen"`, категория `keyguard`, размер не меньше
 * 352×339 dp по документации Samsung для Flip5, https://developer.samsung.com/galaxy-z/flex_window.html). На рабочий стол телефона
 * он не попадает: у него нет категории `home_screen`. Внешний экран почти квадратный, поэтому раскладка выбирается через
 * [WidgetLayouts.pick] с признаком внешнего экрана. На самом телефоне не проверен.
 */
class CoverWidgetProvider : WeatherWidgetProvider()
