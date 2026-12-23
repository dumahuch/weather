package io.github.dumahuch.pogodaapp.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.widget.RemoteViews
import io.github.dumahuch.pogodaapp.AppVersion
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.data.AlertsParser
import io.github.dumahuch.pogodaapp.data.BrightSkyAlertsClient
import io.github.dumahuch.pogodaapp.data.BrightSkyStationClient
import io.github.dumahuch.pogodaapp.data.ForecastCache
import io.github.dumahuch.pogodaapp.data.OpenMeteoClient
import io.github.dumahuch.pogodaapp.data.OpenMeteoParser
import io.github.dumahuch.pogodaapp.data.StationNow
import io.github.dumahuch.pogodaapp.data.StationParser
import io.github.dumahuch.pogodaapp.home.temperatureText
import io.github.dumahuch.pogodaapp.location.AssetPollenRegionLocator
import io.github.dumahuch.pogodaapp.notify.JobAlerts
import io.github.dumahuch.pogodaapp.notify.JobForecast
import io.github.dumahuch.pogodaapp.settings.AppSettings
import io.github.dumahuch.pogodaapp.settings.PreferencesSettingsStorage
import io.github.dumahuch.pogodaapp.ui.home.conditionNameRes
import io.github.dumahuch.pogodaapp.weather.Forecast
import io.github.dumahuch.pogodaapp.weather.ForecastException
import io.github.dumahuch.pogodaapp.weather.Place
import java.io.File
import java.time.Duration
import java.time.Instant
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Рисует виджеты погоды и обновляет их данные (0.8.8). Данные берутся из прогноза, который сохранило приложение для
 * места «там, где вы» (тот же файл, что у уведомления). Фоновая задача ([refresh]) приносит свежий прогноз, если сохранённому
 * больше [FRESH], и наблюдение станции ([WidgetObservation]); [renderAll] только перерисовывает по тому, что на диске (смена
 * размера, открытие и закрытие приложения).
 */
class WidgetUpdater(private val context: Context) {
    private val manager = AppWidgetManager.getInstance(context)
    private val component = ComponentName(context, WeatherWidgetProvider::class.java)
    private val cache = ForecastCache(File(context.filesDir, ForecastCache.CURRENT_PLACE_FILE))
    private val preferences = WidgetStyleStore.preferences(context)

    fun widgetIds(): IntArray = manager.getAppWidgetIds(component)

    fun hasWidgets(): Boolean = widgetIds().isNotEmpty()

    /**
     * Фоновая задача: свежий прогноз, если сохранённый устарел (запрос общий на запуск, [JobForecast]), предупреждения DWD для
     * треугольника в 1×2 ([JobAlerts], только в Германии), наблюдение станции и перерисовка всех виджетов.
     */
    suspend fun refresh(
        forecastRequest: JobForecast = JobForecast(OpenMeteoClient(userAgent = agent())),
        alertsRequest: JobAlerts = JobAlerts(BrightSkyAlertsClient(userAgent = agent())),
        stationRequest: BrightSkyStationClient = BrightSkyStationClient(userAgent = agent()),
    ) {
        if (!hasWidgets()) return
        val entry = cache.load() ?: return
        refreshAlerts(entry.place, alertsRequest)
        refreshObservation(entry.place, stationRequest)
        // Без сети запрос падает, но виджет всё равно перерисовывается: по возрасту данных он сам перейдёт на часовой ряд
        // или на «Нет данных». Сбой уходит дальше, в фоновую задачу: сбой сети там только в журнале, прочее в строке ошибки настроек.
        try {
            if (Duration.between(entry.savedAt, Instant.now()) > FRESH) {
                val raw = forecastRequest.raw(entry.place.latitude, entry.place.longitude)
                try {
                    OpenMeteoParser.parse(raw)
                    cache.save(entry.copy(savedAt = Instant.now(), raw = raw))
                } catch (e: ForecastException) {
                    Log.w(TAG, "ответ прогноза не разобран, виджет остаётся по прежнему", e)
                }
            }
        } finally {
            renderAll()
        }
    }

    /**
     * Предупреждения для места виджета: запоминаются только уровни и сроки выбранных человеком ([WidgetAlerts]). Вне Германии
     * их нет; при сбое сети остаётся прежняя запись (она сама устаревает через [WidgetAlerts.STALE]).
     */
    private suspend fun refreshAlerts(place: Place, request: JobAlerts) {
        if (AssetPollenRegionLocator(context).keyOf(place.latitude, place.longitude) == null) {
            preferences.edit().remove(ALERTS_KEY).apply()
            return
        }
        val set = try {
            AlertsParser.parse(request.raw(place.latitude, place.longitude))
        } catch (e: ForecastException) {
            Log.w(TAG, "предупреждения для виджета не получены", e)
            null
        } ?: return
        val now = Instant.now()
        val filter = AppSettings(PreferencesSettingsStorage(context)).alertFilter.value
        preferences.edit().putString(ALERTS_KEY, WidgetAlerts.encode(WidgetAlerts.pick(set, filter, now), now)).apply()
    }

    /**
     * Что сейчас видит станция над местом виджета (Дима 23.12.2026): один маленький запрос вместе с обычным обновлением. При
     * сбое остаётся прежняя запись, она сама устаревает.
     */
    private suspend fun refreshObservation(place: Place, request: BrightSkyStationClient) {
        val station = try {
            StationParser.parse(request.fetchRaw(place.latitude, place.longitude))
        } catch (e: ForecastException) {
            Log.w(TAG, "наблюдение станции для виджета не получено", e)
            null
        } ?: return
        saveObservation(station, place.latitude, place.longitude)
    }

