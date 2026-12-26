package io.github.dumahuch.pogodaapp.crash

/** Что сломалось в машинном коде (видеочасть, карта): сигнал, сообщение и путь вызовов упавшего потока. */
class NativeCrash(val signal: String, val message: String, val thread: String, val frames: List<String>)

/**
 * Запись системы о падении машинного кода (tombstone, формат protobuf: AOSP, debuggerd/proto/tombstone.proto). Берётся только
 * нужное для разбора: сигнал, сообщение, упавший поток. Куски памяти, журнал и список открытых файлов, которые система кладёт
 * туда же, не читаются совсем: в них могут быть данные человека. Испорченная или обрезанная запись даёт null.
 */
object Tombstone {
    private const val MAX_FRAMES = 40

    fun parse(bytes: ByteArray): NativeCrash? = try {
        read(ProtoReader(bytes))
    } catch (e: MalformedProto) {
        null
    }

    private fun read(reader: ProtoReader): NativeCrash? {
        var tid = 0L
        var signal = ""
        var message = ""
        val threads = HashMap<Long, ProtoReader>()
        while (reader.next()) {
            when (reader.field) {
                TID -> tid = reader.number()
                SIGNAL -> signal = signalOf(reader.message())
                ABORT_MESSAGE -> message = reader.text()
                THREADS -> {
                    val (id, thread) = entryOf(reader.message()) ?: continue
                    threads[id] = thread
                }
            }
        }
        if (signal.isEmpty() && message.isEmpty() && threads.isEmpty()) return null
        var name = ""
        val frames = ArrayList<String>()
        threads[tid]?.let { thread ->
            while (thread.next()) {
                when (thread.field) {
                    THREAD_NAME -> name = thread.text()
                    THREAD_FRAME -> if (frames.size < MAX_FRAMES) frames += frameOf(thread.message())
                }
            }
        }
        return NativeCrash(signal, message, name, frames)
    }

    private fun entryOf(entry: ProtoReader): Pair<Long, ProtoReader>? {
        var id = 0L
        var thread: ProtoReader? = null
        while (entry.next()) {
            when (entry.field) {
                MAP_KEY -> id = entry.number()
                MAP_VALUE -> thread = entry.message()
            }
        }
        return thread?.let { id to it }
    }

    private fun signalOf(signal: ProtoReader): String {
        var name = ""
        var code = ""
        while (signal.next()) {
            when (signal.field) {
                SIGNAL_NAME -> name = signal.text()
                SIGNAL_CODE_NAME -> code = signal.text()
            }
        }
        return if (code.isEmpty()) name else "$name ($code)"
    }

    /** «libhwui.so GrVkGpu::submit+64»: только имя файла, путь установки приложения никому не нужен. */
    private fun frameOf(frame: ProtoReader): String {
        var relative = 0L
        var function = ""
        var offset = 0L
        var file = ""
        while (frame.next()) {
            when (frame.field) {
                FRAME_REL_PC -> relative = frame.number()
                FRAME_FUNCTION -> function = frame.text()
                FRAME_FUNCTION_OFFSET -> offset = frame.number()
                FRAME_FILE -> file = frame.text()
            }
        }
        val place = if (function.isEmpty()) "0x" + java.lang.Long.toHexString(relative) else "$function+$offset"
        return "${file.substringAfterLast('/').ifEmpty { "?" }} $place"
    }

    private const val TID = 6
    private const val SIGNAL = 10
    private const val ABORT_MESSAGE = 14
    private const val THREADS = 16
    private const val MAP_KEY = 1
    private const val MAP_VALUE = 2
    private const val THREAD_NAME = 2
    private const val THREAD_FRAME = 4
    private const val SIGNAL_NAME = 2
    private const val SIGNAL_CODE_NAME = 4
    private const val FRAME_REL_PC = 1
    private const val FRAME_FUNCTION = 4
    private const val FRAME_FUNCTION_OFFSET = 5
    private const val FRAME_FILE = 6
}

/** Запись protobuf оборвана или испорчена. */
internal class MalformedProto(message: String) : Exception(message)

/** Последовательное чтение полей protobuf без библиотеки: [next] переходит к следующему полю, значение берут по его виду. */
internal class ProtoReader(private val bytes: ByteArray, private var at: Int = 0, private val end: Int = bytes.size) {
    var field = 0
        private set
    private var value = 0L
    private var start = 0
    private var length = -1

    fun next(): Boolean {
        if (at >= end) return false
        val key = varint()
        field = (key ushr 3).toInt()
        length = -1
        value = 0L
        when ((key and 7L).toInt()) {
            0 -> value = varint()
            1 -> skip(8)
            2 -> {
                val size = varint()
                if (size < 0 || size > end - at) throw MalformedProto("length")
                start = at
                length = size.toInt()
                at += length
            }
            5 -> skip(4)
            else -> throw MalformedProto("wire type")
        }
        return true
    }

    fun number(): Long = value

    fun text(): String {
        requireBytes()
        return String(bytes, start, length, Charsets.UTF_8)
    }

    fun message(): ProtoReader {
        requireBytes()
        return ProtoReader(bytes, start, start + length)
    }

    private fun requireBytes() {
        if (length < 0) throw MalformedProto("not a message")
    }

    private fun skip(count: Int) {
        if (count > end - at) throw MalformedProto("end")
        at += count
    }

    private fun varint(): Long {
        var result = 0L
        var shift = 0
        while (shift < 64) {
            if (at >= end) throw MalformedProto("varint")
            val byte = bytes[at++].toInt()
            result = result or ((byte and 0x7F).toLong() shl shift)
            if (byte and 0x80 == 0) return result
            shift += 7
        }
        throw MalformedProto("varint")
    }
}
