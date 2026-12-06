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

private const val SOURCE = "DWD"

private const val GRID_FOLDER = "map-grid"

/** Предел на один файл DWD (до 0,8 МБ): 2 минуты, это около 7 КБ/с, слабее мобильная сеть почти не бывает. */
private const val FILE_TIMEOUT_MS = 120_000L
