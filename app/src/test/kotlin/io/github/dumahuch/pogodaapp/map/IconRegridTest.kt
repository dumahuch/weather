package io.github.dumahuch.pogodaapp.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.time.Instant
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * Перевод с родной сетки на сетку карты: каждый узел берёт ближайшую ячейку, вне области модели пусто, таблица
 * пишется на диск и читается обратно. Ячейки здесь придуманные: решётка с шагом 0,03° со сдвигом через строку
 * (как у треугольников), без ячеек в одном углу. Настоящая сетка сверена 06.12.2026 с поиском по k-d дереву (scipy):
 * 20 000 случайных узлов, расхождений нет.
 */
class IconRegridTest {

    private val grid = "47-test"
    private val step = 0.03

    /** Широты и долготы ячеек; в прямоугольнике [hole] ячеек нет. */
    private fun cells(): Pair<NativeField, NativeField> {
        val lat = ArrayList<Float>()
        val lon = ArrayList<Float>()
        var row = 0
        var la = 45.0
        while (la <= 57.0) {
            var lo = 1.5 + if (row % 2 == 1) step / 2 else 0.0
            while (lo <= 19.5) {
                if (!(lo > HOLE_WEST && la > HOLE_SOUTH)) {
                    lat += la.toFloat()
                    lon += lo.toFloat()
                }
                lo += step
            }
            la += step
            row++
        }
        return NativeField(lat.toFloatArray(), grid) to NativeField(lon.toFloatArray(), grid)
    }

    private fun distance(lat: FloatArray, lon: FloatArray, k: Int, la: Double, lo: Double): Double {
        val dx = (lon[k] - lo) * cos(Math.toRadians(la))
        val dy = lat[k] - la
        return dx * dx + dy * dy
    }

    /** Расстояние (в квадрате) до ближайшей ячейки перебором; нет ячейки ближе предела: null. */
    private fun bruteNearest(lat: FloatArray, lon: FloatArray, la: Double, lo: Double): Double? =
        lat.indices.filter { abs(lat[it] - la) < 0.1 && abs(lon[it] - lo) < 0.1 }.minOfOrNull { distance(lat, lon, it, la, lo) }
            ?.takeIf { it < IconRegrid.MAX_DISTANCE * IconRegrid.MAX_DISTANCE }

    @Test
    fun everyNodeTakesNearestCell() {
        val (lat, lon) = cells()
        val regrid = IconRegrid.build(lat, lon)
        // Значение ячейки это её номер: так видно, какую ячейку взял узел.
        val field = regrid.apply(NativeField(FloatArray(lat.values.size) { it.toFloat() }, grid))
        assertEquals(IconRegrid.COLUMNS, field.columns)
        assertEquals(IconRegrid.ROWS, field.rows)
        assertTrue(field.west < MapArea.Overlay.west && field.south < MapArea.Overlay.south)
        for (n in 0 until 400) {
            val column = (n * 7919) % field.columns
            val row = (n * 104729) % field.rows
            val la = field.south + row * field.stepLat
            val lo = field.west + column * field.stepLon
            val expected = bruteNearest(lat.values, lon.values, la, lo)
            val got = field.at(column, row)
            // Сравниваются расстояния, а не номера: у двух ячеек на равном расстоянии годится любая.
            if (expected == null) assertTrue(got.isNaN()) else assertEquals(expected, distance(lat.values, lon.values, got.toInt(), la, lo), 1e-12)
        }
    }

    @Test
    fun nodesOutsideModelAreEmpty() {
        val (lat, lon) = cells()
        val field = IconRegrid.build(lat, lon).apply(NativeField(FloatArray(lat.values.size) { 1f }, grid))
        val column = ((HOLE_WEST + 0.5 - field.west) / field.stepLon).roundToInt()
        val row = ((HOLE_SOUTH + 0.5 - field.south) / field.stepLat).roundToInt()
        assertTrue(field.at(column, row).isNaN())
        assertEquals(1f, field.at(0, 0), 0f)
        // Пропуск в самом поле (маска GRIB) тоже пропуск на карте.
        val gaps = IconRegrid.build(lat, lon).apply(NativeField(FloatArray(lat.values.size) { Float.NaN }, grid))
        assertTrue(gaps.at(0, 0).isNaN())
    }

    @Test
    fun fieldOfAnotherGridIsRejected() {
        val (lat, lon) = cells()
        val regrid = IconRegrid.build(lat, lon)
        assertThrows(MapDataException::class.java) { regrid.apply(NativeField(FloatArray(lat.values.size), "48-other")) }
    }

    @Test
    fun tableIsStoredOnDiskAndCoordinatesAreFetchedOnce() {
        val folder = Files.createTempDirectory("grid").toFile()
        try {
            val (lat, lon) = cells()
            var fetched = 0
            val coordinates = { _: Instant -> fetched++; lat to lon }
            val run = Instant.parse("2026-12-06T18:00:00Z")
            val values = NativeField(FloatArray(lat.values.size) { it.toFloat() }, grid)
            val first = IconGrids(folder, coordinates).toLatLon(values, run)
            IconGrids(folder, coordinates).toLatLon(values, run)
            assertEquals(1, fetched)
            assertEquals(1, folder.listFiles()!!.size)
            val again = IconGrids(folder, coordinates).toLatLon(values, run)
            assertEquals(first.values.toList(), again.values.toList())
            // Испорченный файл таблицы: считается заново.
            folder.listFiles()!!.single().writeBytes(ByteArray(10))
            IconGrids(folder, coordinates).toLatLon(values, run)
            assertEquals(2, fetched)
            assertNotNull(IconRegrid.fromBytes(grid, folder.listFiles()!!.single().readBytes()))
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun coordinatesOfAnotherGridAreRejected() {
        val (lat, lon) = cells()
        val grids = IconGrids(null) { lat to lon }
        val other = NativeField(FloatArray(lat.values.size), "48-other")
        assertThrows(MapDataException::class.java) { grids.toLatLon(other, Instant.EPOCH) }
    }

    private companion object {
        const val HOLE_WEST = 16.0
        const val HOLE_SOUTH = 54.0
    }
}
