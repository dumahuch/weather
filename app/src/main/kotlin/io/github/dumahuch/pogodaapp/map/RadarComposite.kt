package io.github.dumahuch.pogodaapp.map

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Снимок радара DWD «RV» (сумма осадков за 5 минут на сетке 1100 × 1200 клеток по 1 км, файл HDF5 в разметке ODIM) в
 * картинку карты. Из этих же данных сервер карт DWD рисует свою картинку, но рисует её 2–14 секунд на каждый снимок
 * (замер 23.12.2026), а файл отдаёт сразу. Ступени и цвета те же ([RainPalette]), клетки не сглаживаются (решение Димы):
 * на снимке 21.12.2026 00:55 UTC наша картинка совпала с серверной.
 *
 * Сетка DE1200: полярная стереографическая проекция на эллипсоиде WGS84, истинная широта 60°, средний меридиан 10°
 * (раздел `where` файла); углы сетки проверяются по файлу, другая сетка это [MapDataException].
 */
internal object RadarComposite {
    private const val COLUMNS = 1100
    private const val ROWS = 1200
    private const val CELL_M = 1000.0

    private const val AXIS_A = 6378137.0
    private const val AXIS_B = 6356752.3142451802
    private const val MERIDIAN = 10.0
    private const val TRUE_LATITUDE = 60.0
    private const val SHIFT_X = 543196.83521776402
    private const val SHIFT_Y = 3622588.8619310022

    /** Сумма за 5 минут в силу дождя за час. */
    private const val PER_HOUR = 12.0

    private const val NO_DATA = -1

    private val eccentricity = sqrt(1 - (AXIS_B / AXIS_A).pow(2))

    /** Расстояние от полюса на плоскости проекции для широты [lat]. */
    private fun radius(lat: Double): Double {
        fun t(phi: Double): Double {
            val e = eccentricity * sin(phi)
            return tan(Math.PI / 4 - phi / 2) / ((1 - e) / (1 + e)).pow(eccentricity / 2)
        }
        val origin = Math.toRadians(TRUE_LATITUDE)
        val scale = cos(origin) / sqrt(1 - (eccentricity * sin(origin)).pow(2))
        return AXIS_A * scale * t(Math.toRadians(lat)) / t(origin)
    }

    /** Столбец и строка клетки (дробные, от угла сетки) для точки. */
    internal fun cellOf(lon: Double, lat: Double): Pair<Double, Double> {
        val r = radius(lat)
        val angle = Math.toRadians(lon - MERIDIAN)
        return (r * sin(angle) + SHIFT_X) / CELL_M + 0.5 to (r * cos(angle) - SHIFT_Y) / CELL_M + 0.5
    }

    /** Читается ли файл целиком и та ли в нём сетка; нет: [MapDataException]. */
    fun check(bytes: ByteArray) {
        read(Hdf5(bytes))
    }

    private fun read(file: Hdf5): Hdf5.Table {
        checkGrid(file)
        val table = file.table("dataset1/data1/data")
        if (table.rows != ROWS || table.columns != COLUMNS) throw MapDataException("радар: сетка ${table.columns} × ${table.rows}")
        return table
    }

    /** Цвета картинки ARGB [width] × [height] на область [MapArea.Overlay] из файла [bytes]. */
    fun pixels(bytes: ByteArray, width: Int = MapArea.RAIN_WIDTH, height: Int = MapArea.heightFor(width)): IntArray {
        val file = Hdf5(bytes)
        val table = read(file)
        val what = "dataset1/data1/what"
        val colors = colorTable(file.number(what, "gain"), file.number(what, "offset"))

        val box = MapArea.Overlay
        val sines = DoubleArray(width)
        val cosines = DoubleArray(width)
        for (x in 0 until width) {
            val angle = Math.toRadians(box.west + (box.east - box.west) * (x + 0.5) / width - MERIDIAN)
            sines[x] = sin(angle) / CELL_M
            cosines[x] = cos(angle) / CELL_M
        }
        val top = Mercator.y(box.north)
        val bottom = Mercator.y(box.south)
        val out = IntArray(width * height)
        for (y in 0 until height) {
            val r = radius(Mercator.lat(top + (bottom - top) * (y + 0.5) / height))
            for (x in 0 until width) {
                val column = floor(r * sines[x] + SHIFT_X / CELL_M + 0.5).toInt()
                val row = floor(r * cosines[x] - SHIFT_Y / CELL_M + 0.5).toInt()
                if (column !in 0 until COLUMNS || row !in 0 until ROWS) continue
                val raw = table[row, column]
                if (raw != NO_DATA) out[y * width + x] = colors[raw.toUInt().coerceAtMost(colors.lastIndex.toUInt()).toInt()]
            }
        }
        return out
    }

    /** Цвет каждого значения файла; у последнего цвет самой сильной ступени, она без верхней границы. */
    private fun colorTable(gain: Double, offset: Double): IntArray {
        if (gain !in 1e-5..1.0 || abs(offset) > 1) throw MapDataException("радар: шаг $gain, сдвиг $offset")
        val strongest = RainPalette.RADAR_TOP_MM / PER_HOUR
        val size = ((strongest - offset) / gain).toInt() + 2
        return IntArray(size) { raw -> RainPalette.radarColor((raw * gain + offset) * PER_HOUR) }
    }

    private fun checkGrid(file: Hdf5) {
        val corners = listOf("UL" to (0.0 to 0.0), "LR" to (COLUMNS.toDouble() to ROWS.toDouble()))
        for ((name, expected) in corners) {
            val (column, row) = cellOf(file.number("where", "${name}_lon"), file.number("where", "${name}_lat"))
            if (abs(column - expected.first) > 0.1 || abs(row - expected.second) > 0.1) {
                throw MapDataException("радар: угол $name в клетке $column, $row")
            }
        }
    }
}
