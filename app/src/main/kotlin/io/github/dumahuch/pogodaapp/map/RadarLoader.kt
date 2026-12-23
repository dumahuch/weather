package io.github.dumahuch.pogodaapp.map

import java.io.EOFException
import java.io.InputStream
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

/**
 * Снимки радара файлами с открытого сервера DWD (`weather/radar/composite/rv`, замер 23.12.2026): каждые 5 минут выходит
 * архив tar, в нём снимок этого времени и прогноз на 2 часа через 5 минут, 25 файлов HDF5, всего 1,6–4,5 МБ. Последний
 * архив скачивается один раз и отдаёт кадры по мере прихода, первый примерно через секунду; из архива прошедшего
 * времени читается только первый файл (60–190 КБ), дальше соединение закрывается.
 *
 * [open] открывает адрес и отдаёт поток; [background] выполняет скачивание последнего архива на своём потоке.
 */
internal class RadarLoader(
    private val clock: () -> Instant = Instant::now,
    private val background: (() -> Unit) -> Unit = { work -> thread(name = "map-radar") { work() } },
    private val open: (url: String, consume: (InputStream) -> Unit) -> Unit,
) {
    /** Последний архив: кадры приходят по одному, ждущие просыпаются на каждом. */
    private inner class Latest(val started: Instant, val whole: Boolean, val until: Instant) {
        private val lock = ReentrantLock()
        private val arrived = lock.newCondition()
        private val frames = HashMap<Instant, ByteArray>()
        private var run: Instant? = null
        private var done = false
        private var error: Exception? = null

        fun download() {
            var failure: Exception? = null
            try {
                open(LATEST) { stream ->
                    while (true) {
                        val entry = nextFrame(stream) ?: break
                        lock.withLock {
                            if (run == null) run = entry.run
                            frames[entry.time] = entry.bytes
                            arrived.signalAll()
                        }
                        if (!whole && !entry.time.isBefore(until)) break
                    }
                }
            } catch (e: Exception) {
                failure = e
            }
            lock.withLock {
                error = failure
                done = true
                arrived.signalAll()
            }
        }

        /** Подходит ли архив для [time] сейчас: не устарел, не оборвался и дойдёт до этого времени. */
        fun serves(time: Instant, whole: Boolean, now: Instant): Boolean = lock.withLock {
            if (!this.whole && (whole || time.isAfter(until))) return false
            val first = run
            when {
                error != null -> Duration.between(started, now) < if (frames.containsKey(time)) Every else AfterError
                first == null -> true
                else -> now.isBefore(first.plus(Every).plus(Published)) || Duration.between(started, now) < Recheck
            }
        }

        /** Кадр на [time]; null, если архив начинается позже или кончается раньше. Ждёт, пока кадр придёт. */
        fun frame(time: Instant): ByteArray? = lock.withLock {
            var left = TimeUnit.SECONDS.toNanos(WAIT_S)
            while (!frames.containsKey(time) && !done && run?.isAfter(time) != true) {
                if (left <= 0) throw MapDataException("радар: архив идёт слишком долго")
                left = arrived.awaitNanos(left)
            }
            val frame = frames[time]
            val failure = error
            if (frame == null && failure != null) throw failure
            frame
        }
    }

    private val lock = Any()
    private var latest: Latest? = null

    /**
     * Файл снимка на [time]; null, если его в архивах нет. С [whole] ложь (сеть с оплатой за трафик, качать только
     * показанный кадр) берётся снимок не дальше [Near] вперёд: ради одного далёкого пришлось бы скачать полархива.
     */
    fun load(time: Instant, whole: Boolean): ByteArray? {
        val now = clock()
        if (!time.isAfter(now.minus(Settled))) return single(time)
        if (!whole && time.isAfter(now.plus(Near))) return null
        var fresh: Latest? = null
        val archive = synchronized(lock) {
            latest?.takeIf { it.serves(time, whole, now) } ?: Latest(now, whole, time).also {
                latest = it
                fresh = it
            }
        }
        fresh?.let { background(it::download) }
        return archive.frame(time) ?: if (time.isAfter(now)) null else single(time)
    }

    /** Первый файл архива на [time]: снимок этого времени. */
    private fun single(time: Instant): ByteArray? {
        var found: ByteArray? = null
        open(FOLDER + "composite_rv_" + Stamp.format(time) + ".tar") { stream ->
            found = nextFrame(stream)?.takeIf { it.time == time }?.bytes
        }
        return found
    }

    private class Entry(val run: Instant, val time: Instant, val bytes: ByteArray)

    /** Следующий снимок архива; null в конце. Имя файла: `composite_rv_20261223_0050_005-hd5` (начало и минуты вперёд). */
    private fun nextFrame(stream: InputStream): Entry? {
        while (true) {
            val header = ByteArray(BLOCK)
            if (!fill(stream, header) || header.all { it.toInt() == 0 }) return null
            val name = String(header, 0, NAME_BYTES, Charsets.ISO_8859_1).substringBefore('\u0000')
            val size = String(header, SIZE_AT, SIZE_BYTES, Charsets.ISO_8859_1).trim('\u0000', ' ').toIntOrNull(8)
            if (size == null || size !in 0..MAX_FRAME) throw MapDataException("радар: размер файла в архиве")
            val body = ByteArray(size)
            if (!fill(stream, body)) throw EOFException("архив радара оборвался")
            fill(stream, ByteArray((BLOCK - size % BLOCK) % BLOCK))
            val match = NamePattern.find(name) ?: continue
            val run = LocalDateTime.parse(match.groupValues[1], StampPattern).toInstant(ZoneOffset.UTC)
            return Entry(run, run.plus(Duration.ofMinutes(match.groupValues[2].toLong())), body)
        }
    }

    /** Заполняет [target]; ложь, если поток кончился раньше первого байта, обрыв посередине это ошибка. */
    private fun fill(stream: InputStream, target: ByteArray): Boolean {
        var done = 0
        while (done < target.size) {
            val count = stream.read(target, done, target.size - done)
            if (count < 0) {
                if (done == 0) return false
                throw EOFException("архив радара оборвался")
            }
            done += count
        }
        return true
    }

    companion object {
        const val FOLDER = "https://opendata.dwd.de/weather/radar/composite/rv/"
        const val LATEST = FOLDER + "composite_rv_LATEST.tar"

        /** Архив выходит каждые 5 минут, ложится на сервер через 3–4 минуты после своего времени. */
        private val Every: Duration = Duration.ofMinutes(5)
        private val Published: Duration = Duration.ofMinutes(4)

        /** Старше этого архив своего времени точно лежит на сервере. */
        private val Settled: Duration = Duration.ofMinutes(10)
        private val Near: Duration = Duration.ofMinutes(10)

        /** Новый архив опаздывает: не спрашивать его чаще. */
        private val Recheck: Duration = Duration.ofSeconds(60)

        /** После обрыва связи столько не пробовать снова: десятки кадров не просят один и тот же архив. */
        private val AfterError: Duration = Duration.ofSeconds(10)

        private const val WAIT_S = 60L
        private const val BLOCK = 512
        private const val NAME_BYTES = 100
        private const val SIZE_AT = 124
        private const val SIZE_BYTES = 12
        private const val MAX_FRAME = 2 * 1024 * 1024
        private val NamePattern = Regex("""_rv_(\d{8}_\d{4})_(\d{3})-hd5$""")
        private val StampPattern: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmm")
        private val Stamp: DateTimeFormatter = StampPattern.withZone(ZoneOffset.UTC)
    }
}
