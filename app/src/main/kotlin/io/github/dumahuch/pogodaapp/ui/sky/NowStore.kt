package io.github.dumahuch.pogodaapp.ui.sky

import android.content.Context
import android.util.Log
import io.github.dumahuch.pogodaapp.data.ForecastCache
import io.github.dumahuch.pogodaapp.notify.WeatherJobs
import io.github.dumahuch.pogodaapp.notify.WeatherNotifier
import io.github.dumahuch.pogodaapp.settings.AppSettings
import io.github.dumahuch.pogodaapp.settings.PreferencesSettingsStorage
import io.github.dumahuch.pogodaapp.sky.NowObservation
import io.github.dumahuch.pogodaapp.weather.Place
import io.github.dumahuch.pogodaapp.widget.WidgetUpdater
import java.io.File
import java.time.Instant

/**
 * Наблюдение для виджета и уведомления о погоде ([NowObservation]): фоновая задача спрашивает станцию и радар теми же
 * запросами, что «Главная» ([fetchSkyObservation]), открытое приложение отдаёт своё. Только для места «там, где вы» и только
 * пока есть виджет или уведомление о погоде. Читает файлы и ходит в сеть: не с главного потока.
 */
internal class NowStore(private val context: Context) {
    private val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(): NowObservation? = NowObservation.decode(preferences.getString(KEY, null))

    /** Фоновая задача: один раз за запуск, до виджета и уведомления. */
    suspend fun refresh() {
        val place = neededPlace() ?: return
        save(place, fetchSkyObservation(context, place.latitude, place.longitude, Instant.now()))
    }

    /**
     * Приложение только что получило наблюдение для места ([latitude], [longitude]): если это место «там, где вы», виджет и
     * уведомление берут его же, и слово не расходится с «Главной».
     */
    fun keep(latitude: Double, longitude: Double, got: SkyObservation) {
        val place = neededPlace() ?: return
        if (!NowObservation(place.latitude, place.longitude, null, emptyList()).isAbout(latitude, longitude)) return
        save(place, got)
        try {
            WeatherNotifier(context).showFromCache()
        } catch (e: RuntimeException) {
            // Отказ системы принять уведомление не должен ронять приложение.
            Log.w(TAG, "уведомление о погоде не обновлено", e)
        }
    }

    private fun neededPlace(): Place? {
        val notice = AppSettings(PreferencesSettingsStorage(context)).notifications.value.wanted &&
            WeatherJobs.notificationsAllowed(context)
        if (!notice && !WidgetUpdater(context).hasWidgets()) return null
        return ForecastCache(File(context.filesDir, ForecastCache.CURRENT_PLACE_FILE)).load()?.place
    }

    /** Чего не получили (сеть), остаётся прежним для того же места: оно само устареет. */
    private fun save(place: Place, got: SkyObservation) {
        if (got.station == null && got.radar == null) return
        val before = load()?.takeIf { it.isAbout(place.latitude, place.longitude) }
        val observation = NowObservation(
            place.latitude,
            place.longitude,
            got.station ?: before?.station,
            got.radar ?: before?.radar.orEmpty(),
        )
        preferences.edit().putString(KEY, observation.encode()).apply()
    }

    private companion object {
        const val TAG = "PogodaNow"
        const val FILE = "now"
        const val KEY = "observation"
    }
}