    /**
     * Открытое приложение только что спросило станцию: если это место виджета, он берёт то же наблюдение, и после выхода из
     * приложения слово не расходится с «Главной». Читает файл прогноза: не с главного потока.
     */
    fun keepObservation(latitude: Double, longitude: Double, station: StationNow) {
        if (!hasWidgets()) return
        val place = cache.load()?.place ?: return
        if (!WidgetObservation.samePlace(latitude, longitude, place.latitude, place.longitude)) return
        saveObservation(station, place.latitude, place.longitude)
    }

    private fun saveObservation(station: StationNow, latitude: Double, longitude: Double) {
        preferences.edit().putString(OBSERVATION_KEY, WidgetObservation.encode(station, latitude, longitude)).apply()
    }

    /** Перерисовка по сохранённому прогнозу, без сети. Без сохранённого прогноза виджет пишет «Нет данных». */
    fun renderAll(ids: IntArray = widgetIds()) {
        if (ids.isEmpty()) return
        val entry = cache.load()
        val forecast = entry?.let { parse(it.raw) }
        val now = Instant.now()
        val model = if (entry != null && forecast != null) WidgetModels.ofStored(entry.place, forecast, now) else null
        val shown = model?.let { WidgetObservation.apply(it, preferences.getString(OBSERVATION_KEY, null)) }
            ?.copy(alertLevel = WidgetAlerts.levelAt(preferences.getString(ALERTS_KEY, null), now))
        for (id in ids) render(id, shown)
    }

    private fun parse(raw: String): Forecast? = try {
        OpenMeteoParser.parse(raw)
    } catch (e: ForecastException) {
        null
    }

    private fun render(id: Int, model: WidgetModel?) {
        val options = manager.getAppWidgetOptions(id)
        val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val widthDp = options.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, DEFAULT_DP)
        val heightDp = options.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, DEFAULT_DP)
        val layout = WidgetLayouts.pick(widthDp, heightDp)
        WidgetSizes.remember(preferences, id, layout, widthDp, heightDp, systemSizes(options))
        val density = context.resources.displayMetrics.density
        var widthPx = (widthDp * density).roundToInt().coerceAtLeast(1)
        var heightPx = (heightDp * density).roundToInt().coerceAtLeast(1)
        // Картинка в виджете ограничена памятью: сверх предела рисуем мельче, система растянет.
        val bytes = widthPx.toLong() * heightPx * BYTES_PER_PIXEL
        if (bytes > MAX_BITMAP_BYTES) {
            val shrink = sqrt(MAX_BITMAP_BYTES.toDouble() / bytes)
            widthPx = (widthPx * shrink).roundToInt().coerceAtLeast(1)
            heightPx = (heightPx * shrink).roundToInt().coerceAtLeast(1)
        }
        val settings = AppSettings(PreferencesSettingsStorage(context))
        val pxPerDp = widthPx.toFloat() / widthDp.coerceAtLeast(1)
        val bitmap = WidgetRenderer(context).render(model, layout, widthPx, heightPx, pxPerDp, WidgetStyleStore(context).read(id), settings.iconStyle.value)
        val views = RemoteViews(context.packageName, R.layout.widget_weather)
        views.setImageViewBitmap(R.id.widget_image, bitmap)
        views.setContentDescription(R.id.widget_image, description(model))
        openApp()?.let { views.setOnClickPendingIntent(R.id.widget_root, it) }
        manager.updateAppWidget(id, views)
    }

    /** Размеры, которые сообщила система (Android 12+): для строки в меню проверки, по ним видно, верно ли выбрана раскладка. */
    private fun systemSizes(options: Bundle): List<SizeF> =
        options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java).orEmpty()

    private fun agent(): String = "PogodaApp/${AppVersion.read(context).name}"

    /** Текст для чтения с экрана: «Ганновер, 7°, облачно». */
    private fun description(model: WidgetModel?): String {
        if (model == null) return context.getString(R.string.widget_no_data)
        val condition = context.getString(if (model.drizzle) R.string.wx_drizzle else conditionNameRes(model.condition))
        return context.getString(R.string.widget_description_reading, model.placeName.orEmpty(), temperatureText(model.temperature), condition)
    }

    /** Нажатие открывает приложение так же, как значок на рабочем столе. */
    private fun openApp(): PendingIntent? {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        private const val TAG = "PogodaWidget"
        private const val ALERTS_KEY = "alerts"
        private const val OBSERVATION_KEY = "observation"
        private val FRESH: Duration = Duration.ofMinutes(10)
        private const val DEFAULT_DP = 110
        private const val BYTES_PER_PIXEL = 4
        private const val MAX_BITMAP_BYTES = 6_000_000L

        /** Перерисовать виджеты в фоне и не ронять приложение, если что-то пошло не так. */
        fun renderInBackground(context: Context, ids: IntArray? = null, done: () -> Unit = {}) {
            val app = context.applicationContext
            CoroutineScope(Dispatchers.Default).launch {
                try {
                    val updater = WidgetUpdater(app)
                    updater.renderAll(ids ?: updater.widgetIds())
                } catch (e: Exception) {
                    Log.w(TAG, "виджет не перерисован", e)
                } finally {
                    done()
                }
            }
        }
    }
}
