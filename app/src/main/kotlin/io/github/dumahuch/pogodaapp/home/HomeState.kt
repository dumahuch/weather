package io.github.dumahuch.pogodaapp.home

import io.github.dumahuch.pogodaapp.weather.AirQuality
import io.github.dumahuch.pogodaapp.weather.AlertSet
import io.github.dumahuch.pogodaapp.weather.Forecast
import io.github.dumahuch.pogodaapp.weather.HourPoint
import io.github.dumahuch.pogodaapp.weather.NowTrace
import io.github.dumahuch.pogodaapp.weather.Place
import io.github.dumahuch.pogodaapp.weather.PollenForecast

/**
 * Как обстоит дело с пыльцой DWD для места на экране. Нужно экрану проверки: по нему видно, почему плитка пуста
 * (вне сезона все значения нулевые, но загрузка при этом может работать).
 */
enum class PollenStatus {
    /** Файл ещё не запрашивался или запрос идёт. */
    Pending,

    /** Место вне границ 27 районов DWD (за пределами Германии). */
    OutsideGermany,

    /** Район найден, но файл не скачался или не разобрался. */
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
     * (и совсем не приходит без сети или за пределами Европы); пусто, пока его нет. [pollen] приходит так же отдельно:
     * индекс пыльцы DWD для района места (только Германия), пусто вне Германии, без сети и пока он не пришёл.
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
        val pollen: PollenForecast? = null,
        val pollenStatus: PollenStatus = PollenStatus.Pending,
        val alerts: AlertSet? = null,
        val radar: RadarView = RadarView.Loading,
        /** Как получилось «сейчас»: строки «откуда взято» на экране проверки. */
        val trace: NowTrace? = null,
    ) : HomeUiState
}
