package io.github.dumahuch.pogodaapp.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDateTime

/** Разбор GRIB2 в том виде, в каком DWD выкладывает ICON-D2 с 03.12.2026 (сетка 3.101, упаковка 5.42 или 5.0), и отказ от прочего. */
class Grib2Test {

    @Test
    fun readsValuesInCellOrderWithGridId() {
        val field = Grib2.parse(message(columns = 3, rows = 2, raw = intArrayOf(0, 10, 20, 30, 40, 100)))
        assertEquals(6, field.values.size)
        assertEquals(0f, field.values[0], 1e-6f)
        assertEquals(0.2f, field.values[2], 1e-6f)
        assertEquals(1.0f, field.values[5], 1e-6f)
        assertEquals("47-$UUID", field.grid)
    }

    @Test
    fun bitmapGivesGaps() {
        val field = Grib2.parse(
            message(columns = 2, rows = 2, raw = intArrayOf(50, 100), bitmap = booleanArrayOf(true, false, false, true)),
        )
        assertEquals(0.5f, field.values[0], 1e-6f)
        assertTrue(field.values[1].isNaN())
        assertTrue(field.values[2].isNaN())
        assertEquals(1.0f, field.values[3], 1e-6f)
    }

    @Test
    fun readsAccumulationTime() {
        val field = Grib2.parse(message(columns = 2, rows = 2, raw = IntArray(4) { 100 }, validEnd = LocalDateTime.parse("2026-11-12T22:15")))
        assertEquals(Instant.parse("2026-11-12T22:15:00Z"), field.validEnd)
        // У мгновенного поля (облачность, шаблон 4.0) времени накопления нет.
        assertEquals(null, Grib2.parse(message(columns = 2, rows = 2, raw = IntArray(4))).validEnd)
    }

    @Test
    fun rejectsGarbage() {
        assertThrows(MapDataException::class.java) { Grib2.parse(ByteArray(0)) }
        assertThrows(MapDataException::class.java) { Grib2.parse("<html>Not found</html>".toByteArray()) }
        assertThrows(MapDataException::class.java) { Grib2.parse(ByteArray(4096) { 7 }) }
    }

    @Test
    fun rejectsTruncatedMessage() {
        val whole = message(columns = 3, rows = 2, raw = intArrayOf(0, 10, 20, 30, 40, 100))
        for (cut in listOf(10, 40, 80, whole.size - 6)) {
            assertThrows(MapDataException::class.java) { Grib2.parse(whole.copyOf(cut)) }
        }
    }

    @Test
    fun rejectsOtherGridsAndPackings() {
        // Правильная сетка широта-долгота (3.0): с 03.12.2026 DWD её не выкладывает.
        assertThrows(MapDataException::class.java) {
            Grib2.parse(message(columns = 2, rows = 2, raw = intArrayOf(1, 2, 3, 4), gridTemplate = 0))
        }
        // Сжатие JPEG 2000 (5.40).
        assertThrows(MapDataException::class.java) {
            Grib2.parse(message(columns = 2, rows = 2, raw = intArrayOf(1, 2, 3, 4), packingTemplate = 40))
        }
    }

    @Test
    fun rejectsHugeGridAndWrongCount() {
        assertThrows(MapDataException::class.java) {
            Grib2.parse(message(columns = 3, rows = 2, raw = intArrayOf(0, 1, 2, 3, 4, 5), declaredPoints = 5_000_000))
        }
        assertThrows(MapDataException::class.java) {
            Grib2.parse(message(columns = 3, rows = 2, raw = intArrayOf(0, 1, 2, 3, 4, 5), declaredPoints = 7))
        }
    }

