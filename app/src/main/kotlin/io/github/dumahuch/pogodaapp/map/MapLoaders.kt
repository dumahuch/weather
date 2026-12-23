package io.github.dumahuch.pogodaapp.map

import io.github.dumahuch.pogodaapp.weather.ForecastException
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import kotlin.concurrent.thread

/**
 * Кадр дождя: снимок радара файлом, картинка PNG в стиле DWD (ICON-EU и запасной радар, цвета меняет [RainPalette]), уровни дождя ICON-D2
 * ([RainPalette.levelOf], сжатые [LevelPacking]) либо данных на это время нет.
 */
sealed interface RainResult {
    class Image(val png: ByteArray) : RainResult

    /** Снимок радара файлом HDF5 ([RadarComposite]). */
    class Radar(val file: ByteArray) : RainResult

    class Levels(val packed: ByteArray) : RainResult

    data object Missing : RainResult
}

/** Байты кадра радара для диска (файл или картинка); у дождя модели свой диск, null. */
internal fun RainResult.stored(): ByteArray? = when (this) {
    is RainResult.Image -> png
    is RainResult.Radar -> file
    is RainResult.Levels, RainResult.Missing -> null
}

/** Кадр радара из байтов [stored]. */
internal fun storedRadar(bytes: ByteArray): RainResult = if (DwdWms.isPng(bytes)) RainResult.Image(bytes) else RainResult.Radar(bytes)

/**
 * Загрузка кадра дождя. Радар берётся файлом ([radarFile]: время и можно ли качать весь архив), а если его там нет или он
 * не прочитался, картинкой DWD, как до 0.9.2; причина идёт в [log]. До 2 часов вперёд радар, дальше модель ICON-EU по часам ([MapTimeline.fromRadar]);
 * она нужна только там, где нет ICON-D2 ([ModelRainLoader]). Ответ без картинки
 * (сервер вернул XML с ошибкой: на это время нет прогона или кадра) значит, что данных нет. Ошибка сети уходит наверх
 * исключением из [fetch]. Загрузки разных кадров идут одновременно, каждая со своим запросом.
 */
class RainLoader(
    private val radarFile: (time: Instant, whole: Boolean) -> ByteArray? = { _, _ -> null },
    private val log: (String) -> Unit = {},
    private val fetch: (url: String) -> ByteArray,
) {

    private class Recent(val fetched: Instant, val result: RainResult)

    /**
     * Недавние кадры ICON-EU: у четырёх 15-минутных кадров часа он один, запрос на него уходит один раз в [RecentLife].
     */
    private val recent = object : LinkedHashMap<String, Recent>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Recent>?): Boolean = size > RECENT
    }
    private val locks = HashMap<String, Any>()

    fun load(time: Instant, now: Instant, whole: Boolean = false): RainResult {
        val source = if (MapTimeline.fromRadar(time, now)) RainSource.Radar else RainSource.Model
        val frame = if (source == RainSource.Radar) MapTimeline.radarFrame(time) else MapTimeline.modelRainFrame(time)
        val url = DwdWms.mapUrl(source, frame)
        if (source == RainSource.Radar) return fromFile(frame, whole) ?: fetchFrame(url)
        val lock = synchronized(locks) { locks.getOrPut(url) { Any() } }
        return synchronized(lock) {
            val cached = synchronized(recent) { recent[url] }
            if (cached != null && Duration.between(cached.fetched, now).abs() < RecentLife) {
                cached.result
            } else {
                fetchFrame(url).also { result -> synchronized(recent) { recent[url] = Recent(now, result) } }
            }
        }
    }

    private fun fromFile(frame: Instant, whole: Boolean): RainResult? = try {
        radarFile(frame, whole)?.let { file ->
            // Файл не того вида виден сразу, пока ещё есть чем заменить.
            RadarComposite.check(file)
            RainResult.Radar(file)
        }
    } catch (e: Exception) {
        if (e !is MapDataException && e !is IOException && e !is ForecastException) throw e
        log("Радар файлом: ${e.message}")
        null
    }

    private fun fetchFrame(url: String): RainResult {
        val png = fetch(url)
        return if (DwdWms.isPng(png)) RainResult.Image(png) else RainResult.Missing
    }

    private companion object {
        const val RECENT = 8
        val RecentLife: Duration = Duration.ofMinutes(10)
    }
}

/**
 * Загрузка часового поля ICON-D2 (облачность, температура, ветер): список файлов папки прогона показывает, выложен ли
 * нужный час (список держится 10 минут), файл скачивается и переводится в сетку карты [decode] (разбор [Grib2] и
 * [IconGrids]; прогон нужен, чтобы при первой загрузке взять координаты ячеек). Нет ни в одном подходящем прогоне:
 * null. Разные часы грузятся одновременно; список папки общий ([FolderListings]).
 */
class FieldLoader(
    private val listings: FolderListings,
    private val bytes: (url: String) -> ByteArray,
    private val decode: (file: ByteArray, run: Instant) -> LatLonGrid,
) {
    /** Облачность на час (доля 0…1). */
    fun load(hour: Instant, now: Instant): LatLonGrid? =
        loadAll(hour, now, listOf(IconD2Files.CLOUDS))?.first()?.let { CloudRaster.normalize(it) }

    /**
     * Несколько полей на один час из одного и того же прогона (например две составляющие ветра): берётся первый из
     * прогонов [IconD2Files.candidates], где выложены все файлы. Сетки в порядке [fields]; нет такого прогона: null.
     */
    fun loadAll(hour: Instant, now: Instant, fields: List<String>): List<LatLonGrid>? =
        resolve(hour, now, fields)?.let { fetch(it, fields) }

    /**
     * Прогон и час, из которых сейчас берётся [hour] (по спискам папок, без скачивания файлов); null, если нигде не
     * выложен. Недоступная папка одного прогона не мешает взять час из следующего ([listedOnly]).
     */
    fun resolve(hour: Instant, now: Instant, fields: List<String>): IconD2Frame? =
        listedOnly(IconD2Files.candidates(hour, now).asSequence()) { frame ->
            fields.all { field -> published(frame.run, frame.lead, field, now) }
        }.firstOrNull()

    /** Выложен ли в папке поля [field] час прогноза [lead] прогона [run] (по списку папки, без скачивания). */
    fun published(run: Instant, lead: Int, field: String, now: Instant): Boolean =
        IconD2Files.listed(listings.get(IconD2Files.runFolder(run, field), now), IconD2Files.fileName(IconD2Frame(run, lead)))

    /** Скачивает файлы [fields] кадра [frame] (из [resolve]) одновременно и разбирает их; сетки в порядке [fields]. */
    fun fetch(frame: IconD2Frame, fields: List<String>): List<LatLonGrid> {
        val files = fields.map { field ->
            FutureTask { bytes(IconD2Files.runFolder(frame.run, field) + IconD2Files.fileName(frame)) }
        }
        files.drop(1).forEach { task -> thread(name = "map-field") { task.run() } }
        files.first().run()
        return files.map { task ->
            val file = try {
                task.get()
            } catch (e: ExecutionException) {
                throw (e.cause as? Exception) ?: e
            }
            decode(file, frame.run)
        }
    }
}
