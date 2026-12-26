package io.github.dumahuch.pogodaapp.crash

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import io.github.dumahuch.pogodaapp.AppVersion
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * Падения приложения: стек ошибки в нашем коде записывает сам ([record], Android его приложению не отдаёт), причины закрытия
 * берёт у системы ([ApplicationExitInfo]: там видны и падения машинного кода, и зависания). Ничего никуда не отправляет:
 * при следующем запуске приложение показывает готовый отчёт ([pending]), а отправляет его человек.
 */
class CrashKeeper(private val context: Context) {
    private val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val folder = File(context.filesDir, FOLDER)
    private val stackFile = File(folder, "java.txt")

    /** Ставится при старте процесса, до всего остального: падение фоновой задачи тоже записывается. */
    fun install() {
        // Падения до этой версии не показываются: их причины давно известны или уже не найти.
        if (!preferences.contains(SEEN)) preferences.edit().putLong(SEEN, System.currentTimeMillis()).apply()
        val system = Thread.getDefaultUncaughtExceptionHandler()
        if (system is Recorder) return
        Thread.setDefaultUncaughtExceptionHandler(Recorder(system))
    }

    /** Записывает стек и передаёт ошибку дальше: закрывает приложение и пишет в журнал по-прежнему система. */
    private inner class Recorder(private val system: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, error: Throwable) {
            try {
                record(thread.name, error)
            } catch (_: Throwable) {
                // Память кончилась или диск полон: приложение и так закрывается, второй сбой здесь скрыл бы первый.
            } finally {
                system?.uncaughtException(thread, error)
            }
        }
    }

    internal fun record(thread: String, error: Throwable) {
        folder.mkdirs()
        stackFile.writeText("${System.currentTimeMillis()}\nthread $thread\n${Log.getStackTraceString(error).ifEmpty { error.toString() }.take(MAX_STACK_CHARS)}")
    }

    /** Отчёт о падениях, о которых ещё не спрашивали; null, если их не было. Читает файлы: не с главного потока. */
    fun pending(): PendingCrash? {
        val seen = Instant.ofEpochMilli(preferences.getLong(SEEN, 0L))
        val written = readStack()?.takeIf { it.at.isAfter(seen) }
        val fromSystem = exits().filter { it.at.isAfter(seen) }
        val crashes = join(fromSystem, written)
        val last = crashes.firstOrNull() ?: return null
        val version = AppVersion.read(context)
        val device = ReportDevice(
            app = "${version.name} (${version.code})",
            android = "${Build.VERSION.RELEASE} (${Build.DISPLAY})",
            phone = "${Build.MANUFACTURER} ${Build.MODEL}",
            language = context.resources.configuration.locales[0].toLanguageTag(),
        )
        return PendingCrash(last.at, CrashReport.text(device, crashes, ZoneId.systemDefault()))
    }

    /** Про эти падения уже спросили (что бы человек ни ответил): больше не показывать. */
    fun forget(crash: PendingCrash) {
        // Система пишет время закрытия чуть позже нашего: запас не даёт тому же падению показаться второй раз.
        preferences.edit().putLong(SEEN, crash.at.plus(SAME_CRASH).toEpochMilli()).apply()
        stackFile.delete()
    }

    private fun exits(): List<Crash> {
        val manager = context.getSystemService(ActivityManager::class.java)
        return manager.getHistoricalProcessExitReasons(null, 0, MAX_EXITS).mapNotNull { info ->
            val onScreen = info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
            val at = Instant.ofEpochMilli(info.timestamp)
            when (info.reason) {
                ApplicationExitInfo.REASON_CRASH -> Crash(at, CrashKind.Java, onScreen, info.description.orEmpty())
                ApplicationExitInfo.REASON_CRASH_NATIVE -> Crash(at, CrashKind.Native, onScreen, nativeDetails(info))
                // Зависание в фоне человек не видел, чаще всего это усыпление процесса системой.
                ApplicationExitInfo.REASON_ANR -> if (onScreen) Crash(at, CrashKind.Freeze, true, freezeDetails(info)) else null
                else -> null
            }
        }
    }

    private fun nativeDetails(info: ApplicationExitInfo): String {
        val native = trace(info)?.let(Tombstone::parse) ?: return info.description.orEmpty()
        return CrashReport.nativeText(native)
    }

    private fun freezeDetails(info: ApplicationExitInfo): String {
        val main = trace(info)?.let { CrashReport.mainThreadOf(String(it, Charsets.UTF_8)) }.orEmpty()
        return listOf(info.description.orEmpty(), main).filter { it.isNotEmpty() }.joinToString("\n")
    }

    private fun trace(info: ApplicationExitInfo): ByteArray? = try {
        info.traceInputStream?.use { it.readNBytes(MAX_TRACE_BYTES) }
    } catch (e: IOException) {
        Log.w(TAG, "запись системы о падении не прочитана", e)
        null
    }

    private fun readStack(): Crash? = try {
        parseStack(stackFile.readText())
    } catch (e: IOException) {
        null
    }

    companion object {
        private const val TAG = "PogodaCrash"
        private const val FILE = "crash"
        private const val FOLDER = "crash"
        private const val SEEN = "seen"
        private const val MAX_EXITS = 16
        private const val MAX_TRACE_BYTES = 4 * 1024 * 1024
        private const val MAX_STACK_CHARS = 60_000

        /** Наша запись и запись системы об одном падении расходятся на время закрытия процесса. */
        private val SAME_CRASH = Duration.ofSeconds(30)

        internal fun parseStack(text: String): Crash? {
            val at = text.substringBefore('\n').toLongOrNull() ?: return null
            return Crash(Instant.ofEpochMilli(at), CrashKind.Java, onScreen = false, details = text.substringAfter('\n', ""))
        }

        /**
         * Падения от нового к старому. Стек [written] ложится в запись системы о том же падении; если система его не
         * записала, остаётся сам по себе.
         */
        internal fun join(fromSystem: List<Crash>, written: Crash?): List<Crash> {
            val index = written?.let { own ->
                fromSystem.indexOfFirst { it.kind == CrashKind.Java && Duration.between(own.at, it.at).abs() <= SAME_CRASH }
            } ?: -1
            val joined = when {
                written == null -> fromSystem
                index < 0 -> fromSystem + written
                else -> fromSystem.mapIndexed { i, it -> if (i == index) Crash(it.at, it.kind, it.onScreen, written.details) else it }
            }
            return joined.sortedByDescending { it.at }
        }
    }
}

/** Падение, о котором ещё не спрашивали: когда случилось последнее и готовый текст отчёта. */
class PendingCrash(val at: Instant, val report: String)
