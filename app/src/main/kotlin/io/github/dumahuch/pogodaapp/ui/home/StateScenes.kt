package io.github.dumahuch.pogodaapp.ui.home

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.home.HomeUiState
import io.github.dumahuch.pogodaapp.ui.components.Scene
import io.github.dumahuch.pogodaapp.ui.components.SceneAction
import io.github.dumahuch.pogodaapp.ui.components.SceneCard

/**
 * Что показать вместо погоды, когда её нет: одна карточка со сценкой на «Главной», «Прогнозе» и «Подробно». Пока идёт загрузка,
 * карточки нет: видно собирающееся небо. Рядом с действием про место всегда «Найти город»: города выбираются и без геолокации.
 */
@Composable
internal fun StateScene(state: HomeUiState, permanentlyDenied: Boolean, actions: HomeActions) {
    val top = Modifier.padding(start = 24.dp, top = 38.dp, end = 24.dp)
    val findCity = SceneAction(stringResource(R.string.places_find), actions.onFindCity)
    val retry = SceneAction(stringResource(R.string.retry), actions.onRetry)
    when (state) {
        HomeUiState.NoPermission, HomeUiState.LocationUnavailable -> {
            // Нет доступа: «Разрешить», а после отказа с «больше не спрашивать» системное окно не появится, ведём в настройки.
            val first = when {
                state == HomeUiState.LocationUnavailable -> retry
                permanentlyDenied -> SceneAction(stringResource(R.string.noloc_settings), actions.onOpenSettings)
                else -> SceneAction(stringResource(R.string.noloc_allow), actions.onAllow)
            }
            SceneCard(
                Scene.PlaceLost,
                stringResource(R.string.place_lost_title),
                stringResource(R.string.place_lost_text),
                primary = first,
                modifier = top,
                secondary = findCity,
            )
        }
        HomeUiState.NoData -> SceneCard(
            Scene.NoNetwork,
            stringResource(R.string.nodata_title),
            stringResource(R.string.nodata_text),
            primary = retry,
            modifier = top,
        )
        HomeUiState.Loading, is HomeUiState.Content -> Unit
    }
}

/** Прогноз есть, а нужной странице части в нём нет (сохранён старой версией, устарел): обновить можно только по сети. */
@Composable
internal fun MissingDataCard(@StringRes title: Int, @StringRes text: Int, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    SceneCard(
        Scene.NoNetwork,
        stringResource(title),
        stringResource(text),
        primary = SceneAction(stringResource(R.string.retry), onRetry),
        modifier = modifier,
    )
}
