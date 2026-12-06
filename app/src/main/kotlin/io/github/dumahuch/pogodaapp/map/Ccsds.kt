package io.github.dumahuch.pogodaapp.map

/**
 * Распаковка CCSDS 121.0-B (адаптивное энтропийное кодирование, то же, что делает libaec), упаковка GRIB2 по шаблону
 * 5.42. С 03.12.2026 DWD выкладывает ICON-D2 только так (флаги 14, блок 32, 128 блоков на отрезок, 16 бит; проверено
 * 06.12.2026 на файлах прогона 18 UTC). Отдаёт целые без знака, как они лежали до сжатия; масштаб GRIB применяет [Grib2].
 *
 * Поток делится на отрезки по [rsi] блоков из [blockSize] значений. Каждый блок начинается с кода варианта: блок нулей
 * (или несколько подряд), «второе расширение» (пары малых значений одним кодом), разбиение (старшая часть унарным
 * кодом, [k] младших бит как есть) или значения без сжатия. При предобработке первое значение отрезка лежит как есть,
 * остальные это разности с предыдущим, развёрнутые в неотрицательные числа.
 */
internal object Ccsds {
    const val SIGNED = 1
    const val PREPROCESS = 8
    const val RESTRICTED = 16
    const val PAD_RSI = 32

    /** Код «до конца отрезка» в блоке нулей. */
    private const val ROS = 5

    /** Самый большой код второго расширения: пары с суммой до 12. */
    private const val SE_MAX = 90

    private val SeSum = IntArray(SE_MAX + 1)
    private val SeStart = IntArray(SE_MAX + 1)

    init {
        var m = 0
        for (sum in 0..12) {
            val start = m
            repeat(sum + 1) {
                SeSum[m] = sum
                SeStart[m] = start
                m++
            }
        }
    }

    /**
     * [count] значений по [bits] бит из байтов [bytes] с [start] до [end]. Повреждённый или оборванный поток:
     * [MapDataException].
     */
    fun decode(bytes: ByteArray, start: Int, end: Int, bits: Int, blockSize: Int, rsi: Int, flags: Int, count: Int): IntArray {
        check(bits in 1..32, "ширина значения $bits бит")
        check(blockSize == 8 || blockSize == 16 || blockSize == 32 || blockSize == 64, "блок $blockSize")
        check(rsi in 1..4096, "отрезок $rsi блоков")
        check(flags and SIGNED == 0, "значения со знаком")
        check(start in 0..end && end <= bytes.size, "границы данных")
        val restricted = flags and RESTRICTED != 0
        val idLength = when {
            bits > 16 -> 5
            bits > 8 -> 4
            restricted && bits <= 2 -> 1
            restricted && bits <= 4 -> 2
            else -> 3
        }
        val uncompressed = (1 shl idLength) - 1
        val preprocess = flags and PREPROCESS != 0
        val xmax = if (bits == 32) 0xFFFFFFFFL else (1L shl bits) - 1
        val reader = BitReader(bytes, start, end)
        val out = IntArray(count)
        val buffer = LongArray(rsi * blockSize)
        var done = 0
        while (done < count) {
            val want = minOf(buffer.size, count - done)
            var filled = 0
            var block = 0
            while (block < rsi && filled < want) {
                val ref = if (preprocess && block == 0) 1 else 0
                when (val id = reader.bits(idLength).toInt()) {
                    0 -> {
                        val secondExtension = reader.bits(1) == 1L
                        if (ref == 1) buffer[filled++] = reader.bits(bits)
                        if (!secondExtension) {
                            var zero = reader.fs() + 1
                            if (zero == ROS) zero = minOf(rsi - block, 64 - block % 64) else if (zero > ROS) zero--
                            val samples = zero * blockSize - ref
                            check(block + zero <= rsi, "нули за концом отрезка")
                            buffer.fill(0L, filled, filled + samples)
                            filled += samples
                            block += zero
                            continue
                        }
                        var i = ref
                        while (i < blockSize) {
                            val m = reader.fs()
                            check(m <= SE_MAX, "код второго расширения $m")
                            val second = (m - SeStart[m]).toLong()
                            if (i and 1 == 0) {
                                buffer[filled++] = SeSum[m] - second
                                i++
                            }
                            buffer[filled++] = second
                            i++
                        }
                    }
                    uncompressed -> repeat(blockSize) { buffer[filled++] = reader.bits(bits) }
                    else -> {
                        val k = id - 1
                        if (ref == 1) buffer[filled++] = reader.bits(bits)
                        val first = filled
                        repeat(blockSize - ref) { buffer[filled++] = reader.fs().toLong() shl k }
                        if (k > 0) for (j in first until filled) buffer[j] = buffer[j] or reader.bits(k)
                    }
                }
                block++
            }
            if (flags and PAD_RSI != 0) reader.alignByte()
            val take = minOf(filled, want)
            if (preprocess) restore(buffer, take, xmax) else for (j in 0 until take) check(buffer[j] <= xmax, "значение шире $bits бит")
            for (j in 0 until take) out[done + j] = buffer[j].toInt()
            done += take
        }
        return out
    }

    /** Обратная предобработка: из развёрнутых разностей (первое значение как есть) обратно значения, на месте. */
    private fun restore(buffer: LongArray, size: Int, xmax: Long) {
        var x = buffer[0]
        check(x <= xmax, "опорное значение")
        for (j in 1 until size) {
            val d = buffer[j]
            val theta = minOf(x, xmax - x)
            x = when {
                d <= 2 * theta -> if (d and 1L == 0L) x + (d shr 1) else x - ((d + 1) shr 1)
                x <= xmax - x -> d
                else -> xmax - d
            }
            check(x in 0..xmax, "разность за пределами")
            buffer[j] = x
        }
    }

    private fun check(condition: Boolean, what: String) {
        if (!condition) throw MapDataException("CCSDS: $what")
    }

    /** Чтение бит старшим вперёд. */
    private class BitReader(private val bytes: ByteArray, start: Int, private val end: Int) {
        private var next = start
        private var acc = 0L
        private var have = 0

        private fun need(n: Int) {
            while (have < n) {
                if (next >= end) throw MapDataException("CCSDS: данные обрываются")
                acc = (acc shl 8) or (bytes[next++].toLong() and 0xFF)
                have += 8
            }
        }

        /** [n] бит (до 32) как число без знака. */
        fun bits(n: Int): Long {
            if (n == 0) return 0L
            need(n)
            have -= n
            return (acc ushr have) and ((1L shl n) - 1)
        }

        /** Унарный код: сколько нулей до единицы. */
        fun fs(): Int {
            var zeros = 0
            while (true) {
                if (have == 0) need(1)
                have--
                if ((acc ushr have) and 1L == 1L) return zeros
                zeros++
                if (zeros > MAX_FS) throw MapDataException("CCSDS: слишком длинный унарный код")
            }
        }

        fun alignByte() {
            have -= have % 8
        }

        private companion object {
            /** Защита от испорченного файла: кодер выбирает вариант так, чтобы унарные коды были короткими. */
            const val MAX_FS = 1 shl 20
        }
    }
}
