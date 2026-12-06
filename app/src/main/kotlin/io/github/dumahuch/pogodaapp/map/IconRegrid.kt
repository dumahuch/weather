package io.github.dumahuch.pogodaapp.map

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.time.Instant
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Перевод поля ICON-D2 с родной треугольной сетки (около 2,2 км между центрами ячеек) на правильную сетку
 * широта-долгота с шагом [STEP] над [MapArea.Overlay] с запасом [MARGIN] узлов для сглаживания. Правильной сетки DWD
 * с 03.12.2026 не выкладывает. Каждый узел берёт значение ближайшей ячейки (по широте и по долготе, умноженной на
 * косинус широты); узел дальше [MAX_DISTANCE] от любой ячейки (вне области модели) пуст. Ближайшая ячейка, а не
 * среднее соседних: узлы гуще ячеек, поле выходит то же, а памяти нужен один номер ячейки на узел (1,7 МБ);
 * сглаживают картинки дальше (облака, дождь, температура).
 */
class IconRegrid(val grid: String, private val nearest: IntArray) {
    init {
        require(nearest.size == COLUMNS * ROWS) { "размер таблицы ${nearest.size}" }
    }

    fun apply(field: NativeField): LatLonGrid {
        if (field.grid != grid) throw MapDataException("сетка поля ${field.grid}, а таблица для $grid")
        val source = field.values
        val values = FloatArray(nearest.size) { n ->
            val cell = nearest[n]
            if (cell < 0 || cell >= source.size) Float.NaN else source[cell]
        }
        return LatLonGrid(COLUMNS, ROWS, WEST, SOUTH, STEP, STEP, values, field.validEnd)
    }

    /** Таблица для записи на диск: число узлов и номера ячеек. */
    fun toBytes(): ByteArray {
        val buffer = ByteBuffer.allocate(4 + 4 * nearest.size)
        buffer.putInt(nearest.size)
        nearest.forEach { buffer.putInt(it) }
        return buffer.array()
    }

    companion object {
        /** Шаг узлов, как у прежней правильной сетки ICON-D2 (около 2,2 км по широте). */
        const val STEP = 0.02

        /** Запас узлов вокруг [MapArea.Overlay]: кубическому сглаживанию нужны соседи. */
        private const val MARGIN = 3

        /** Дальше этого (в градусах широты) ближайшей ячейки нет: узел вне области модели. */
        const val MAX_DISTANCE = 0.03

        /** Сторона корзины поиска; ближайшая ячейка всегда ближе (центры ячеек в 0,02° друг от друга). */
        private const val BUCKET = 0.04

        val WEST = MapArea.Overlay.west - MARGIN * STEP
        val SOUTH = MapArea.Overlay.south - MARGIN * STEP
        val COLUMNS = ((MapArea.Overlay.east - MapArea.Overlay.west) / STEP).roundToInt() + 1 + 2 * MARGIN
        val ROWS = ((MapArea.Overlay.north - MapArea.Overlay.south) / STEP).roundToInt() + 1 + 2 * MARGIN

        /** Таблица по координатам центров ячеек (поля CLAT и CLON, в градусах). */
        fun build(latitudes: NativeField, longitudes: NativeField): IconRegrid {
            if (latitudes.grid != longitudes.grid || latitudes.values.size != longitudes.values.size) {
                throw MapDataException("широты и долготы ячеек с разных сеток")
            }
            val lat = latitudes.values
            val lon = longitudes.values
            val bucketWest = WEST - BUCKET
            val bucketSouth = SOUTH - BUCKET
            val bucketColumns = ((COLUMNS - 1) * STEP / BUCKET).toInt() + 3
            val bucketRows = ((ROWS - 1) * STEP / BUCKET).toInt() + 3
            fun bucketOf(la: Float, lo: Float): Int {
                if (la.isNaN() || lo.isNaN()) return -1
                val bx = floor((lo - bucketWest) / BUCKET).toInt()
                val by = floor((la - bucketSouth) / BUCKET).toInt()
                return if (bx in 0 until bucketColumns && by in 0 until bucketRows) by * bucketColumns + bx else -1
            }
            // Ячейки по корзинам (сортировка подсчётом): ячейки корзины b лежат в cells[first[b] until first[b + 1]].
            val first = IntArray(bucketColumns * bucketRows + 1)
            val bucket = IntArray(lat.size) { bucketOf(lat[it], lon[it]) }
            bucket.forEach { if (it >= 0) first[it + 1]++ }
            for (b in 1 until first.size) first[b] += first[b - 1]
            val cells = IntArray(first.last())
            val fill = first.copyOf()
            bucket.forEachIndexed { cell, b -> if (b >= 0) cells[fill[b]++] = cell }

            val nearest = IntArray(COLUMNS * ROWS)
            val limit = MAX_DISTANCE * MAX_DISTANCE
            for (row in 0 until ROWS) {
                val la = SOUTH + row * STEP
                val shrink = cos(Math.toRadians(la))
                val by = floor((la - bucketSouth) / BUCKET).toInt()
                for (column in 0 until COLUMNS) {
                    val lo = WEST + column * STEP
                    val bx = floor((lo - bucketWest) / BUCKET).toInt()
                    var best = -1
                    var bestDistance = limit
                    for (y in maxOf(by - 1, 0)..minOf(by + 1, bucketRows - 1)) {
                        for (x in maxOf(bx - 1, 0)..minOf(bx + 1, bucketColumns - 1)) {
                            val b = y * bucketColumns + x
                            for (k in first[b] until first[b + 1]) {
                                val cell = cells[k]
                                val dx = (lon[cell] - lo) * shrink
                                val dy = lat[cell] - la
                                val distance = dx * dx + dy * dy
                                if (distance < bestDistance) {
                                    bestDistance = distance
                                    best = cell
                                }
                            }
                        }
                    }
                    nearest[row * COLUMNS + column] = best
                }
            }
            return IconRegrid(latitudes.grid, nearest)
        }

        /** Таблица из [toBytes]; null, если данные не того размера. */
        fun fromBytes(grid: String, bytes: ByteArray): IconRegrid? {
            if (bytes.size != 4 + 4 * COLUMNS * ROWS) return null
            val buffer = ByteBuffer.wrap(bytes)
            if (buffer.getInt() != COLUMNS * ROWS) return null
            return IconRegrid(grid, IntArray(COLUMNS * ROWS) { buffer.getInt() })
        }
    }
}

