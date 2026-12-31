package io.github.dumahuch.pogodaapp.tour

import androidx.annotation.StringRes
import io.github.dumahuch.pogodaapp.R

/** Что должно быть на экране, пока показывается подсказка: приложение открывает это само. */
enum class TourScene { Home, HomeHour, HomeRain, HomeTomorrow, Details, Forecast, Map, Settings }

/** Место на экране, вокруг которого подсказка оставляет окно; отмечается `Modifier.tourAnchor`. */
enum class TourTarget { Place, Captions, Hours, Rain, Weather, Tile, Days, MapLayers, MapTime, Notices, About }

/** С какой стороны от места лежит карточка, если помещается. */
enum class TourSide { Above, Below }

/**
 * Подсказки знакомства по порядку (макет «Знакомство и «Что нового»», принят Димой 30.12.2026). Без [target] карточка стоит
 * посередине: рабочий стол телефона приложение показать не может.
 */
enum class TourStep(
    val scene: TourScene,
    val target: TourTarget?,
    val side: TourSide,
    @param:StringRes val chapter: Int,
    @param:StringRes val title: Int,
    @param:StringRes val text: Int,
) {
    Place(TourScene.Home, TourTarget.Place, TourSide.Below, R.string.tab_home, R.string.tour_place_title, R.string.tour_place_text),
    Captions(TourScene.Home, TourTarget.Captions, TourSide.Below, R.string.tab_home, R.string.tour_captions_title, R.string.tour_captions_text),
    Hour(TourScene.HomeHour, TourTarget.Hours, TourSide.Above, R.string.tab_home, R.string.tour_hour_title, R.string.tour_hour_text),
    Rain(TourScene.HomeRain, TourTarget.Rain, TourSide.Above, R.string.tab_home, R.string.tour_rain_title, R.string.tour_rain_text),
    Tomorrow(TourScene.HomeTomorrow, TourTarget.Weather, TourSide.Below, R.string.tab_home, R.string.tour_tomorrow_title, R.string.tour_tomorrow_text),
    Tile(TourScene.Details, TourTarget.Tile, TourSide.Below, R.string.tab_details, R.string.tour_tile_title, R.string.tour_tile_text),
    Days(TourScene.Forecast, TourTarget.Days, TourSide.Below, R.string.tab_forecast, R.string.tour_days_title, R.string.tour_days_text),
    MapLayers(TourScene.Map, TourTarget.MapLayers, TourSide.Below, R.string.tab_map, R.string.tour_layers_title, R.string.tour_layers_text),
    MapTime(TourScene.Map, TourTarget.MapTime, TourSide.Above, R.string.tab_map, R.string.tour_time_title, R.string.tour_time_text),
    Notices(TourScene.Settings, TourTarget.Notices, TourSide.Below, R.string.settings_title, R.string.tour_notices_title, R.string.tour_notices_text),
    Widget(TourScene.Home, null, TourSide.Below, R.string.tour_chapter_desktop, R.string.tour_widget_title, R.string.tour_widget_text),
    About(TourScene.Settings, TourTarget.About, TourSide.Below, R.string.settings_title, R.string.tour_about_title, R.string.tour_about_text),
}

/** Что из показываемого сейчас есть на экранах: подсказка про то, чего нет, пропускается. */
data class TourFacts(
    /** Прогноз на экране. */
    val forecast: Boolean = false,
    /** В прогнозе есть подробности часов: открывается панель часа и есть плитки. */
    val details: Boolean = false,
    /** На ленте часов есть дождь или снег. */
    val rain: Boolean = false,
    val tomorrow: Boolean = false,
    /** Место в Германии: только там есть «Карта», предупреждения и «скоро дождь». */
    val germany: Boolean = true,
)

fun tourSteps(facts: TourFacts): List<TourStep> = TourStep.entries.filter { step ->
    when (step) {
        TourStep.Captions, TourStep.Days -> facts.forecast
        TourStep.Hour, TourStep.Tile -> facts.forecast && facts.details
        TourStep.Rain -> facts.forecast && facts.rain
        TourStep.Tomorrow -> facts.forecast && facts.tomorrow
        TourStep.MapLayers, TourStep.MapTime, TourStep.Notices -> facts.germany
        else -> true
    }
}
