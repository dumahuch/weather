package io.github.dumahuch.pogodaapp.map

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Распаковка CCSDS (шаблон 5.42) на файлах, сжатых eccodes 2.50 (libaec) с теми же флагами, что у DWD (14): значения
 * задуманы так, чтобы встретились все варианты блоков (нули и «до конца отрезка», второе расширение, разбиение с k = 0
 * и k > 0, без сжатия) и ширины 1, 2, 8, 16, 24 бита. Сами значения считаются здесь той же формулой, что при сжатии.
 * Настоящие файлы DWD сверены с eccodes бит в бит 06.12.2026 (все поля прогона 18 UTC); их проверяет живая проверка.
 */
class CcsdsTest {

    private fun file(name: String): ByteArray =
        checkNotNull(javaClass.classLoader?.getResource("grib/$name.grib2")) { "нет файла $name" }.readBytes()

    /** Тот же генератор, что при подготовке файлов (линейный конгруэнтный, старшие 23 бита). */
    private fun lcg(count: Int, seed: Long): LongArray {
        var x = seed
        return LongArray(count) {
            x = (x * 1103515245L + 12345L) % 2147483648L
            x shr 8
        }
    }

    private fun check(name: String, expected: (Int) -> Long) {
        val field = Grib2.parse(file(name))
        assertEquals(N, field.values.size)
        val want = FloatArray(N) { expected(it).toFloat() }
        assertArrayEquals(name, want, field.values, 0f)
    }

    @Test
    fun smoothValuesUseSplitBlocks() {
        val r = lcg(N, 7)
        check("ccsds-smooth") { i -> 1000L + i * 3 + r[i] % 5 }
    }

    @Test
    fun zeroRunsAndRestOfSegment() {
        val values = LongArray(300) + LongArray(20) { 5 } + LongArray(600) + longArrayOf(7, 8, 9) + LongArray(77)
        check("ccsds-zeros") { i -> values[i] }
    }

    @Test
    fun smallValuesUseSecondExtension() {
        val r = lcg(N, 3)
        check("ccsds-small") { i -> if ((r[i] shr 4) % 4 == 0L) r[i] % 3 else 0 }
        val t = lcg(N, 13)
        check("ccsds-tiny") { i -> if (t[i] % 4 == 0L) 1 else 0 }
    }

    @Test
    fun noiseIsStoredUncompressed() {
        val r = lcg(N, 11)
        check("ccsds-random") { i -> r[i] % 65536 }
    }

    @Test
    fun otherWidths() {
        val wide = lcg(N, 5)
        check("ccsds-24bit") { i -> wide[i] % (1L shl 23) + (1L shl 23) }
        val narrow = lcg(N, 9)
        check("ccsds-8bit") { i -> (i * 7 + narrow[i] % 40) % 256 }
    }

    @Test
    fun brokenStreamIsRejected() {
        // Код 15 при 16 битах это блок без сжатия: 32 значения по 16 бит, а данных всего 8 байт.
        val short = ByteArray(8) { -1 }
        assertThrows(MapDataException::class.java) { Ccsds.decode(short, 0, short.size, 16, 32, 128, 14, 100) }
        // Нули в коде блока, потом бесконечный унарный код: тоже обрыв, а не зависание.
        val zeros = ByteArray(64)
        assertThrows(MapDataException::class.java) { Ccsds.decode(zeros, 0, zeros.size, 16, 32, 128, 14, 100) }
    }

    @Test
    fun unsupportedParametersAreRejected() {
        val data = ByteArray(16)
        assertThrows(MapDataException::class.java) { Ccsds.decode(data, 0, 16, 16, 12, 128, 14, 4) }
        assertThrows(MapDataException::class.java) { Ccsds.decode(data, 0, 16, 33, 32, 128, 14, 4) }
        assertThrows(MapDataException::class.java) { Ccsds.decode(data, 0, 16, 16, 32, 128, 14 or Ccsds.SIGNED, 4) }
    }

    private companion object {
        const val N = 1000
    }
}
