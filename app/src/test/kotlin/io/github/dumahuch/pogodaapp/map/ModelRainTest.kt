package io.github.dumahuch.pogodaapp.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

/** Дождь ICON-D2: сила дождя за 15 минут из разности накоплений, выбор файлов, запас файлов. */
class ModelRainTest {

    private val now = Instant.parse("2026-11-12T16:30:00Z")
    private val run = Instant.parse("2026-11-12T15:00:00Z")

    /** Файл на момент [time] (`HH:mm` 12.11.2026): накопление [hundredths] (сотые мм) по всей сетке. */
    private fun file(time: String, hundredths: Int, wet: (Int) -> Boolean = { true }): Pair<String, ByteArray> {
        val at = LocalDateTime.parse("2026-11-12T$time")
        // Сетка 25 × 12 узлов по 1° от 4° з.д. и 47° с.ш.: накрывает середину области карты.
        val grib = Grib2Test.message(columns = 25, rows = 12, raw = IntArray(25 * 12) { if (wet(it)) hundredths else 0 }, validEnd = at)
        return IconD2Rain.fileName(run, at.toInstant(ZoneOffset.UTC)) to grib
    }

    private val files = listOf(
        "21:00" to 50, "21:15" to 60, "21:30" to 70, "21:45" to 90, "22:00" to 100, "22:15" to 120, "22:30" to 150, "22:45" to 160,
    ).associate { (time, value) -> file(time, value) }

    private fun loader(downloads: MutableList<String>, listing: String = files.keys.joinToString("") { "<a href=\"$it\">" }) =
        ModelRainLoader(
            listings = FolderListings { url -> if (Grib2Test.tag(url) == "TOT_PREC 15") listing else "" },
            bytes = { url -> downloads += url; files.getValue(url.substringAfterLast('/')) },
            decode = Grib2Test.decoder(columns = 25),
            width = 16,
            height = 12,
        )

    /** Уровень пикселя в середине картинки (около 51° с.ш., 11° в.д.); накопление хранится в 1/128 мм, отсюда допуск в уровень. */
    private fun middle(levels: ByteArray) = levels[6 * 16 + 8].toInt() and 0xFF

    private fun url(time: String) = IconD2Rain.folder(run) + IconD2Rain.fileName(run, Instant.parse("2026-11-12T$time:00Z"))

    @Test
    fun quarterIsDifferenceOfTwoFifteenMinuteFiles() {
        val downloads = mutableListOf<String>()
        val levels = loader(downloads).load(Instant.parse("2026-11-12T22:30:00Z"), now)!!.levels
        // 1,50 − 1,20 мм за 15 минут = 1,2 мм/ч.
        assertEquals(RainPalette.levelOf(1.2).toDouble(), middle(levels).toDouble(), 1.0)
        assertEquals(listOf(url("22:15"), url("22:30")), downloads)
    }

    @Test
    fun neighbouringQuartersShareFile() {
        val downloads = mutableListOf<String>()
        val model = loader(downloads)
        val levels = model.load(Instant.parse("2026-11-12T22:00:00Z"), now)!!.levels
        // 1,00 − 0,90 мм за 15 минут = 0,4 мм/ч.
        assertEquals(RainPalette.levelOf(0.4).toDouble(), middle(levels).toDouble(), 1.0)
        assertEquals(2, downloads.size)
        // Следующая четверть берёт файл 22:00 из запаса, та же четверть ещё раз ничего не качает.
        model.load(Instant.parse("2026-11-12T22:15:00Z"), now)
        model.load(Instant.parse("2026-11-12T22:00:00Z"), now)
        assertEquals(listOf(url("21:45"), url("22:00"), url("22:15")), downloads)
    }

    @Test
    fun fileWithOtherAccumulationTimeIsDataError() {
        // Под именем файла 22:30 лежит накопление на 22:15.
        val wrong = files + (IconD2Rain.fileName(run, Instant.parse("2026-11-12T22:30:00Z")) to file("22:15", 120).second)
        val model = ModelRainLoader(
            listings = FolderListings { wrong.keys.joinToString("") { "<a href=\"$it\">" } },
            bytes = { url -> wrong.getValue(url.substringAfterLast('/')) },
            decode = Grib2Test.decoder(columns = 25),
            width = 16,
            height = 12,
        )
        assertThrows(MapDataException::class.java) { model.load(Instant.parse("2026-11-12T22:30:00Z"), now) }
    }

    @Test
    fun noFileInAnyRunGivesNothing() {
        assertNull(loader(mutableListOf(), listing = "").load(Instant.parse("2026-11-12T22:30:00Z"), now))
    }

    @Test
    fun rateIsNeverNegative() {
        assertEquals(0.0, IconD2Rain.rate(1.0, 0.9), 0.0)
        assertEquals(2.0, IconD2Rain.rate(1.0, 1.5), 1e-9)
        assertEquals("PT007H45M.grib2", IconD2Rain.fileName(run, Instant.parse("2026-11-12T22:45:00Z")))
    }

    /** Загрузчик, где дождь (1 мм за 15 минут, 4 мм/ч) только в узлах [wet] сетки 25 × 12 по 1°. */
    private fun spotLoader(wet: Set<Int>): ModelRainLoader {
        val spot = listOf(file("22:15", 0), file("22:30", 100) { it in wet }).toMap()
        // 8 пикселей на градус по долготе: узел 11° попадает между пикселями 67 и 68.
        return ModelRainLoader(
            listings = FolderListings { spot.keys.joinToString("") { "<a href=\"$it\">" } },
            bytes = { url -> spot.getValue(url.substringAfterLast('/')) },
            decode = Grib2Test.decoder(columns = 25),
            width = 128,
            height = 12,
        )
    }

    /** Узел сетки 25 × 12: 11° в.д. и 51° с.ш. */
    private val middleNode = 4 * 25 + 15

    @Test
    fun spotOfOneOrTwoNodesIsNotShown() {
        val at = Instant.parse("2026-11-12T22:30:00Z")
        assertTrue(spotLoader(setOf(middleNode)).load(at, now)!!.levels.all { it.toInt() == 0 })
        assertTrue(spotLoader(setOf(middleNode, middleNode + 26)).load(at, now)!!.levels.all { it.toInt() == 0 })
    }

    @Test
    fun smallSpotStaysSoftNotSquare() {
        // Пятно в три узла по долготе с серединой в 11° в.д.
        val frame = spotLoader(setOf(middleNode - 1, middleNode, middleNode + 1)).load(Instant.parse("2026-11-12T22:30:00Z"), now)!!
        assertEquals(run, frame.run)
        val levels = frame.levels
        // Строка картинки около 51° с.ш.
        val row = (0 until 12).maxByOrNull { y -> levels[y * 128 + 67].toInt() and 0xFF }!!
        val line = IntArray(128) { levels[row * 128 + it].toInt() and 0xFF }
        // Край пятна за последним мокрым узлом (12° в.д., пиксель 75…76): дождь слабеет плавно, без ступеньки.
        val edge = 76
        assertTrue(line[edge] > line[edge + 3] && line[edge + 3] > line[edge + 6] && line[edge + 6] > 0)
        assertEquals(0, line[edge + 12])
        assertTrue(line[67] > 0)
    }

    @Test
    fun runForNamesRunWithoutDownloading() {
        val downloads = mutableListOf<String>()
        assertEquals(run, loader(downloads).runFor(Instant.parse("2026-11-12T22:30:00Z"), now))
        assertTrue(downloads.isEmpty())
        assertNull(loader(downloads, listing = "").runFor(Instant.parse("2026-11-12T22:30:00Z"), now))
    }
}
