package io.github.dumahuch.pogodaapp.ui.sky

import android.app.ActivityManager
import android.app.ApplicationStartInfo
import android.content.Context

/**
 * Сколько телефон запускал приложение от нажатия до первого кадра, по записям самой системы ([ApplicationStartInfo], Android 15
 * и новее). Так видно скорость настоящей выпущенной версии на настоящем телефоне: отладочная сборка в разы медленнее, и по
 * стенду о ней судить нельзя. Считаются только холодные запуски (процесса не было): тёплые почти мгновенные.
 */
internal object StartTimes {
    private const val MAX_RECORDS = 50
    private const val NANOS_PER_MILLI = 1_000_000L

    /** Миллисекунды холодных запусков, от нового к старому. */
    fun cold(context: Context): List<Long> =
        context.getSystemService(ActivityManager::class.java)
            .getHistoricalProcessStartReasons(MAX_RECORDS)
            .filter { it.startType == ApplicationStartInfo.START_TYPE_COLD }
            .mapNotNull { millis(it.startupTimestamps) }

    /** От нажатия до первого кадра; null, если кадра не было (процесс подняла фоновая задача или виджет). */
    internal fun millis(timestamps: Map<Int, Long>): Long? {
        val launch = timestamps[ApplicationStartInfo.START_TIMESTAMP_LAUNCH] ?: return null
        val frame = timestamps[ApplicationStartInfo.START_TIMESTAMP_FIRST_FRAME] ?: return null
        return ((frame - launch) / NANOS_PER_MILLI).takeIf { it > 0 }
    }

    /** Середина: одиночный долгий запуск (после обновления система собирает код заново) её не портит. */
    internal fun median(millis: List<Long>): Long = millis.sorted()[millis.size / 2]
}
