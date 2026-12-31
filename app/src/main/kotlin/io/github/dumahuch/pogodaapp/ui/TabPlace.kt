package io.github.dumahuch.pogodaapp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.dumahuch.pogodaapp.home.HomeUiState
import io.github.dumahuch.pogodaapp.tour.TourScene
import io.github.dumahuch.pogodaapp.ui.components.AppTab
import io.github.dumahuch.pogodaapp.weather.Area

/**
 * В Германии ли место на экране (от этого зависит вкладка «Карта»). Пока новое место грузится, ответ прежний; когда вкладка
 * пропала из-под ног, [onMapGone] уводит с неё.
 */
@Composable
internal fun rememberGermany(content: HomeUiState.Content?, tab: AppTab, onMapGone: () -> Unit): Boolean {
    var germany by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(content?.area) {
        content?.let { germany = it.area == Area.Germany }
        if (!germany && tab == AppTab.Map) onMapGone()
    }
    return germany
}

/** Вкладка, на которой стоит экран подсказки; под настройками лежит «Главная». */
internal fun tabOf(scene: TourScene): AppTab = when (scene) {
    TourScene.Details -> AppTab.Details
    TourScene.Forecast -> AppTab.Forecast
    TourScene.Map -> AppTab.Map
    else -> AppTab.Home
}
