package io.github.dumahuch.pogodaapp.map

import io.github.dumahuch.pogodaapp.data.HttpJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URI
import java.time.Duration
import java.time.Instant
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Живая проверка настоящих файлов DWD: скачивает свежие `T_2M`, `U_10M`, `V_10M`, `CLCT_MOD` и `TOT_PREC` ICON-D2
 * (раскладка `weather/nwp/v1` с 03.12.2026, родная сетка, CCSDS) и прогоняет их через наш разбор и перевод на сетку
 * карты. Без сети и без `DWD_LIVE=1` пропускается (обычные тесты в сеть не ходят); в сборке на GitHub запускается
 * отдельным шагом, который не блокирует слияние. Красная живая проверка это повод разбираться, а не «сбой DWD»: с 03.12
 * по 05.12.2026 её 404 означали, что DWD убрал старую раскладку (урок №32).
 */
class LiveDwdFilesTest {

    /** Как в приложении: разбор и перевод на сетку карты; координаты ячеек качаются из того же прогона. */
    private val grids = IconGrids(null) { run ->
        val first = IconD2Files.stepName(0)
        Grib2.parse(get(IconD2Files.runFolder(run, IconD2Files.LATITUDES) + first)) to
            Grib2.parse(get(IconD2Files.runFolder(run, IconD2Files.LONGITUDES) + first))
    }

    private val decode: (ByteArray, Instant) -> LatLonGrid = { file, run -> grids.toLatLon(Grib2.parse(file), run) }

    private fun get(url: String): ByteArray {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", "PogodaApp-CI")
        connection.connectTimeout = 20_000
        connection.readTimeout = 60_000
        check(connection.responseCode == 200) { "HTTP ${connection.responseCode} для $url" }
        return connection.inputStream.use { it.readBytes() }
    }

    private class Stats(val min: Float, val max: Float, val mean: Double, val spread: Double)

    private fun stats(grid: LatLonGrid): Stats {
        var min = Float.MAX_VALUE
        var max = -Float.MAX_VALUE
        var sum = 0.0
        var count = 0
        for (v in grid.values) {
            if (v.isNaN()) continue
            if (v < min) min = v
            if (v > max) max = v
            sum += v
            count++
        }
        val mean = sum / count
        var squares = 0.0
        for (v in grid.values) if (!v.isNaN()) squares += (v - mean) * (v - mean)
        return Stats(min, max, mean, sqrt(squares / count))
    }

    private fun describe(name: String, grid: LatLonGrid): Stats {
        val s = stats(grid)
        println(
            "LIVE $name: ${grid.columns}x${grid.rows}, запад ${grid.west}, юг ${grid.south}, шаг ${grid.stepLon}/${grid.stepLat}, " +
                "min ${s.min}, max ${s.max}, среднее ${"%.2f".format(s.mean)}, разброс ${"%.2f".format(s.spread)}, конец интервала ${grid.validEnd}",
        )
        assertEquals("$name: сетка по долготе", IconRegrid.COLUMNS, grid.columns)
        assertEquals("$name: сетка по широте", IconRegrid.ROWS, grid.rows)
        assertEquals("$name: шаг", IconRegrid.STEP, grid.stepLon, 1e-9)
        val empty = grid.values.count { it.isNaN() }
        assertTrue("$name: пустых узлов $empty", empty < grid.values.size / 50)
        return s
    }

