package io.github.dumahuch.pogodaapp.map

import java.time.Duration
import java.time.Instant
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.Semaphore
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Списки файлов в папках прогонов на opendata.dwd.de. Список держится [LIFE]; несколько загрузок, начатых вместе,
 * спрашивают его один раз. Общий для облаков и осадков. У каждой папки свой замок: медленный ответ одной папки не
 * держит остальные (до 0.8.150 замок был один на всех, и шесть загрузчиков карты ждали друг друга).
 *
 * Неудачу (DWD ответил 404, пока перезаписывает папку нового прогона, или оборвалась связь) список помнит
 * [FAIL_LIFE] по часам [clock] и всё это время сразу отвечает той же ошибкой: десятки кадров не просят одну и ту же
 * пропавшую папку. Срок неудачи идёт по настоящим часам, а не по `now` вызывающего: у открытой карты `now` может не
 * меняться часами, и ошибка не должна застрять навсегда.
 */
class FolderListings(
    private val clock: () -> Instant = Instant::now,
    private val text: (url: String) -> String,
) {
    private class Listing(val fetched: Instant, val body: String)

    private class Failure(val at: Instant, val error: Exception)

    private val listings = HashMap<String, Listing>()
    private val failures = HashMap<String, Failure>()
    private val locks = HashMap<String, Any>()

    fun get(folder: String, now: Instant): String {
        val lock = synchronized(locks) { locks.getOrPut(folder) { Any() } }
        synchronized(lock) {
            val cached = synchronized(listings) { listings[folder] }
            if (cached != null && Duration.between(cached.fetched, now) < LIFE && !cached.fetched.isAfter(now)) return cached.body
            val failed = synchronized(failures) { failures[folder] }
            val at = clock()
            if (failed != null && Duration.between(failed.at, at) < FAIL_LIFE && !failed.at.isAfter(at)) throw failed.error
            val body = try {
                text(folder)
            } catch (e: Exception) {
                synchronized(failures) { failures[folder] = Failure(at, e) }
                throw e
            }
            synchronized(failures) { failures.remove(folder) }
            synchronized(listings) { listings[folder] = Listing(now, body) }
            return body
        }
    }

    private companion object {
        val LIFE: Duration = Duration.ofMinutes(10)
        val FAIL_LIFE: Duration = Duration.ofSeconds(60)
    }
}

/**
 * Прогоны из [candidates] (от лучшего к худшему), у которых по спискам папок есть нужное ([listed]). Ошибка списка
 * одной папки не обрывает перебор: берётся следующий прогон (03.12.2026 папка свежего прогона ICON-D2 отвечала 404,
 * пока DWD её перезаписывал, и весь кадр пропадал, хотя прошлый прогон лежал рядом). Не нашлось ни одного: если все
 * списки прочитаны, пусто (такого часа нигде нет); если хоть один не прочитан, первая ошибка (ответ неизвестен, кадр
 * повторят позже, а пока покажут с диска).
 */
internal fun <T> listedOnly(candidates: Sequence<T>, listed: (T) -> Boolean): Sequence<T> = sequence {
    var found = false
    var error: Exception? = null
    for (candidate in candidates) {
        val ok = try {
            listed(candidate)
        } catch (e: Exception) {
            if (error == null) error = e
            false
        }
        if (ok) {
            found = true
            yield(candidate)
        }
    }
    val failure = error
    if (!found && failure != null) throw failure
}

/**
 * Осадки ICON-D2 (`TOT_PREC`): накопление с начала прогона в мм, по файлу на каждые 15 минут прогноза
 * (`PT003H15M.grib2`, одно поле, конец интервала накопления в разделе 4; проверено 06.12.2026).
 */
object IconD2Rain {
    /** Шаг файлов и шаг кадров дождя модели на шкале. */
    val Step: Duration = Duration.ofMinutes(15)

    /** Во сколько раз сумма за 15 минут меньше силы дождя в мм/ч. */
    private const val PER_HOUR = 4.0

    fun folder(run: Instant): String = IconD2Files.runFolder(run, IconD2Files.RAIN)

    /** Файл с накоплением на момент [time]. */
    fun fileName(run: Instant, time: Instant): String = IconD2Files.stepName(Duration.between(run, time).toMinutes())

