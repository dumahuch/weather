package io.github.dumahuch.pogodaapp.home

import io.github.dumahuch.pogodaapp.weather.AirQuality
import io.github.dumahuch.pogodaapp.weather.AlertSet
import io.github.dumahuch.pogodaapp.weather.Area
import io.github.dumahuch.pogodaapp.weather.Forecast
import io.github.dumahuch.pogodaapp.weather.HourPoint
import io.github.dumahuch.pogodaapp.weather.NowTrace
import io.github.dumahuch.pogodaapp.weather.Place
import io.github.dumahuch.pogodaapp.weather.PollenForecast

/**
 * Как обстоит дело с пыльцой для места на экране. По нему прячется плитка ([NotCovered]), а экран проверки объясняет пустую
 * (вне сезона значения нулевые, но загрузка при этом может работать).
 */
enum class PollenStatus {
    /** Файл ещё не запрашивался или запрос идёт. */
    Pending,

    /** Для места пыльцы нет: не Германия и не Европа, либо европейская модель сейчас ничего не даёт (вне сезона). */
    NotCovered,

    /** Источник не ответил или ответ не разобрался. */
    Unavailable,

    /** Пыльца загружена. */
    Loaded,
}

/** Всё, что может показывать вкладка «Главная». */
sealed interface HomeUiState {

    /** Первый запуск или смена места: вместо чисел заглушки, пока не пришли данные. */
    data object Loading : HomeUiState

    /** Нет разрешения на местоположение: карточка «Разрешить». */
    data object NoPermission : HomeUiState

    /** Разрешение есть, но место определить не удалось (геолокация выключена или нет сигнала). */
    data object LocationUnavailable : HomeUiState

    /** Нет сети и нет сохранённых данных. */
    data object NoData : HomeUiState

    /**
     * Есть прогноз, уже поправленный станцией и радаром ([NowForecast]). [offline] означает, что обновить не вышло и показаны сохранённые данные;
     * [staleHours] сколько полных часов им, 0 если меньше часа. [airQuality] приходит отдельным запросом позже прогноза
     * (и совсем не приходит без сети); пусто, пока его нет, а там, где воздух не считают, [airCovered] false. [pollen]
     * приходит так же отдельно: индекс DWD в Германии, модель CAMS в остальной Европе; пусто без сети, пока не пришёл и там,
     * где его нет ([pollenStatus]). [area] область места: вне Германии нет вкладки «Карта».
     * [alerts] официальные предупреждения DWD для места (только Германия): пусто, пока они не пришли; вне Германии
     * пустой набор. Истёкшие из набора не удаляются, их отсеивает экран ([AlertSet.shownAt]).
     */
    data class Content(
        val place: Place,
        val forecast: Forecast,
        val strip: List<HourPoint>,
        val offline: Boolean,
        val staleHours: Int,
        val airQuality: AirQuality? = null,
        val airCovered: Boolean = true,
        val area: Area = Area.Germany,
        val pollen: PollenForecast? = null,
        val pollenStatus: PollenStatus = PollenStatus.Pending,
        val alerts: AlertSet? = null,
        val radar: RadarView = RadarView.Loading,
        /** Как получилось «сейчас»: строки «откуда взято» на экране проверки. */
        val trace: NowTrace? = null,
    ) : HomeUiState
}