    @Test
    fun realTemperatureWindAndCloudFilesAreUnderstood() {
        assumeTrue("живая проверка: DWD_LIVE=1", System.getenv("DWD_LIVE") == "1")
        val now = Instant.now()
        val hour = MapTimeline.floorTo(now, Duration.ofHours(1))
        val listings = FolderListings { url -> String(get(url), Charsets.UTF_8) }
        val loader = FieldLoader(listings, { url -> get(url) }, decode)
        println("LIVE час $hour, сейчас $now, прогоны ${IconD2Files.candidates(hour, now).map { it.run.toString() + "+" + it.lead }}")

        val temperature = loader.loadAll(hour, now, listOf(IconD2Files.TEMPERATURE))
        assertNotNull("T_2M: нет файла ни в одном прогоне", temperature)
        val t = describe("T_2M", temperature!!.first())
        // Кельвины: от −45 до +50 °C это 228…323 К; в градусах от −45 до 50.
        assertTrue("T_2M: значения не похожи на температуру (${t.min}…${t.max})", t.min > -60f && t.max < 330f && t.max - t.min > 3f)
        val celsius = TemperatureField.celsius(temperature.first())
        val c = stats(celsius)
        println("LIVE T_2M в градусах: min ${c.min}, max ${c.max}, среднее ${"%.2f".format(c.mean)}")
        assertTrue("T_2M: после пересчёта не градусы Цельсия", c.min > -50f && c.max < 55f)
        val frame = TemperatureField.encode(temperature.first())
        val json = TemperatureField.numbersJson(frame)
        val numbers = json.split("\"Feature\"").size - 1
        println("LIVE чисел температуры на карте: $numbers из ${PointGrid.COUNT}, первая пара значков ${json.take(160)}")
        assertTrue("слишком мало чисел температуры: $numbers", numbers > PointGrid.COUNT * 9 / 10)

        val wind = loader.loadAll(hour, now, listOf(IconD2Files.WIND_U, IconD2Files.WIND_V))
        assertNotNull("U_10M и V_10M: нет общего прогона", wind)
        val u = describe("U_10M", wind!![0])
        val v = describe("V_10M", wind[1])
        for (s in listOf(u, v)) {
            assertTrue("ветер: значения не похожи на м/с (${s.min}…${s.max})", abs(s.min) < 90f && abs(s.max) < 90f && s.spread > 0.05)
        }
        val windFrame = WindField.encode(wind[0], wind[1])
        val speeds = (0 until PointGrid.COUNT).mapNotNull { WindField.at(windFrame, it)?.first }
        val filled = WindField.pixels(windFrame).count { it != 0 }
        println("LIVE точек ветра: ${speeds.size}, сила км/ч: среднее ${"%.1f".format(speeds.average())}, наибольшая ${"%.1f".format(speeds.max())}, закрашено ${filled * 100 / (WindField.PICTURE_WIDTH * WindField.PICTURE_HEIGHT)} %")
        assertTrue("слишком мало точек ветра: ${speeds.size}", speeds.size > PointGrid.COUNT * 9 / 10)

        val clouds = loader.load(hour, now)
        assertNotNull("CLCT_MOD: нет файла", clouds)
        val k = describe("CLCT_MOD", clouds!!)
        assertTrue("облачность вне 0…1 после нормализации", k.min >= -0.01f && k.max <= 1.01f)

        // Дождь модели: кадр через час (разность двух 15-минутных накоплений), из того же списка папок.
        val rainTime = MapTimeline.floorTo(now, IconD2Rain.Step).plus(Duration.ofHours(1))
        val rain = ModelRainLoader(listings, { url -> get(url) }, decode).load(rainTime, now)
        assertNotNull("TOT_PREC: нет кадра на $rainTime", rain)
        val wet = rain!!.levels.count { it.toInt() != 0 }
        println("LIVE дождь модели на $rainTime из прогона ${rain.run}: закрашено ${wet * 100 / rain.levels.size} % картинки")

        // Точка Ганновера (52,37 с.ш., 9,73 в.д.): число, которое можно сверить с погодой на глаз.
        val gx = (9.73 - celsius.west) / celsius.stepLon
        val gy = (52.37 - celsius.south) / celsius.stepLat
        println("LIVE Ганновер: ${"%.1f".format(CloudRaster.sample(celsius, gx, gy))} °C, ветер u=${"%.1f".format(CloudRaster.sample(wind[0], gx, gy))} v=${"%.1f".format(CloudRaster.sample(wind[1], gx, gy))} м/с")
    }

    /** Радар файлами: последний архив и снимок часовой давности читаются тем же кодом, что в приложении; печатает время. */
    @Test
    fun realRadarArchivesAreUnderstood() {
        assumeTrue("живая проверка: DWD_LIVE=1", System.getenv("DWD_LIVE") == "1")
        val loader = RadarLoader { url, consume -> HttpJson.stream(url, "PogodaApp-CI", "DWD", 16L * 1024 * 1024, 60_000L, consume) }
        val now = MapTimeline.anchor(Instant.now())
        val started = System.nanoTime()
        fun seconds() = "%.1f с".format((System.nanoTime() - started) / 1e9)
        for (minutes in listOf(0L, 60L, 110L, -60L)) {
            val file = loader.load(now.plus(Duration.ofMinutes(minutes)), whole = true)
            assertTrue("радар на $minutes мин: снимка нет", file != null)
            val pixels = RadarComposite.pixels(file!!)
            println("LIVE радар на $minutes мин: ${file.size / 1024} КБ, готов через ${seconds()}, дождь на ${pixels.count { it != 0 } * 1000L / pixels.size / 10.0} % картинки")
        }
    }