    /** Сила дождя (мм/ч) за 15 минут между накоплениями [before] и [after] (мм). */
    fun rate(before: Double, after: Double): Double = ((after - before) * PER_HOUR).coerceAtLeast(0.0)
}

/**
 * Мелкие пятна дождя модели. Пятно в один или два узла сетки (около 2 км) модель по-настоящему не разрешает, а на
 * картинке оно выходит квадратиком в 3–4 пикселя (одиночный узел 3 × 4, два узла 4 × 4 при ширине 1200; измерено
 * 12.11.2026), который при приближении карты виден жёстким пятнышком. Такие пятна убираются целиком.
 */
internal object RainSpots {
    /** Пятна меньше этого числа узлов не показываются. */
    const val MIN_NODES = 3

    /**
     * Обнуляет в [rate] (мм/ч, [columns] × [rows] узлов) пятна дождя, видимые на карте (от [RainPalette.LEVEL_LOW]),
     * меньше [MIN_NODES] узлов; узлы пятна соседи по стороне или по углу.
     */
    fun dropSmall(rate: FloatArray, columns: Int, rows: Int) {
        val wet = RainPalette.LEVEL_LOW.toFloat()
        val seen = BooleanArray(rate.size)
        val stack = IntArray(rate.size)
        val spot = IntArray(MIN_NODES)
        for (startNode in rate.indices) {
            if (seen[startNode] || rate[startNode] < wet) continue
            seen[startNode] = true
            var top = 0
            stack[top++] = startNode
            var size = 0
            while (top > 0) {
                val node = stack[--top]
                if (size < MIN_NODES) spot[size] = node
                size++
                val x = node % columns
                val y = node / columns
                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny < 0 || ny >= rows) continue
                    for (dx in -1..1) {
                        val nx = x + dx
                        if (nx < 0 || nx >= columns) continue
                        val next = ny * columns + nx
                        if (!seen[next] && rate[next] >= wet) {
                            seen[next] = true
                            stack[top++] = next
                        }
                    }
                }
            }
            if (size < MIN_NODES) for (k in 0 until size) rate[spot[k]] = 0f
        }
    }
}

/**
 * Дождь модели ICON-D2 на 15-минутный кадр: сила дождя за 15 минут, которые кончаются в [load]`(time)`, как разность
 * двух накоплений, в уровнях [RainPalette.levelOf] на картинку [width] × [height] по области [MapArea.Overlay].
 * Между узлами сетки (около 2 км) сила дождя сглаживается кубически (Катмулл — Ром): значения в узлах те же, что у
 * модели, а пятна мягкие, без квадратов. Картинка шириной как у радара ([MapArea.RAIN_WIDTH]), полтора пикселя на клетку.
 * Пятна дождя в один-два узла не показываются ([RainSpots]): на картинке они выходят квадратиками в 3–4 пикселя.
 * Нужный прогон выбирается так же, как для облаков ([IconD2Files.candidates]); есть ли файлы, показывает список папки.
 * Нет ни в одном прогоне: null (тогда дождь берётся из ICON-EU).
 *
 * Скачанные файлы держатся разобранными в небольшом запасе ([FILE_CACHE]), только вырезка сетки под область карты:
 * соседние кадры делят файл. Одновременно скачивается и разбирается не больше [PARALLEL] файлов, чтобы не занять
 * слишком много памяти (файл около 0,3 МБ, разобранный на родной сетке 2,2 МБ, на сетке карты 1,7 МБ).
 */