/**
 * Откуда берётся [IconRegrid] для поля: из памяти, с диска ([folder], файл на сетку) или заново по координатам
 * ячеек [coordinates] (поля CLAT и CLON того же прогона, по 0,6 МБ). Сетка ICON-D2 меняется редко (номер и UUID в
 * каждом файле), поэтому координаты качаются один раз; другая сетка в поле значит новую таблицу. Сбой диска это
 * просто «таблицы нет».
 */
class IconGrids(
    private val folder: File?,
    private val coordinates: (run: Instant) -> Pair<NativeField, NativeField>,
) {
    @Volatile
    private var current: IconRegrid? = null

    fun toLatLon(field: NativeField, run: Instant): LatLonGrid = forGrid(field.grid, run).apply(field)

    @Synchronized
    private fun forGrid(grid: String, run: Instant): IconRegrid {
        current?.let { if (it.grid == grid) return it }
        val stored = read(grid)
        if (stored != null) {
            current = stored
            return stored
        }
        val (lat, lon) = coordinates(run)
        if (lat.grid != grid) throw MapDataException("координаты сетки ${lat.grid}, а поле на сетке $grid")
        val built = IconRegrid.build(lat, lon)
        write(built)
        current = built
        return built
    }

    private fun file(grid: String): File? = folder?.let { File(it, "$FORMAT-$grid.idx") }

    private fun read(grid: String): IconRegrid? = try {
        file(grid)?.takeIf { it.isFile }?.let { IconRegrid.fromBytes(grid, it.readBytes()) }
    } catch (_: IOException) {
        null
    }

    private fun write(table: IconRegrid) {
        val target = file(table.grid) ?: return
        try {
            target.parentFile?.mkdirs()
            target.parentFile?.listFiles()?.forEach { if (it != target) it.delete() }
            val tmp = File(target.parentFile, target.name + ".tmp")
            tmp.writeBytes(table.toBytes())
            if (!tmp.renameTo(target)) tmp.delete()
        } catch (_: IOException) {
            // Диск полон или недоступен: таблицу посчитают в следующий раз.
        }
    }

    private companion object {
        /** Меняется вместе с [IconRegrid.STEP], областью или способом выбора ячейки: старые таблицы стираются. */
        const val FORMAT = "v1"
    }
}