    /**
     * Когда DWD выкладывает файлы прогона и сколько они весят: по спискам папок видно время файла и размер. Печатает
     * для каждого поля и последних трёх прогонов: сколько файлов лежит, во сколько лёг первый и последний относительно
     * старта прогона и сколько весят часы 0…5. По этому подбирается [MapPreload.FIRST_CHECK]. Красная, если список
     * прогонов (`.../p/T_2M/r/`) не читается или пуст, или ни одна папка прогона не прочитана: значит, DWD опять сменил
     * раскладку.
     */
    @Test
    fun publicationTimeAndSizeOfRunFiles() {
        assumeTrue("живая проверка: DWD_LIVE=1", System.getenv("DWD_LIVE") == "1")
        val now = Instant.now()
        val runList = IconD2Files.runFolder(now, IconD2Files.TEMPERATURE).substringBefore("/r/") + "/r/"
        val runNames = Regex("href=\"(20[^\"]+)/\"").findAll(String(get(runList), Charsets.UTF_8)).map { it.groupValues[1] }.toList()
        println("LIVE прогоны в $runList: $runNames")
        assertTrue("список прогонов пуст", runNames.isNotEmpty())
        val runs = (0..2).map { MapTimeline.floorTo(now, Duration.ofHours(3)).minus(Duration.ofHours(3L * it)) }
        val row = Regex("href=\"(PT(\\d{3})H(\\d{2})M\\.grib2)\"[^>]*>[^<]*</a>\\s+(\\d\\d-\\w{3}-\\d{4} \\d\\d:\\d\\d(?::\\d\\d)?)\\s+(\\d+)")
        val format = java.time.format.DateTimeFormatter.ofPattern("dd-MMM-yyyy HH:mm[:ss]", java.util.Locale.ENGLISH)
        println("LIVE сейчас $now (UTC), время в списках папок DWD считаем UTC")
        var readable = 0
        for (run in runs) {
            var total = 0L
            for (field in listOf(IconD2Files.TEMPERATURE, IconD2Files.WIND_U, IconD2Files.WIND_V, IconD2Files.CLOUDS, IconD2Files.RAIN)) {
                val folder = IconD2Files.runFolder(run, field)
                val text = try {
                    String(get(folder), Charsets.UTF_8)
                } catch (e: Exception) {
                    println("LIVE прогон $run, $field: папка не читается (${e.message})")
                    continue
                }
                readable++
                val files = row.findAll(text)
                    .map { m ->
                        val minutes = m.groupValues[2].toInt() * 60 + m.groupValues[3].toInt()
                        Triple(minutes, java.time.LocalDateTime.parse(m.groupValues[4], format).toInstant(java.time.ZoneOffset.UTC), m.groupValues[5].toLong())
                    }
                    .sortedBy { it.first }.toList()
                if (files.isEmpty()) {
                    println("LIVE прогон $run, $field: файлов нет, начало списка: ${text.take(200).replace("\n", " ")}")
                    continue
                }
                val first = files.first()
                val last = files.last()
                val upTo5 = files.filter { it.first <= 5 * 60 }.sumOf { it.third }
                total += upTo5
                println(
                    "LIVE прогон $run, $field: файлов ${files.size}, первый лёг через ${Duration.between(run, first.second).toMinutes()} мин, " +
                        "последний (${last.first / 60} ч ${last.first % 60} мин) через ${Duration.between(run, last.second).toMinutes()} мин, " +
                        "один файл ${first.third / 1024} КБ, часы 0…5 вместе ${upTo5 / 1024} КБ",
                )
            }
            println("LIVE прогон $run: поля для шкалы, часы 0…5 всего ${total / 1024 / 1024} МБ")
        }
        assertTrue("ни одна папка прогона не прочитана", readable > 0)
    }
}
