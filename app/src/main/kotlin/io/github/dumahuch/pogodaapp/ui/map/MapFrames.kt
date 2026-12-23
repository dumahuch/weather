package io.github.dumahuch.pogodaapp.ui.map

import io.github.dumahuch.pogodaapp.data.HttpJson
import io.github.dumahuch.pogodaapp.map.FieldLoader
import io.github.dumahuch.pogodaapp.map.FolderListings
import io.github.dumahuch.pogodaapp.map.Grib2
import io.github.dumahuch.pogodaapp.map.IconD2Files
import io.github.dumahuch.pogodaapp.map.IconGrids
import io.github.dumahuch.pogodaapp.map.ModelFrameDisk
import io.github.dumahuch.pogodaapp.map.ModelFrames
import io.github.dumahuch.pogodaapp.map.ModelRainLoader
import io.github.dumahuch.pogodaapp.map.RadarLoader
import io.github.dumahuch.pogodaapp.map.RainLoader
import java.io.File
import java.time.Instant

/**
 * Кадры модели ICON-D2 из файлов DWD (opendata.dwd.de) с диском по прогонам в [root]; один набор загрузчиков, один
 * список папок и одна таблица перевода сетки на всех, кто спрашивает. Строят карта на экране и фоновая подгрузка.
 * Таблица перевода сетки лежит рядом с [root] в своей папке: [ModelFrameDisk] стирает в [root] всё чужое.
 */
fun modelFrames(userAgent: String, root: File, log: (String) -> Unit = {}): ModelFrames {
    val listings = FolderListings { url -> HttpJson.get(url, userAgent, SOURCE) }
    val bytes = { url: String ->
        HttpJson.bytes(url, userAgent, SOURCE, "application/octet-stream", totalTimeoutMs = FILE_TIMEOUT_MS)
    }
    val grids = IconGrids(File(root.parentFile ?: root, GRID_FOLDER)) { run ->
        val first = IconD2Files.stepName(0)
        Grib2.parse(bytes(IconD2Files.runFolder(run, IconD2Files.LATITUDES) + first)) to
            Grib2.parse(bytes(IconD2Files.runFolder(run, IconD2Files.LONGITUDES) + first))
    }
    val decode = { file: ByteArray, run: Instant -> grids.toLatLon(Grib2.parse(file), run) }
    return ModelFrames(
        fields = FieldLoader(listings, bytes, decode),
        rain = ModelRainLoader(listings, bytes, decode),
        disk = ModelFrameDisk(root),
        log = log,
    )
}

/** Кадры дождя: радар файлами DWD, запасным путём и дождь ICON-EU картинкой ([RainLoader]). */
internal fun rainLoader(userAgent: String, log: (String) -> Unit): RainLoader {
    val radar = RadarLoader { url, consume -> HttpJson.stream(url, userAgent, SOURCE, RADAR_BYTES, RADAR_TIMEOUT_MS, consume) }
    return RainLoader(radar::load, log) { url -> HttpJson.bytes(url, userAgent, SOURCE, "image/png", allowClientErrors = true) }
}

private const val SOURCE = "DWD"

/** Архив радара 1,6 МБ в сухую погоду и 4,5 МБ в дождь; предел с запасом на дождь по всей стране. */
private const val RADAR_BYTES = 16L * 1024 * 1024
private const val RADAR_TIMEOUT_MS = 60_000L

private const val GRID_FOLDER = "map-grid"

/** Предел на один файл DWD (до 0,8 МБ): 2 минуты, это около 7 КБ/с, слабее мобильная сеть почти не бывает. */
private const val FILE_TIMEOUT_MS = 120_000L
