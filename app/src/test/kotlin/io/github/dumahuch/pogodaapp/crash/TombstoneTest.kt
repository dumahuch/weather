package io.github.dumahuch.pogodaapp.crash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.random.Random

/** Разбор записи системы о падении машинного кода; номера полей из AOSP, debuggerd/proto/tombstone.proto. */
class TombstoneTest {

    /** Маленькая запись protobuf: только то, что нужно для пробных данных. */
    private class Writer {
        private val out = ByteArrayOutputStream()

        private fun varint(value: Long) {
            var rest = value
            while (rest and 0x7FL.inv() != 0L) {
                out.write(((rest and 0x7F) or 0x80).toInt())
                rest = rest ushr 7
            }
            out.write(rest.toInt())
        }

        fun number(field: Int, value: Long) = apply { varint((field shl 3).toLong()); varint(value) }
        fun bytes(field: Int, value: ByteArray) = apply { varint(((field shl 3) or 2).toLong()); varint(value.size.toLong()); out.write(value) }
        fun text(field: Int, value: String) = bytes(field, value.toByteArray())
        fun message(field: Int, value: Writer) = bytes(field, value.done())
        fun done(): ByteArray = out.toByteArray()
    }

    private fun frame(file: String, function: String, offset: Long, pc: Long = 0x1f40) =
        Writer().number(1, pc).number(2, pc + 0x7000000000).text(4, function).number(5, offset).text(6, file)

    private fun thread(id: Long, name: String, vararg frames: Writer) = Writer().number(1, id).message(
        2,
        Writer().number(1, id).text(2, name).message(5, Writer().text(3, "СЕКРЕТ В ПАМЯТИ")).also { t -> frames.forEach { t.message(4, it) } },
    )

    private val sample = Writer()
        .text(2, "google/raven/raven:17")
        .number(5, 4000).number(6, 4021)
        .text(9, "io.github.dumahuch.pogodaapp")
        .message(10, Writer().number(1, 6).text(2, "SIGABRT").number(3, -1).text(4, "SI_QUEUE"))
        .text(14, "Failed vulkan call. Error: -4, QueueSubmit")
        .message(16, thread(4000, "main", frame("/system/lib64/libc.so", "epoll_wait", 8)))
        .message(
            16,
            thread(
                4021, "RenderThread",
                frame("/apex/com.android.runtime/lib64/bionic/libc.so", "abort", 160),
                frame("/system/lib64/libhwui.so", "GrVkGpu::submitCommandBuffer", 64),
                frame("/data/app/~~x==/io.github-1==/lib/arm64/libmaplibre.so", "", 0, pc = 0xabc),
            ),
        )
        .message(18, Writer().text(1, "журнал"))
        .done()

    @Test
    fun readsSignalMessageAndCrashedThread() {
        val crash = checkNotNull(Tombstone.parse(sample))
        assertEquals("SIGABRT (SI_QUEUE)", crash.signal)
        assertEquals("Failed vulkan call. Error: -4, QueueSubmit", crash.message)
        assertEquals("RenderThread", crash.thread)
        assertEquals(listOf("libc.so abort+160", "libhwui.so GrVkGpu::submitCommandBuffer+64", "libmaplibre.so 0xabc"), crash.frames)
    }

    @Test
    fun memoryAndLogsNeverReachTheReport() {
        val text = CrashReport.nativeText(checkNotNull(Tombstone.parse(sample)))
        assertFalse(text.contains("СЕКРЕТ"))
        assertFalse(text.contains("журнал"))
    }

    @Test
    fun brokenRecordGivesNullAndNeverThrows() {
        assertNull(Tombstone.parse(ByteArray(0)))
        val random = Random(272)
        for (cut in sample.indices) Tombstone.parse(sample.copyOf(cut))
        repeat(3000) {
            val broken = sample.copyOf()
            repeat(4) { broken[random.nextInt(broken.size)] = random.nextInt().toByte() }
            Tombstone.parse(broken)
        }
        assertTrue(true)
    }
}
