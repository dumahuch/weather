package io.github.dumahuch.pogodaapp.ui.map

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import io.github.dumahuch.pogodaapp.AppVersion
import io.github.dumahuch.pogodaapp.JobIds
import io.github.dumahuch.pogodaapp.map.MapPreload
import io.github.dumahuch.pogodaapp.settings.AppSettings
import io.github.dumahuch.pogodaapp.settings.PreferencesSettingsStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

/**
 * Фоновая подгрузка карты (с 0.8.151 после каждого прогона ICON-D2, раньше раз в сутки утром): система будит
 * [MapPreloadJobService] примерно через [MapPreload.FIRST_CHECK] после старта прогона, и если DWD уже выложил прогон,
 * все слои модели на шкалу карты ложатся на диск ([MapPreload]). Не выложил: повтор через 10 минут, потом ждём следующего
 * прогона ([MapPreload.nextWake]). Только по Wi-Fi и не при севшей батарее: около 15 МБ за раз, выбор «Подгрузка
 * карты» на неё не действует (по мобильной сети фоном карта не качает вообще); выключатель в настройках отменяет задачу
 * совсем ([AppSettings.mapMorning]); карту не открывали больше суток: задача ничего не качает ([MapPreload.wanted]).
 * Крайнего срока у задачи нет нарочно: срок систему обязывает запустить задачу и без Wi-Fi.
 */
object MapPreloadJobs {
    /** Задача, которая идёт сейчас, ставит следующую под другим номером: одинаковый номер остановил бы её саму. */
    private val ID_A = JobIds.MAP_PRELOAD_A
    private val ID_B = JobIds.MAP_PRELOAD_B

    /**
     * Ставит задачу на ближайшую проверку, если она ещё не стоит; повторный вызов ничего не дублирует. [runningId] номер
     * задачи, которая идёт сейчас (вызов из неё): следующая ставится под другим номером, [retry] просит повтор через
     * [MapPreload.RETRY] (прогон ещё не выложен или лёг не весь).
     */
    fun sync(context: Context, runningId: Int? = null, retry: Boolean = false) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (!AppSettings(PreferencesSettingsStorage(context)).mapMorning.value) {
            scheduler.cancel(ID_A)
            scheduler.cancel(ID_B)
            return
        }
        if (runningId == null && (scheduler.getPendingJob(ID_A) != null || scheduler.getPendingJob(ID_B) != null)) return
        val next = if (runningId == ID_A) ID_B else ID_A
        val now = Instant.now()
        val delay = Duration.between(now, MapPreload.nextWake(now, retry))
        val job = JobInfo.Builder(next, ComponentName(context, MapPreloadJobService::class.java))
            .setMinimumLatency(delay.toMillis())
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
            .setRequiresBatteryNotLow(true)
            .setPersisted(true)
            .build()
        scheduler.schedule(job)
    }

    /** Карту открыли: от этого момента фон считается нужным ещё сутки ([MapPreload.IDLE_STOP]). */
    fun markShown(context: Context) {
        AppSettings(PreferencesSettingsStorage(context)).markMapShown(Instant.now())
    }
}

/** Кладёт кадры модели на диск заранее; запускает только система. Сбой не роняет приложение: кадры подгрузятся при открытии карты. */
class MapPreloadJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var stopped = false

    override fun onStartJob(params: JobParameters): Boolean {
        stopped = false
        scope.launch {
            var retry = false
            try {
                retry = preload()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Подгрузка карты не удалась", e)
                retry = true
            } finally {
                try {
                    MapPreloadJobs.sync(applicationContext, params.jobId, retry || stopped)
                } catch (e: Exception) {
                    Log.w(TAG, "Подгрузка карты не поставлена", e)
                }
                jobFinished(params, false)
            }
        }
        return true
    }

    /** Истина, если нужен повтор: прогона ещё нет на сервере или часть кадров не легла. */
    private fun preload(): Boolean {
        val context = applicationContext
        val settings = AppSettings(PreferencesSettingsStorage(context))
        val now = Instant.now()
        if (!settings.mapMorning.value || !MapPreload.wanted(settings.mapShownAt(), now)) return false
        val frames = modelFrames("PogodaApp/${AppVersion.read(context).name}", mapModelRoot(context)) { Log.w(TAG, it) }
        val run = MapPreload.runAt(now)
        if (!frames.published(run, MapPreload.lastLead(run, now), now)) {
            Log.w(TAG, "Прогон $run ещё не выложен")
            return true
        }
        val result = MapPreload.run(MapPreload.tasks(now), stop = { stopped }, log = { Log.w(TAG, it) }) { task ->
            frames.preload(task, now)
        }
        Log.w(TAG, "Подгрузка карты (прогон $run): ${result.done} кадров, не удалось ${result.failed}")
        return result.failed > 0
    }

    /** Система прервала задачу (пропал Wi-Fi, экономия батареи): кадры, что уже легли на диск, остаются, остальное позже. */
    override fun onStopJob(params: JobParameters): Boolean {
        stopped = true
        return false
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "PogodaMapPreload"
    }
}
