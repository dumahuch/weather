package io.github.dumahuch.pogodaapp.map

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.time.Duration
import java.time.Instant

/**
 * Радар файлами DWD. Образец `radar/rv_20261223_0040_000.hd5` настоящий (Deutscher Wetterdienst, CC BY 4.0); числа для
 * сверки посчитаны отдельно (h5py и numpy), а та же раскладка сверена с картинкой сервера карт DWD на трёх снимках.
 */
class RadarFilesTest {

    private val sample = javaClass.getResourceAsStream("/radar/rv_20261223_0040_000.hd5")!!.readBytes()
    private val run = Instant.parse("2026-12-23T00:40:00Z")

    @Test
    fun picturePixelsMatchTheIndependentCalculation() {
        val pixels = RadarComposite.pixels(sample)
        assertEquals(1200 * 1257, pixels.size)
        val steps = doubleArrayOf(0.15, 0.3, 0.7, 1.5, 2.5, 4.0, 6.0, 8.0, 12.0, 20.0, 40.0, 60.0).map(RainPalette::radarColor)
        val expected = listOf(2957, 1084, 570, 80, 13, 9, 5, 4, 0, 4, 4, 1)
        assertEquals(expected, steps.map { color -> pixels.count { it == color } })
        val wet = pixels.indices.filter { pixels[it] != 0 }
        assertEquals("первый мокрый пиксель", 178 * 1200 + 801, wet.first())
        assertEquals("места всех мокрых пикселей", 3_342_895_287L, wet.sumOf { it.toLong() })
    }

    @Test
    fun colorsAreTheSameAsInTheServerPicture() {
        // Середина первой ступени и последняя ступень картинки DWD в цветах [RainPalette.recolor].
        val picture = intArrayOf(0xFF33FFFF.toInt(), 0xFF0000FE.toInt())
        RainPalette.recolor(RainSource.Radar, picture)
        assertEquals(picture[0], RainPalette.radarColor(0.108))
        assertEquals("округление сервера", picture[0], RainPalette.radarColor(0.204))
        assertEquals(picture[1], RainPalette.radarColor(400.0))
        assertEquals("слабее первой ступени пусто", 0, RainPalette.radarColor(0.096))
    }

    @Test
    fun brokenFilesAreRefusedAndNeverCrash() {
        assertThrows(MapDataException::class.java) { RadarComposite.check(ByteArray(500)) }
        assertThrows(MapDataException::class.java) { RadarComposite.check(sample.copyOf(sample.size / 2)) }
        for (at in 0 until 6000 step 7) {
            val broken = sample.copyOf().also { it[at] = (it[at].toInt() xor 0x55).toByte() }
            try {
                RadarComposite.check(broken)
            } catch (_: MapDataException) {
                // Так и должно быть; любое другое исключение валит тест.
            }
        }
    }

    /** Сервер: последний архив из [frames] кадров и архивы прошедшего времени; считает прочитанные файлы. */
    private inner class Server(val latestRun: Instant, val frames: Int = 25, val breakAfter: Int = Int.MAX_VALUE) {
        val asked = mutableListOf<String>()
        var read = 0

        fun open(url: String, consume: (InputStream) -> Unit) {
            asked += url.substringAfterLast('/')
            val first = if (url == RadarLoader.LATEST) latestRun else stampOf(url)
            val tar = tar(first, frames)
            consume(object : InputStream() {
                var at = 0
                override fun read(): Int = error("побайтно не читают")
                override fun read(target: ByteArray, offset: Int, length: Int): Int {
                    if (at / 1024 >= breakAfter) throw IOException("обрыв")
                    if (at >= tar.size) return -1
                    val n = minOf(length, tar.size - at, 700)
                    tar.copyInto(target, offset, at, at + n)
                    at += n
                    read = at
                    return n
                }
            })
        }

        private fun stampOf(url: String): Instant {
            val (day, time) = Regex("""rv_(\d{8})_(\d{4})""").find(url)!!.destructured
            return Instant.parse("${day.take(4)}-${day.substring(4, 6)}-${day.takeLast(2)}T${time.take(2)}:${time.takeLast(2)}:00Z")
        }
    }