class ModelRainLoader(
    private val listings: FolderListings,
    private val bytes: (url: String) -> ByteArray,
    private val decode: (file: ByteArray, run: Instant) -> LatLonGrid,
    private val width: Int = MapArea.RAIN_WIDTH,
    private val height: Int = MapArea.heightFor(MapArea.RAIN_WIDTH),
) {
    /** Вырезка сетки: столбцы и строки узлов, которые нужны картинке, и где пиксели картинки лежат между ними. */
    private class Window(val key: String, val columns: Int, val rows: Int, val firstColumn: Int, val firstRow: Int, val gx: DoubleArray, val gy: DoubleArray)

    /** Накопление из файла: на каждый узел вырезки в 1/[UNITS] мм, [GAP] где у модели пропуск. */
    private class FileData(val window: Window, val values: CharArray)

    private val files = object : LinkedHashMap<String, FutureTask<FileData>>(FILE_CACHE * 2, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FutureTask<FileData>>?): Boolean = size > FILE_CACHE
    }

    private val slots = Semaphore(PARALLEL)

    @Volatile
    private var window: Window? = null

    /** Кадр дождя модели: прогон, из которого он посчитан, и уровни [RainPalette.levelOf] на пиксели картинки. */
    class Frame(val run: Instant, val levels: ByteArray)

    /** Откуда берётся кадр на [time]: прогон, его папка и имена двух файлов с накоплениями (на начало и на конец). */
    private class Source(val run: Instant, val folder: String, val before: String, val after: String)

    /** Подходящие прогоны по порядку, у которых в списке папки есть оба нужных файла ([listedOnly]). */
    private fun sources(time: Instant, now: Instant): Sequence<Source> {
        val start = time.minus(IconD2Rain.Step)
        val possible = IconD2Files.candidates(MapTimeline.floorTo(start, Duration.ofHours(1)), now).asSequence().mapNotNull { frame ->
            val run = frame.run
            if (start.isBefore(run) || Duration.between(run, time) > MaxLead) return@mapNotNull null
            Source(run, IconD2Rain.folder(run), IconD2Rain.fileName(run, start), IconD2Rain.fileName(run, time))
        }
        return listedOnly(possible) { source ->
            val listing = listings.get(source.folder, now)
            IconD2Files.listed(listing, source.before) && IconD2Files.listed(listing, source.after)
        }
    }

    /**
     * Прогон, из которого сейчас берётся кадр на [time] (по спискам папок, без скачивания файлов); null, если ICON-D2
     * на это время нет. Кадр одного прогона не меняется, поэтому по прогону его можно хранить на диске.
     */
    fun runFor(time: Instant, now: Instant): Instant? = sources(time, now).firstOrNull()?.run

    fun load(time: Instant, now: Instant): Frame? {
        val start = time.minus(IconD2Rain.Step)
        for (source in sources(time, now)) {
            val first = file(source.run, source.folder, source.before, start)
            val second = file(source.run, source.folder, source.after, time)
            if (first.window !== second.window) continue
            return Frame(source.run, levels(first.window, first.values, second.values))
        }
        return null
    }

    /** Сила дождя в узлах вырезки, сглаженная на пиксели картинки, в уровнях палитры. */
    private fun levels(window: Window, before: CharArray, after: CharArray): ByteArray {
        val rate = FloatArray(before.size) { i ->
            val a = before[i].code
            val b = after[i].code
            if (a == GAP || b == GAP || b <= a) 0f else IconD2Rain.rate(a / UNITS, b / UNITS).toFloat()
        }
        RainSpots.dropSmall(rate, window.columns, window.rows)
        // Сначала вдоль строк сетки на столбцы картинки, потом вдоль столбцов на строки картинки.
        val across = FloatArray(window.rows * width)
        for (row in 0 until window.rows) {
            val base = row * window.columns
            for (x in 0 until width) {
                val gx = window.gx[x]
                across[row * width + x] = if (gx < 0) 0f else cubic(gx, window.columns) { rate[base + it] }
            }
        }
        val out = ByteArray(width * height)
        for (y in 0 until height) {
            val gy = window.gy[y]
            if (gy < 0) continue
            for (x in 0 until width) {
                if (window.gx[x] < 0) continue
                val mm = cubic(gy, window.rows) { across[it * width + x] }
                out[y * width + x] = RainPalette.levelOf(mm.toDouble()).toByte()
            }
        }
        return out
    }

    /** Значение в дробной точке [at] ряда из [size] узлов [value] по Катмуллу — Рому; не меньше 0 (без отрицательного дождя). */
    private inline fun cubic(at: Double, size: Int, value: (Int) -> Float): Float {
        val i = floor(at).toInt()
        val t = (at - i).toFloat()
        val last = size - 1
        val p0 = value((i - 1).coerceIn(0, last))
        val p1 = value(i.coerceIn(0, last))
        val p2 = value((i + 1).coerceIn(0, last))
        val p3 = value((i + 2).coerceIn(0, last))
        val result = p1 + 0.5f * t * (p2 - p0 + t * (2f * p0 - 5f * p1 + 4f * p2 - p3 + t * (3f * (p1 - p2) + p3 - p0)))
        return if (result > 0f) result else 0f
    }

    /** Файл из запаса или скачанный; второй спрос того же файла ждёт ту же загрузку. Неудача из запаса убирается. */
    private fun file(run: Instant, folder: String, name: String, time: Instant): FileData {
        val url = folder + name
        var mine = false
        val task = synchronized(files) {
            files[url] ?: FutureTask { download(url, run, time) }.also {
                files[url] = it
                mine = true
            }
        }
        if (mine) task.run()
        return try {
            task.get()
        } catch (e: ExecutionException) {
            synchronized(files) { if (files[url] === task) files.remove(url) }
            throw (e.cause as? Exception) ?: e
        }
    }

    /** Накопление на момент [time] из файла прогона [run]; время в файле обязано совпасть. */
    private fun download(url: String, run: Instant, time: Instant): FileData {
        slots.acquire()
        try {
            val grid = decode(bytes(url), run)
            val end = grid.validEnd ?: throw MapDataException("GRIB2: у осадков нет времени накопления")
            if (end != time) throw MapDataException("GRIB2: в файле осадков накопление на $end, а нужно на $time")
            val window = windowFor(grid)
            return FileData(window, cut(grid, window))
        } finally {
            slots.release()
        }
    }

    /** Узлы вырезки в 1/[UNITS] мм. */
    private fun cut(grid: LatLonGrid, window: Window): CharArray = CharArray(window.columns * window.rows) { n ->
        val value = grid.at(window.firstColumn + n % window.columns, window.firstRow + n / window.columns)
        if (value.isNaN()) GAP.toChar() else (value * UNITS).roundToInt().coerceIn(0, GAP - 1).toChar()
    }

    /** Вырезка под картинку (с запасом в два узла для сглаживания); строится один раз на вид сетки. */
    private fun windowFor(grid: LatLonGrid): Window {
        val key = "${grid.columns} ${grid.rows} ${grid.west} ${grid.south} ${grid.stepLon} ${grid.stepLat}"
        window?.let { if (it.key == key) return it }
        val box = MapArea.Overlay
        val top = Mercator.y(box.north)
        val bottom = Mercator.y(box.south)
        val columnAt = DoubleArray(width) { x -> (box.west + (box.east - box.west) * (x + 0.5) / width - grid.west) / grid.stepLon }
        val rowAt = DoubleArray(height) { y -> (Mercator.lat(top + (bottom - top) * (y + 0.5) / height) - grid.south) / grid.stepLat }
        fun inside(at: Double, size: Int) = at >= 0 && at <= size - 1
        val firstColumn = (floor(columnAt.filter { inside(it, grid.columns) }.minOrNull() ?: 0.0).toInt() - MARGIN).coerceAtLeast(0)
        val lastColumn = (ceil(columnAt.filter { inside(it, grid.columns) }.maxOrNull() ?: 0.0).toInt() + MARGIN).coerceAtMost(grid.columns - 1)
        val firstRow = (floor(rowAt.filter { inside(it, grid.rows) }.minOrNull() ?: 0.0).toInt() - MARGIN).coerceAtLeast(0)
        val lastRow = (ceil(rowAt.filter { inside(it, grid.rows) }.maxOrNull() ?: 0.0).toInt() + MARGIN).coerceAtMost(grid.rows - 1)
        val built = Window(
            key = key,
            columns = lastColumn - firstColumn + 1,
            rows = lastRow - firstRow + 1,
            firstColumn = firstColumn,
            firstRow = firstRow,
            gx = DoubleArray(width) { x -> if (inside(columnAt[x], grid.columns)) columnAt[x] - firstColumn else -1.0 },
            gy = DoubleArray(height) { y -> if (inside(rowAt[y], grid.rows)) rowAt[y] - firstRow else -1.0 },
        )
        window = built
        return built
    }

    private companion object {
        /** Накопление хранится в 1/128 мм (до 512 мм): шаг 0,03 мм/ч у силы дождя, ниже порога 0,1. */
        const val UNITS = 128.0
        const val GAP = 0xFFFF
        const val FILE_CACHE = 4
        const val PARALLEL = 2

        /** Запас узлов вокруг картинки: кубическому сглаживанию нужны соседи с обеих сторон. */
        const val MARGIN = 2

        val MaxLead: Duration = Duration.ofHours(IconD2Files.MAX_LEAD.toLong())
    }
}