    companion object {
        const val UUID = "c6b12daa91ad64045b26c1b6452a2a20"

        /**
         * Сообщение GRIB2 на родной сетке (3.101, сетка 47) из [columns] × [rows] точек, простая упаковка по 16 бит,
         * значения raw / 100. Число точек можно объявить другим ([declaredPoints]), шаблоны сетки и упаковки тоже.
         */
        fun message(
            columns: Int,
            rows: Int,
            raw: IntArray,
            bitmap: BooleanArray? = null,
            gridTemplate: Int = 101,
            packingTemplate: Int = 0,
            declaredPoints: Int = columns * rows,
            validEnd: LocalDateTime? = null,
        ): ByteArray {
            val sections = ByteArrayOutputStream()
            sections.write(section(1, ByteArray(16)))
            val uuid = ByteArray(16) { k -> UUID.substring(2 * k, 2 * k + 2).toInt(16).toByte() }
            sections.write(section(3, bytes(0) + int(declaredPoints, 4) + bytes(0, 0) + int(gridTemplate, 2) + bytes(6) + int(47, 3) + bytes(1) + uuid))
            if (validEnd == null) {
                sections.write(section(4, ByteArray(30)))
            } else {
                // Шаблон 4.8 (накопление): конец интервала в октетах 35–41, дальше описание интервала.
                val end = int(validEnd.year, 2) + bytes(validEnd.monthValue, validEnd.dayOfMonth, validEnd.hour, validEnd.minute, validEnd.second)
                sections.write(section(4, bytes(0, 0) + int(8, 2) + bytes(1, 52) + ByteArray(23) + end + ByteArray(22)))
            }
            sections.write(
                section(
                    5,
                    int(raw.size, 4) + int(packingTemplate, 2) + int(0f.toRawBits(), 4) + int(0, 2) +
                        signed(2, 2) + bytes(16, 0),
                ),
            )
            if (bitmap == null) {
                sections.write(section(6, bytes(255)))
            } else {
                val packed = ByteArray((bitmap.size + 7) / 8)
                bitmap.forEachIndexed { n, on -> if (on) packed[n / 8] = (packed[n / 8].toInt() or (0x80 shr (n % 8))).toByte() }
                sections.write(section(6, bytes(0) + packed))
            }
            val data = ByteArray(raw.size * 2)
            raw.forEachIndexed { n, v ->
                data[2 * n] = (v shr 8).toByte()
                data[2 * n + 1] = v.toByte()
            }
            sections.write(section(7, data))
            val body = sections.toByteArray()
            val total = 16 + body.size + 4
            return "GRIB".toByteArray() + bytes(0, 0, 0, 2) + long8(total) + body + "7777".toByteArray()
        }

        /**
         * Разбор [Grib2.parse] и раскладка точек строками на сетку шириной [columns] с юго-западным углом 47° с.ш.,
         * 4° з.д. и шагом 1°: загрузчикам в тестах вместо [IconGrids].
         */
        fun decoder(columns: Int): (ByteArray, Instant) -> LatLonGrid = { file, _ ->
            val field = Grib2.parse(file)
            LatLonGrid(columns, field.values.size / columns, -4.0, 47.0, 1.0, 1.0, field.values, field.validEnd)
        }

        /** Поле и час прогона из адреса папки, например `CLCT_MOD 18`: тестам удобнее сравнивать так. */
        fun tag(url: String): String =
            url.substringAfter("/p/").substringBefore("/") + " " + url.substringAfter("/r/").substringBefore("/").substring(11, 13)

        private fun section(number: Int, content: ByteArray): ByteArray = int(content.size + 5, 4) + bytes(number) + content

        private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

        private fun int(value: Int, count: Int) = ByteArray(count) { k -> (value shr (8 * (count - 1 - k))).toByte() }

        /** Число со знаком в записи GRIB (старший бит это знак). */
        private fun signed(value: Int, count: Int): ByteArray {
            val magnitude = int(kotlin.math.abs(value), count)
            if (value < 0) magnitude[0] = (magnitude[0].toInt() or 0x80).toByte()
            return magnitude
        }

        private fun long8(value: Int) = int(0, 4) + int(value, 4)
    }
}