    /** Каждый файл архива: 512 байт заголовка и 512 байт тела, в теле минуты вперёд. */
    private fun tar(first: Instant, frames: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val stamp = first.toString().replace("-", "").replace("T", "_").replace(":", "").take(13)
        for (i in 0 until frames) {
            val header = ByteArray(512)
            "composite_rv_${stamp}_${"%03d".format(i * 5)}-hd5".toByteArray().copyInto(header)
            "00000000003".toByteArray().copyInto(header, 124)
            out.write(header)
            out.write(byteArrayOf(i.toByte(), 7, 7) + ByteArray(509))
        }
        out.write(ByteArray(1024))
        return out.toByteArray()
    }

    private fun loader(server: Server, now: () -> Instant) = RadarLoader(now, background = { it() }, open = server::open)

    @Test
    fun wholeForecastComesFromOneArchive() {
        val server = Server(run)
        val loader = loader(server) { run.plusSeconds(300) }
        for (i in 0..24) assertEquals(i, loader.load(run.plusSeconds(300L * i), whole = true)!![0].toInt())
        assertEquals(listOf("composite_rv_LATEST.tar"), server.asked)
        assertNull("дальше двух часов в архиве нет", loader.load(run.plusSeconds(300L * 25), whole = true))
    }

    @Test
    fun pastFrameReadsOnlyTheFirstFileOfItsArchive() {
        val server = Server(run)
        val frame = loader(server) { run }.load(run.minus(Duration.ofHours(1)), whole = true)!!
        assertArrayEquals(byteArrayOf(0, 7, 7), frame)
        assertEquals(listOf("composite_rv_20261222_2340.tar"), server.asked)
        assertTrue("прочитано ${server.read} байт", server.read <= 1024)
    }

    @Test
    fun onPaidTrafficOnlyTheNeededPartIsRead() {
        val server = Server(run)
        val loader = loader(server) { run.plusSeconds(300) }
        assertEquals(1, loader.load(run.plusSeconds(300), whole = false)!![0].toInt())
        assertTrue("прочитано ${server.read} байт", server.read <= 2 * 1024)
        assertNull("далёкий кадр картинкой, а не полархива", loader.load(run.plusSeconds(3600), whole = false))
        assertEquals(1, server.asked.size)
        assertEquals("теперь можно качать всё", 12, loader.load(run.plusSeconds(3600), whole = true)!![0].toInt())
        assertEquals(2, server.asked.size)
    }

    @Test
    fun newArchiveIsAskedWhenTheOldOneIsOutdated() {
        var now = run.plusSeconds(240)
        val server = Server(run)
        val loader = loader(server) { now }
        loader.load(run.plusSeconds(600), whole = true)
        now = run.plusSeconds(500)
        loader.load(run.plusSeconds(600), whole = true)
        assertEquals("новый ещё не выложен", 1, server.asked.size)
        now = run.plusSeconds(560)
        loader.load(run.plusSeconds(900), whole = true)
        assertEquals(2, server.asked.size)
        now = now.plusSeconds(30)
        loader.load(run.plusSeconds(900), whole = true)
        assertEquals("опоздавший архив не спрашивают каждый кадр", 2, server.asked.size)
    }

    @Test
    fun brokenConnectionKeepsArrivedFramesAndIsNotRepeatedAtOnce() {
        val server = Server(run, breakAfter = 3)
        val loader = loader(server) { run.plusSeconds(300) }
        assertEquals(2, loader.load(run.plusSeconds(600), whole = true)!![0].toInt())
        assertThrows(IOException::class.java) { loader.load(run.plusSeconds(1800), whole = true) }
        assertThrows(IOException::class.java) { loader.load(run.plusSeconds(2100), whole = true) }
        assertEquals(1, server.asked.size)
    }

    @Test
    fun pictureOfTheMapServerReplacesAMissingOrUnreadableFile() {
        val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10)
        val now = run.plusSeconds(300)
        var pictures = 0
        fun load(file: () -> ByteArray?) = RainLoader({ _, _ -> file() }) { pictures++; png }.load(run, now, whole = true)
        assertTrue(load { sample } is RainResult.Radar)
        assertEquals(0, pictures)
        assertTrue(load { null } is RainResult.Image)
        assertTrue(load { ByteArray(100) } is RainResult.Image)
        assertTrue(load { throw IOException("нет файла") } is RainResult.Image)
        assertEquals(3, pictures)
    }

    @Test
    fun storedFrameComesBackAsTheSameKind() {
        val radar = RainResult.Radar(sample)
        assertTrue(storedRadar(radar.stored()!!) is RainResult.Radar)
        assertNull(RainResult.Missing.stored())
    }
}
