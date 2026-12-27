package io.github.dumahuch.pogodaapp.ui.sky

import android.content.Context
import android.util.Log
import io.github.dumahuch.pogodaapp.AppVersion
import io.github.dumahuch.pogodaapp.data.ForecastCache
import io.github.dumahuch.pogodaapp.data.ObservationClient
import io.github.dumahuch.pogodaapp.data.ObservationJson
import io.github.dumahuch.pogodaapp.location.AssetPollenRegionLocator
import io.github.dumahuch.pogodaapp.notify.WeatherJobs
import io.github.dumahuch.pogodaapp.notify.WeatherNotifier
import io.github.dumahuch.pogodaapp.settings.AppSettings
import io.github.dumahuch.pogodaapp.settings.PreferencesSettingsStorage
import io.github.dumahuch.pogodaapp.weather.Observation
import io.github.dumahuch.pogodaapp.weather.Place
import io.github.dumahuch.pogodaapp.widget.WidgetUpdater
import java.io.File
import java.time.Instant

/**
 * Последнее наблюдение места «там, где вы» для виджета и уведомлений ([Observation]): фоновая задача спрашивает станцию и радар тем
 * же источником, что «Главная» ([ObservationClient]), открытое приложение отдаёт своё. Только пока есть виджет, уведомление о погоде
 * или «Скоро дождь». Читает файлы и ходит в сеть: не с главного потока.
 */
internal class NowStore(private val context: Context) {
    private val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(): Observation? = ObservationJson.decode(preferences.getString(KEY, null))

    /** Фоновая задача: один раз за запуск, до виджета и уведомлений. */
    suspend fun refresh() {
        val place = neededPlace() ?: return
        save(client(context).observe(place.latitude, place.longitude, Instant.now()))
    }

    /**
     * Приложение только что получило наблюдение [seen]: если оно о месте «там, где вы», виджет и уведомление берут его же, и слово
     * не расходится с «Главной».
     */
    fun keep(seen: Observation) {
        val place = neededPlace() ?: return
        if (!seen.isAbout(place.latitude, place.longitude)) return
        save(seen)
        try {
            WeatherNotifier(context).showFromCache()
        } catch (e: RuntimeException) {
            // Отказ системы принять уведомление не должен ронять приложение.
            Log.w(TAG, "уведомление о погоде не обновлено", e)
        }
    }

    private fun neededPlace(): Place? {
        val wanted = AppSettings(PreferencesSettingsStorage(context)).notifications.value
        val notice = (wanted.wanted || wanted.rainSoon) && WeatherJobs.notificationsAllowed(context)
        if (!notice && !WidgetUpdater(context).hasWidgets()) return null
        return ForecastCache(File(context.filesDir, ForecastCache.CURRENT_PLACE_FILE)).load()?.place
    }

    private fun save(seen: Observation) {
        if (seen.isEmpty) return
        preferences.edit().putString(KEY, ObservationJson.encode(seen.orKeep(load()))).apply()
    }

    companion object {
        fun client(context: Context) = ObservationClient("PogodaApp/${AppVersion.read(context).name}", AssetPollenRegionLocator(context))

        private const val TAG = "PogodaNow"
        private const val FILE = "now"
        private const val KEY = "observation"
    }
}
