package io.github.dumahuch.pogodaapp.map

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.pow

/** Ошибка данных карты: файл повреждён, не того вида или сервер ответил не тем. Текст для журнала. */
class MapDataException(message: String) : Exception(message)

/**
 * Поле на правильной сетке широта-долгота. Значения лежат строками с юга на север, в строке с запада на восток:
 * точка (i, j) имеет долготу [west] + i·[stepLon] и широту [south] + j·[stepLat]. Пропуски (битовая маска GRIB) это NaN.
 */
class LatLonGrid(
    val columns: Int,
    val rows: Int,
    val west: Double,
    val south: Double,
    val stepLon: Double,
    val stepLat: Double,
    val values: FloatArray,
    /** Конец интервала накопления (шаблон 4.8, например осадки с начала прогона); у мгновенных полей null. */
    val validEnd: Instant? = null,
) {
    fun at(column: Int, row: Int): Float = values[row * columns + column]
}

/**
 * Поле на родной треугольной сетке ICON: по значению на ячейку, в порядке ячеек сетки [grid] (её номер и UUID из
 * раздела 3); пропуски (битовая маска GRIB) это NaN. На карту поле переводит [IconRegrid].
 */
class NativeField(
    val values: FloatArray,
    val grid: String,
    /** Конец интервала накопления (шаблон 4.8, например осадки с начала прогона); у мгновенных полей null. */
    val validEnd: Instant? = null,
)

/**
 * Разбор GRIB2 ровно того вида, в каком DWD выкладывает ICON-D2 с 03.12.2026 (`weather/nwp/v1`): одно поле на файл,
 * сетка по шаблону 3.101 (родная неструктурированная), упаковка по шаблону 5.42 (CCSDS, [Ccsds]) или 5.0 (простая;
 * её DWD сейчас не шлёт, но она проще и нужна тестам), необязательная битовая маска. Всё прочее отклоняется
 * [MapDataException]: файл с чужого сервера не должен уронить приложение или занять всю память.
 */
object Grib2 {

    /** Больше точек не бывает: у ICON-D2 их 542 040. */
    private const val MAX_POINTS = 4_000_000

    private const val SIMPLE = 0
    private const val CCSDS = 42

    fun parse(bytes: ByteArray): NativeField {
        val reader = Reader(bytes)
        reader.require(bytes.size >= 16 && String(bytes, 0, 4, Charsets.US_ASCII) == "GRIB", "нет заголовка GRIB")
        reader.require(bytes[7].toInt() == 2, "не GRIB2")
        val total = reader.long(8, 8)
        reader.require(total in 16..bytes.size.toLong(), "длина сообщения не сходится")
        val end = total.toInt()

        var grid: GridDefinition? = null
        var packing: Packing? = null
        var bitmap: Bitmap? = null
        var data: IntRange? = null
        var validEnd: Instant? = null
        var offset = 16
        while (offset + 4 <= end) {
            if (String(bytes, offset, 4, Charsets.US_ASCII) == "7777") break
            reader.require(offset + 5 <= end, "обрыв раздела")
            val length = reader.long(offset, 4)
            reader.require(length >= 5 && offset + length <= end, "длина раздела не сходится")
            val section = bytes[offset + 4].toInt() and 0xFF
            val sectionEnd = offset + length.toInt()
            when (section) {
                3 -> grid = readGrid(reader, offset, sectionEnd)
                4 -> validEnd = readValidEnd(reader, offset, sectionEnd)
                5 -> packing = readPacking(reader, offset, sectionEnd)
                6 -> bitmap = readBitmap(reader, offset, sectionEnd)
                7 -> {
                    reader.require(data == null, "в сообщении больше одного поля")
                    data = (offset + 5) until sectionEnd
                }
            }
            offset = sectionEnd
        }
        val g = grid ?: throw MapDataException("GRIB2: нет описания сетки")
        val p = packing ?: throw MapDataException("GRIB2: нет описания упаковки")
        val d = data ?: throw MapDataException("GRIB2: нет данных")
        return NativeField(assemble(reader, g.points, p, bitmap, d), g.id, validEnd)
    }

    private class GridDefinition(val points: Int, val id: String)

    private class Packing(
        val template: Int,
        val count: Int,
        val reference: Float,
        val binaryScale: Int,
        val decimalScale: Int,
        val bits: Int,
        val flags: Int = 0,
        val blockSize: Int = 0,
        val rsi: Int = 0,
    )

    private class Bitmap(val start: Int, val end: Int)

    /** Шаблон 3.101: число точек, номер сетки (октеты 16–18) и её UUID (октеты 20–35). */
    private fun readGrid(r: Reader, at: Int, end: Int): GridDefinition {
        r.require(end - at >= 14, "раздел сетки короткий")
        val template = r.long(at + 12, 2).toInt()
        r.require(template == 101, "сетка не родная ICON (шаблон $template)")
        r.require(end - at >= 35, "раздел сетки короткий")
        val points = r.long(at + 6, 4)
        r.require(points in 1..MAX_POINTS, "размер сетки")
        val number = r.long(at + 15, 3)
        val uuid = (19 until 35).joinToString("") { String.format(Locale.ROOT, "%02x", r.byte(at + it)) }
        return GridDefinition(points.toInt(), "$number-$uuid")
    }

