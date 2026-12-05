package io.github.dumahuch.pogodaapp.map

import io.github.dumahuch.pogodaapp.data.Bzip2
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
 * Живая проверка настоящих файлов DWD: скачивает свежие `t_2m`, `u_10m`, `v_10m` и `clct_mod` ICON-D2 и прогоняет их
 * через наш разбор. Без сети и без `DWD_LIVE=1` пропускается (обычные тесты в сеть не ходят); в сборке на GitHub
 * запускается отдельным шагом, который не блокирует слияние. Нужна после 0.8.36: тогда новый источник вышел без
 * проверки на настоящем файле и не заработал.
 */
class LiveDwdFilesTest {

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
        assertEquals("$name: сетка по долготе", 1215, grid.columns)
        assertEquals("$name: сетка по широте", 746, grid.rows)
        assertEquals("$name: шаг", 0.02, grid.stepLon, 1e-9)
        return s
    }

    @Test
    fun realTemperatureWindAndCloudFilesAreUnderstood() {
        assumeTrue("живая проверка: DWD_LIVE=1", System.getenv("DWD_LIVE") == "1")
        val now = Instant.now()
        val hour = MapTimeline.floorTo(now, Duration.ofHours(1))
        val loader = FieldLoader(
            listings = FolderListings { url -> String(get(url), Charsets.UTF_8) },
            bytes = { url -> get(url) },
            unpack = Bzip2::unpack,
        )
        println("LIVE час $hour, сейчас $now, прогоны ${IconD2Files.candidates(hour, now).map { it.run.toString() + "+" + it.lead }}")

        val temperature = loader.loadAll(hour, now, listOf(IconD2Files.TEMPERATURE))
        assertNotNull("t_2m: нет файла ни в одном прогоне", temperature)
        val t = describe("t_2m", temperature!!.first())
        // Кельвины: от −45 до +50 °C это 228…323 К; в градусах от −45 до 50.
        assertTrue("t_2m: значения не похожи на температуру (${t.min}…${t.max})", t.min > -60f && t.max < 330f && t.max - t.min > 3f)
        val celsius = TemperatureField.celsius(temperature.first())
        val c = stats(celsius)
        println("LIVE t_2m в градусах: min ${c.min}, max ${c.max}, среднее ${"%.2f".format(c.mean)}")
        assertTrue("t_2m: после пересчёта не градусы Цельсия", c.min > -50f && c.max < 55f)
        val frame = TemperatureField.encode(temperature.first())
        val json = TemperatureField.numbersJson(frame)
        val numbers = json.split("\"Feature\"").size - 1
        println("LIVE чисел температуры на карте: $numbers из ${PointGrid.COUNT}, первая пара значков ${json.take(160)}")
        assertTrue("слишком мало чисел температуры: $numbers", numbers > PointGrid.COUNT * 9 / 10)

        val wind = loader.loadAll(hour, now, listOf(IconD2Files.WIND_U, IconD2Files.WIND_V))
        assertNotNull("u_10m и v_10m: нет общего прогона", wind)
        val u = describe("u_10m", wind!![0])
        val v = describe("v_10m", wind[1])
        for (s in listOf(u, v)) {
            assertTrue("ветер: значения не похожи на м/с (${s.min}…${s.max})", abs(s.min) < 90f && abs(s.max) < 90f && s.spread > 0.05)
        }
        val windFrame = WindField.encode(wind[0], wind[1])
        val speeds = (0 until PointGrid.COUNT).mapNotNull { WindField.at(windFrame, it)?.first }
        val filled = WindField.pixels(windFrame).count { it != 0 }
        println("LIVE точек ветра: ${speeds.size}, сила км/ч: среднее ${"%.1f".format(speeds.average())}, наибольшая ${"%.1f".format(speeds.max())}, закрашено ${filled * 100 / (WindField.PICTURE_WIDTH * WindField.PICTURE_HEIGHT)} %")
        assertTrue("слишком мало точек ветра: ${speeds.size}", speeds.size > PointGrid.COUNT * 9 / 10)

        val clouds = loader.load(hour, now)
        assertNotNull("clct_mod: нет файла", clouds)
        val k = describe("clct_mod", clouds!!)
        assertTrue("облачность вне 0…1 после нормализации", k.min >= -0.01f && k.max <= 1.01f)

        // Точка Ганновера (52,37 с.ш., 9,73 в.д.): число, которое можно сверить с погодой на глаз.
        val gx = (9.73 - celsius.west) / celsius.stepLon
        val gy = (52.37 - celsius.south) / celsius.stepLat
        println("LIVE Ганновер: ${"%.1f".format(CloudRaster.sample(celsius, gx, gy))} °C, ветер u=${"%.1f".format(CloudRaster.sample(wind[0], gx, gy))} v=${"%.1f".format(CloudRaster.sample(wind[1], gx, gy))} м/с")
    }

    /**
     * Когда DWD выкладывает файлы прогона и сколько они весят (0.8.151): по спискам папок видно время файла и размер.
     * Печатает для каждого поля и последних двух прогонов: сколько файлов лежит, во сколько лёг первый и последний
     * относительно старта прогона и сколько весят все файлы вместе. По этому подбираются [MapPreload.FIRST_CHECK] и оценка
     * «около 15 МБ за прогон». Ничего не утверждает, кроме того, что список не пуст.
     */
    @Test
    fun publicationTimeAndSizeOfRunFiles() {
        assumeTrue("живая проверка: DWD_LIVE=1", System.getenv("DWD_LIVE") == "1")
        val now = Instant.now()
        val runs = (0..2).map { MapTimeline.floorTo(now, Duration.ofHours(3)).minus(Duration.ofHours(3L * it)) }
        val row = Regex("href=\"([^\"]+)\"[^>]*>[^<]*</a>\\s+(\\d\\d-\\w{3}-\\d{4} \\d\\d:\\d\\d)\\s+(\\d+)")
        val format = java.time.format.DateTimeFormatter.ofPattern("dd-MMM-yyyy HH:mm", java.util.Locale.ENGLISH)
        println("LIVE сейчас $now (UTC), время в списках папок DWD считаем UTC")
        for (run in runs) {
            val stamp = java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHH").withZone(java.time.ZoneOffset.UTC).format(run)
            var total = 0L
            for (field in listOf(IconD2Files.TEMPERATURE, IconD2Files.WIND_U, IconD2Files.WIND_V, IconD2Files.CLOUDS, "tot_prec")) {
                val folder = if (field == "tot_prec") IconD2Rain.folder(run) else IconD2Files.runFolder(run, field)
                val text = try {
                    String(get(folder), Charsets.UTF_8)
                } catch (e: Exception) {
                    println("LIVE прогон $run, $field: папка не читается (${e.message})")
                    continue
                }
                val files = row.findAll(text)
                    .filter { "_${stamp}_" in it.groupValues[1] }
                    .map { Triple(it.groupValues[1].substringAfter("${stamp}_").take(3).toInt(), java.time.LocalDateTime.parse(it.groupValues[2], format).toInstant(java.time.ZoneOffset.UTC), it.groupValues[3].toLong()) }
                    .sortedBy { it.first }.toList()
                if (files.isEmpty()) {
                    println("LIVE прогон $run, $field: файлов нет, начало списка: ${text.take(200).replace("\n", " ")}")
                    continue
                }
                val first = files.first()
                val last = files.last()
                val upTo5 = files.filter { it.first <= 5 }.sumOf { it.third }
                total += upTo5
                println(
                    "LIVE прогон $run, $field: файлов ${files.size}, первый (час ${first.first}) лёг через ${Duration.between(run, first.second).toMinutes()} мин, " +
                        "последний (час ${last.first}) через ${Duration.between(run, last.second).toMinutes()} мин, один файл ${first.third / 1024} КБ, часы 0…5 вместе ${upTo5 / 1024} КБ",
                )
            }
            println("LIVE прогон $run: поля для шкалы, часы 0…5 всего ${total / 1024 / 1024} МБ")
        }
    }
}
