package io.github.dumahuch.pogodaapp.map

import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Чтение файла HDF5 ровно в том виде, в каком его пишет DWD для радара (первая версия формата: superblock 0, группы с
 * таблицей имён, заголовки объектов версии 1, данные кусками со сжатием deflate). Описание формата:
 * https://support.hdfgroup.org/documentation/hdf5/latest/_f_m_t11.html. Всё остальное (другая версия, другое сжатие,
 * испорченный файл) даёт [MapDataException]: тогда радар берётся прежним способом, картинкой.
 */
internal class Hdf5(bytes: ByteArray) {
    private val data: ByteBuffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private val root: Int

    private class Message(val type: Int, val at: Int, val size: Int)

    init {
        root = guarded {
            if (!isHdf5(bytes)) throw MapDataException("HDF5: не та подпись файла")
            if (data.get(8).toInt() != 0 || data.get(13).toInt() != 8 || data.get(14).toInt() != 8) {
                throw MapDataException("HDF5: другая версия файла")
            }
            address(ROOT_ENTRY + 8)
        }
    }

    /** Набор данных по пути вида `dataset1/data1/data`: строки, столбцы и целые без знака по 4 байта. */
    fun table(path: String): Table = guarded {
        val messages = messages(find(path))
        val space = messages.one(DATASPACE)
        val rank = data.get(space.at + 1).toInt()
        val first = space.at + if (data.get(space.at).toInt() == 1) 8 else 4
        if (rank != 2) throw MapDataException("HDF5: измерений $rank, а не 2")
        val rows = length(first)
        val columns = length(first + 8)
        if (rows !in 1..MAX_SIDE || columns !in 1..MAX_SIDE) throw MapDataException("HDF5: размер $rows × $columns")
        val type = messages.one(DATATYPE)
        // Целое (класс 0), младший байт первым, без знака, 4 байта.
        if (data.get(type.at).toInt() and 0x0F != 0 || data.get(type.at + 1).toInt() and 0x09 != 0 || data.getInt(type.at + 4) != 4) {
            throw MapDataException("HDF5: данные не целые по 4 байта")
        }
        val filter = messages.one(FILTERS)
        if (data.get(filter.at).toInt() != 1 || data.get(filter.at + 1).toInt() != 1 || data.getShort(filter.at + 8).toInt() != DEFLATE) {
            throw MapDataException("HDF5: сжатие не deflate")
        }
        val layout = messages.one(LAYOUT)
        if (data.get(layout.at).toInt() != 3 || data.get(layout.at + 1).toInt() != 2) throw MapDataException("HDF5: данные не кусками")
        // Весь снимок лежит одним куском; иначе раскладка новая и читать её наугад нельзя.
        if (data.getInt(layout.at + 11) != rows || data.getInt(layout.at + 15) != columns) throw MapDataException("HDF5: снимок не одним куском")
        val tree = address(layout.at + 3)
        expect(tree, "TREE")
        if (data.get(tree + 4).toInt() != 1 || data.get(tree + 5).toInt() != 0 || data.getShort(tree + 6).toInt() != 1) {
            throw MapDataException("HDF5: кусков больше одного")
        }
        val size = data.getInt(tree + 24)
        val chunk = address(tree + 24 + 8 + 8 * 3)
        if (size <= 0 || chunk + size.toLong() > data.capacity()) throw MapDataException("HDF5: кусок за концом файла")
        val packed = ByteArray(size)
        data.duplicate().apply { position(chunk) }.get(packed)
        val raw = FrameDiskCache.inflate(packed, rows * columns * 4) ?: throw MapDataException("HDF5: кусок не распаковался")
        Table(rows, columns, ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN))
    }

    /** Числовое свойство [name] группы [path] (вещественное 8 байт или целое 8 байт). */
    fun number(path: String, name: String): Double = guarded {
        for (message in messages(find(path))) {
            if (message.type != ATTRIBUTE || data.get(message.at).toInt() != 1) continue
            val nameSize = data.getShort(message.at + 2).toInt()
            if (text(message.at + 8) != name) continue
            val type = message.at + 8 + padded(nameSize)
            val value = type + padded(data.getShort(message.at + 4).toInt()) + padded(data.getShort(message.at + 6).toInt())
            if (data.getInt(type + 4) != 8) break
            return@guarded when (data.get(type).toInt() and 0x0F) {
                0 -> data.getLong(value).toDouble()
                1 -> data.getDouble(value)
                else -> break
            }
        }
        throw MapDataException("HDF5: нет числа $path/$name")
    }

    class Table(val rows: Int, val columns: Int, private val values: ByteBuffer) {
        operator fun get(row: Int, column: Int): Int = values.getInt((row * columns + column) * 4)
    }

    private fun find(path: String): Int = path.split('/').fold(root) { group, name -> child(group, name) }

    /** Заголовок объекта [name] в группе с заголовком [group]. */
    private fun child(group: Int, name: String): Int {
        val table = messages(group).one(SYMBOLS)
        val heap = address(table.at + 8)
        expect(heap, "HEAP")
        val names = address(heap + 24)
        return search(address(table.at), names, name, depth = 0) ?: throw MapDataException("HDF5: нет «$name»")
    }

    private fun search(node: Int, names: Int, name: String, depth: Int): Int? {
        if (depth > MAX_DEPTH) throw MapDataException("HDF5: слишком глубокое дерево")
        if (tag(node) == "SNOD") {
            for (i in 0 until data.getShort(node + 6).toInt()) {
                val entry = node + 8 + i * SYMBOL_BYTES
                if (text(names + address(entry)) == name) return address(entry + 8)
            }
            return null
        }
        expect(node, "TREE")
        for (i in 0 until data.getShort(node + 6).toInt()) {
            search(address(node + 24 + 8 + i * 16), names, name, depth + 1)?.let { return it }
        }
        return null
    }

    private fun messages(header: Int): List<Message> {
        if (data.get(header).toInt() != 1) throw MapDataException("HDF5: другая версия заголовка")
        val result = ArrayList<Message>()
        val blocks = ArrayDeque(listOf(header + 16 to data.getInt(header + 8)))
        var seen = 0
        while (blocks.isNotEmpty()) {
            if (++seen > MAX_BLOCKS) throw MapDataException("HDF5: заголовок не кончается")
            val (start, size) = blocks.removeFirst()
            var at = start
            while (at + 8 <= start + size) {
                val message = Message(data.getShort(at).toInt(), at + 8, data.getShort(at + 2).toInt() and 0xFFFF)
                if (message.type == CONTINUATION) blocks += address(message.at) to length(message.at + 8) else result += message
                at = message.at + message.size
            }
        }
        return result
    }

    private fun List<Message>.one(type: Int): Message = firstOrNull { it.type == type } ?: throw MapDataException("HDF5: нет записи $type")

    private fun address(at: Int): Int = length(at)

    /** Восьмибайтное число, которое обязано быть местом или размером внутри файла. */
    private fun length(at: Int): Int {
        val value = data.getLong(at)
        if (value < 0 || value > data.capacity()) throw MapDataException("HDF5: адрес $value за концом файла")
        return value.toInt()
    }

    private fun tag(at: Int): String = String(CharArray(4) { data.get(at + it).toInt().toChar() })

    private fun expect(at: Int, tag: String) {
        if (tag(at) != tag) throw MapDataException("HDF5: ожидалось $tag")
    }

    private fun text(at: Int): String = buildString {
        var i = at
        while (data.get(i).toInt() != 0) append(data.get(i++).toInt().toChar())
    }

    private fun padded(size: Int): Int = (size + 7) / 8 * 8

    /** Чтение мимо файла это испорченный файл, а не сбой приложения. */
    private inline fun <T> guarded(block: () -> T): T = try {
        block()
    } catch (e: IndexOutOfBoundsException) {
        throw MapDataException("HDF5: файл обрывается (${e.message})")
    } catch (_: BufferUnderflowException) {
        throw MapDataException("HDF5: файл обрывается")
    }

    companion object {
        private const val ROOT_ENTRY = 56
        private const val SYMBOL_BYTES = 40
        private const val DATASPACE = 0x01
        private const val DATATYPE = 0x03
        private const val LAYOUT = 0x08
        private const val FILTERS = 0x0B
        private const val ATTRIBUTE = 0x0C
        private const val CONTINUATION = 0x10
        private const val SYMBOLS = 0x11
        private const val DEFLATE = 1
        private const val MAX_DEPTH = 8
        private const val MAX_BLOCKS = 64
        private const val MAX_SIDE = 4096
        private val Signature = byteArrayOf(0x89.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'F'.code.toByte(), 13, 10, 26, 10)

        fun isHdf5(bytes: ByteArray): Boolean = bytes.size > 96 && Signature.indices.all { bytes[it] == Signature[it] }
    }
}
