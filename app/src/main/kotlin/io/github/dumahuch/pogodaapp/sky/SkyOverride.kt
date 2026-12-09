package io.github.dumahuch.pogodaapp.sky

import io.github.dumahuch.pogodaapp.weather.Condition

/**
 * Подстановка для экрана проверки: свой солнечный час, вид погоды, фаза луны и/или сильный ветер вместо настоящих.
 * Пустое значение означает «как есть». Ни на данные, ни на сохранённое она не влияет.
 */
internal data class SkyOverride(
    val solarHour: Double? = null,
    val condition: Condition? = null,
    /** Фаза луны как доля лунного месяца (0 новолуние, 0,5 полнолуние): луна показывается всегда, в любое время суток. */
    val moonCycle: Double? = null,
    /** Сильный ветер для значка у температуры (step-42): `true` показывает значок с ветром. */
    val windy: Boolean? = null,
    /** Гроза с дождём для значка у температуры (0.7.13): `true` показывает мокрую грозу, настоящих осадков не нужно. */
    val wet: Boolean? = null,
    /** Температура воздуха для инея на стекле (0.8.22): мороз без ожидания зимы. */
    val frostC: Double? = null,
    /** Прежний вид фаз луны четырьмя картинками (22.11.2026): сравнить с новой маской на шаре. */
    val oldMoon: Boolean = false,
    /** Морось (0.8.153): с [condition] «Дождь» небо, падение, стекло и значок рисуются как при настоящей мороси, осадков не нужно. */
    val drizzle: Boolean = false,
) {
    val active: Boolean get() =
        solarHour != null || condition != null || moonCycle != null || windy != null || wet != null || frostC != null || oldMoon || drizzle

    /** Морось для неба и стекла: подставленная на экране проверки или настоящая [real] (если вид погоды не подставлен). */
    fun drizzleOr(real: Boolean): Boolean = drizzle || (condition == null && real)
}
