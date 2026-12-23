package io.github.dumahuch.pogodaapp.notify

import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import io.github.dumahuch.pogodaapp.AppVersion
import io.github.dumahuch.pogodaapp.JobIds
import io.github.dumahuch.pogodaapp.data.BrightSkyAlertsClient
import io.github.dumahuch.pogodaapp.data.OpenMeteoClient
import io.github.dumahuch.pogodaapp.settings.AppSettings
import io.github.dumahuch.pogodaapp.settings.NotificationPrefs
import io.github.dumahuch.pogodaapp.settings.PreferencesSettingsStorage
import io.github.dumahuch.pogodaapp.ui.sky.NowStore
import io.github.dumahuch.pogodaapp.ui.sky.SkyBackgroundSnapshot
import io.github.dumahuch.pogodaapp.widget.WidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.ZonedDateTime

/**
 * Фоновое обновление виджета и уведомления о погоде, предупреждений DWD, «скоро дождь» и пыльцы через JobScheduler системы (без сторонних библиотек). Раз в
 * полчаса, только при сети; Android сам сдвигает запуск ради батареи, ночью реже. Задача переживает перезагрузку телефона.
 */
object WeatherJobs {
    private val PERIODIC_ID = JobIds.WEATHER_PERIODIC
    private val NOW_ID = JobIds.WEATHER_NOW
    private val SUMMARY_A = JobIds.SUMMARY_A
    private val SUMMARY_B = JobIds.SUMMARY_B
    private val PERIOD: Duration = Duration.ofMinutes(30)
    private val FLEX: Duration = Duration.ofMinutes(10)

    /** Разрешены ли приложению уведомления в системе (Android 13+: разрешение, и общий выключатель приложения). */
    fun notificationsAllowed(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    /**
     * Включает или снимает периодическое обновление по выключателям и по виджетам (пока на рабочем столе есть виджет
     * погоды, обновление нужно ему); повторный вызов ничего не дублирует.
     */
    fun sync(context: Context, prefs: NotificationPrefs) {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        syncSummary(context)
        if (!BackgroundPlan.periodicJobNeeded(prefs, notificationsAllowed(context), WidgetUpdater(context).hasWidgets())) {
            scheduler.cancel(PERIODIC_ID)
            scheduler.cancel(NOW_ID)
            return
        }
        if (scheduler.getPendingJob(PERIODIC_ID) != null) return
        val job = JobInfo.Builder(PERIODIC_ID, ComponentName(context, WeatherJobService::class.java))
            .setPeriodic(PERIOD.toMillis(), FLEX.toMillis())
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build()
        scheduler.schedule(job)
    }

    /**
     * Ставит разовую задачу вечерней сводки на ближайшее выбранное время (сегодня, сразу или завтра, см.
     * [SummaryNotice.delayUntilNext]) с окном [SummaryNotice.JOB_WINDOW] на сдвиг системой, или снимает её, если сводка выключена.
     * [runningId] номер задачи, которая идёт сейчас (если вызов из неё).
     */
    fun syncSummary(context: Context, runningId: Int? = null) {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        val settings = AppSettings(PreferencesSettingsStorage(context))
        val prefs = settings.notifications.value
        val next = if (runningId == SUMMARY_A) SUMMARY_B else SUMMARY_A
        listOf(SUMMARY_A, SUMMARY_B).filter { it != next && it != runningId }.forEach { scheduler.cancel(it) }
        if (!BackgroundPlan.summaryJobNeeded(prefs, notificationsAllowed(context))) {
            scheduler.cancel(next)
            return
        }
        val delay = SummaryNotice.delayUntilNext(ZonedDateTime.now(), prefs.summaryMinutes, settings.summarySentOn())
        val job = JobInfo.Builder(next, ComponentName(context, WeatherJobService::class.java))
            .setMinimumLatency(delay.toMillis())
            .setOverrideDeadline((delay + SummaryNotice.JOB_WINDOW).toMillis())
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build()
        scheduler.schedule(job)
    }

    /** Одно обновление как можно скорее (как только будет сеть): когда сохранённого свежего прогноза нет. */
    fun refreshSoon(context: Context) {
        val job = JobInfo.Builder(NOW_ID, ComponentName(context, WeatherJobService::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .build()
        context.getSystemService(JobScheduler::class.java).schedule(job)
    }
}

/**
 * Обновляет виджет, уведомление о погоде, предупреждения, «скоро дождь», пыльцу и вечернюю сводку; запросы в сеть идут в фоне, система ждёт их до [jobFinished]. Сбой одного
 * не мешает другому.
 */
class WeatherJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            try {
                // Один запрос прогноза на весь запуск: виджет, уведомление и сводка берут общий ответ.
                val agent = "PogodaApp/${AppVersion.read(applicationContext).name}"
                val forecast = JobForecast(OpenMeteoClient(userAgent = agent))
                // Предупреждения тоже одним запросом: их берут виджет (треугольник в 1×2) и уведомления.
                val alerts = JobAlerts(BrightSkyAlertsClient(userAgent = agent))
                val run = Run()
                // Без разрешения на уведомления обновляются только виджет и снимок неба: остальное показать некому.
                val allowed = WeatherJobs.notificationsAllowed(applicationContext)
                // Станция и радар до виджета и уведомления: по ним у обоих слово «сейчас».
                guarded(run, "наблюдения не получены") { NowStore(applicationContext).refresh() }
                guarded(run, "виджет не обновлён") { WidgetUpdater(applicationContext).refresh(forecast, alerts) }
                if (allowed) guarded(run, "уведомление о погоде не обновлено") { WeatherNotifier(applicationContext).refresh(forecast) }
                guarded(run, "снимок неба не записан") { SkyBackgroundSnapshot(applicationContext).refresh() }
                if (allowed) {
                    guarded(run, "предупреждения не обновлены") { AlertNotifier(applicationContext).refresh(alerts) }
                    guarded(run, "«скоро дождь» не проверено") { RainNotifier(applicationContext).refresh() }
                    guarded(run, "пыльца не проверена") { PollenNotifier(applicationContext).refresh() }
                    guarded(run, "вечерняя сводка не отправлена") { SummaryNotifier(applicationContext).refresh(forecast) }
                }
                guarded(run, "вечерняя сводка не поставлена") { WeatherJobs.syncSummary(applicationContext, params.jobId) }
                // Все шаги прошли без сбоев: прежняя строка ошибки в настройках устарела (раньше её стирало только уведомление о погоде).
                if (run.clean) AppSettings(PreferencesSettingsStorage(applicationContext)).setNoticeError(null)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    /** Ход одного запуска: все ли шаги дошли до конца без сбоев (сетевых тоже: шаг не сделан, ошибку прошлого запуска стирать рано). */
    private class Run {
        var clean = true
    }

    /**
     * Сбой в фоне не должен ронять приложение: уведомление останется прежним до следующего запуска. Сбой сети в настройках
     * не показывается ([NoticeFailure.isNetwork], причина только в журнале); остальные ошибки пишутся в строку настроек.
     */
    private suspend fun guarded(run: Run, what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            run.clean = false
            Log.w(TAG, what, e)
            if (!NoticeFailure.isNetwork(e)) {
                AppSettings(PreferencesSettingsStorage(applicationContext)).setNoticeError(NoticeFailure.describe(e))
            }
        }
    }

    /** Система прервала задачу (пропала сеть, экономия батареи): запрос отменяется, следующий запуск по расписанию. */
    override fun onStopJob(params: JobParameters): Boolean {
        scope.coroutineContext.cancelChildren()
        return false
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "PogodaNotify"
    }
}