    /** Конец интервала накопления из раздела 4 по шаблону 4.8 (октеты 35–41); у других шаблонов null. */
    private fun readValidEnd(r: Reader, at: Int, end: Int): Instant? {
        if (end - at < 9 || r.long(at + 7, 2).toInt() != 8) return null
        r.require(end - at >= 41, "раздел продукта короткий")
        return try {
            LocalDateTime.of(
                r.long(at + 34, 2).toInt(), r.byte(at + 36), r.byte(at + 37), r.byte(at + 38), r.byte(at + 39), r.byte(at + 40),
            ).toInstant(ZoneOffset.UTC)
        } catch (e: DateTimeException) {
            throw MapDataException("GRIB2: время накопления (${e.message})")
        }
    }

    private fun readPacking(r: Reader, at: Int, end: Int): Packing {
        r.require(end - at >= 21, "раздел упаковки короткий")
        val template = r.long(at + 9, 2).toInt()
        r.require(template == SIMPLE || template == CCSDS, "упаковка по шаблону $template не поддерживается")
        val count = r.long(at + 5, 4)
        r.require(count in 1..MAX_POINTS, "число значений")
        val bits = r.byte(at + 19)
        r.require(bits in 0..32, "ширина значения $bits бит")
        if (template == CCSDS) r.require(end - at >= 25, "раздел упаковки короткий")
        return Packing(
            template = template,
            count = count.toInt(),
            reference = Float.fromBits(r.long(at + 11, 4).toInt()),
            binaryScale = r.signed(at + 15, 2).toInt(),
            decimalScale = r.signed(at + 17, 2).toInt(),
            bits = bits,
            flags = if (template == CCSDS) r.byte(at + 21) else 0,
            blockSize = if (template == CCSDS) r.byte(at + 22) else 0,
            rsi = if (template == CCSDS) r.long(at + 23, 2).toInt() else 0,
        )
    }

    private fun readBitmap(r: Reader, at: Int, end: Int): Bitmap? {
        r.require(end - at >= 6, "раздел маски короткий")
        return when (val indicator = r.byte(at + 5)) {
            255 -> null
            0 -> Bitmap(at + 6, end)
            else -> throw MapDataException("GRIB2: маска $indicator не поддерживается")
        }
    }

    /** Значения по точкам сетки: (R + X·2^E) / 10^D для точек из маски, NaN для остальных. */
    private fun assemble(r: Reader, total: Int, p: Packing, bitmap: Bitmap?, data: IntRange): FloatArray {
        val expected = if (bitmap == null) total else countBits(r.bytes, bitmap, total)
        r.require(p.count == expected, "число значений не совпадает с сеткой")
        val raw: IntArray? = when {
            p.bits == 0 -> null
            p.template == CCSDS ->
                Ccsds.decode(r.bytes, data.first, data.last + 1, p.bits, p.blockSize, p.rsi, p.flags, p.count)
            else -> {
                r.require((data.last - data.first + 1).toLong() * 8 >= p.count.toLong() * p.bits, "данные обрываются")
                IntArray(p.count) { n -> readBits(r.bytes, data.first, n.toLong(), p.bits).toInt() }
            }
        }
        val scale = 2.0.pow(p.binaryScale) / 10.0.pow(p.decimalScale)
        val base = p.reference / 10.0.pow(p.decimalScale)
        val values = FloatArray(total)
        var packed = 0
        for (n in 0 until total) {
            values[n] = if (bitmap == null || bit(r.bytes, bitmap.start, n)) {
                val x = if (raw == null) 0L else raw[packed].toLong() and 0xFFFFFFFFL
                packed++
                (base + x * scale).toFloat()
            } else {
                Float.NaN
            }
        }
        return values
    }

    private fun countBits(bytes: ByteArray, bitmap: Bitmap, total: Int): Int {
        if ((bitmap.end - bitmap.start).toLong() * 8 < total) throw MapDataException("GRIB2: маска короче сетки")
        var count = 0
        for (n in 0 until total) if (bit(bytes, bitmap.start, n)) count++
        return count
    }

    private fun bit(bytes: ByteArray, start: Int, index: Int): Boolean =
        (bytes[start + index / 8].toInt() shr (7 - index % 8)) and 1 == 1

    /** [width] бит со сдвига [index]·[width] от начала [start], старший бит первым. */
    private fun readBits(bytes: ByteArray, start: Int, index: Long, width: Int): Long {
        var position = index * width
        var result = 0L
        var left = width
        while (left > 0) {
            val byte = bytes[start + (position / 8).toInt()].toInt() and 0xFF
            val offset = (position % 8).toInt()
            val take = minOf(8 - offset, left)
            val chunk = (byte shr (8 - offset - take)) and ((1 shl take) - 1)
            result = (result shl take) or chunk.toLong()
            left -= take
            position += take
        }
        return result
    }

    private class Reader(val bytes: ByteArray) {
        fun require(condition: Boolean, what: String) {
            if (!condition) throw MapDataException("GRIB2: $what")
        }

        fun byte(at: Int): Int {
            require(at in bytes.indices, "чтение за концом")
            return bytes[at].toInt() and 0xFF
        }

        /** Беззнаковое число из [count] байт, старший первым. */
        fun long(at: Int, count: Int): Long {
            require(at >= 0 && at + count <= bytes.size, "чтение за концом")
            var value = 0L
            for (k in 0 until count) value = (value shl 8) or (bytes[at + k].toLong() and 0xFF)
            return value
        }

        /** Число со знаком в записи GRIB: старший бит это знак, остальное величина. */
        fun signed(at: Int, count: Int): Long {
            val raw = long(at, count)
            val signBit = 1L shl (count * 8 - 1)
            return if (raw and signBit != 0L) -(raw and (signBit - 1)) else raw
        }
    }
}
