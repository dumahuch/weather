package io.github.dumahuch.pogodaapp.map

import java.net.URLEncoder
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Откуда берётся дождь на выбранное время. */
enum class RainSource(val layer: String) {
    /** Радар DWD, мм/ч, шаг 5 минут, прогноз на 2 часа. */
    Radar("Niederschlagsradar"),

    /** Модель ICON-EU, сумма осадков за час (мм), дальше 2 часов. */
    Model("Icon-eu_reg00625_fd_sl_TOTPREC01H"),
}

/**
 * Карта осадков с сервера DWD (WMS, https://maps.dwd.de/geoserver/dwd/wms): одна картинка PNG на всю область
 * [MapArea.Overlay] в проекции карты, в стиле самого DWD. Свои стили сервер запрещает («Dynamic style usage is
 * forbidden», проверено 12.11.2026), поэтому цвета ступеней меняет на телефоне [RainPalette].
 */
object DwdWms {
    private const val BASE = "https://maps.dwd.de/geoserver/dwd/wms"

    private val TimeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

    fun mapUrl(source: RainSource, time: Instant, width: Int = MapArea.RAIN_WIDTH): String {
        val box = MapArea.Overlay
        val bbox = listOf(Mercator.x(box.west), Mercator.y(box.south), Mercator.x(box.east), Mercator.y(box.north))
            .joinToString(",") { String.format(Locale.ROOT, "%.1f", it) }
        val params = linkedMapOf(
            "SERVICE" to "WMS",
            "VERSION" to "1.3.0",
            "REQUEST" to "GetMap",
            "LAYERS" to source.layer,
            "STYLES" to "",
            "CRS" to "EPSG:3857",
            "BBOX" to bbox,
            "WIDTH" to width.toString(),
            "HEIGHT" to MapArea.heightFor(width).toString(),
            "FORMAT" to "image/png",
            "TRANSPARENT" to "TRUE",
            "EXCEPTIONS" to "XML",
            "TIME" to TimeFormat.format(time),
        )
        return BASE + "?" + params.entries.joinToString("&") { (k, v) -> k + "=" + encode(v) }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8).replace("+", "%20")

    /** Истина, если ответ это картинка PNG (а не сообщение об ошибке в XML). */
    fun isPng(bytes: ByteArray): Boolean =
        bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'N'.code.toByte() && bytes[3] == 'G'.code.toByte()
}

/** Прогон модели ICON-D2: время начала (каждые 3 часа) и номер часа прогноза. */
data class IconD2Frame(val run: Instant, val lead: Int)

/**
 * Файлы ICON-D2 на открытом сервере DWD с 03.12.2026: `https://opendata.dwd.de/weather/nwp/v1/m/icon-d2/p/<ПОЛЕ>/r/
 * <прогон>/s/PT<ччч>H<мм>M.grib2`, одно поле на родной сетке на файл, без bzip2 (разбор: [Grib2], на карту: [IconRegrid]).
 * В папке `r/` лежат последние 8 прогонов (сутки), в папке прогона файлы на каждый час до 48-го, у осадков ещё и на
 * :15, :30, :45. Двоеточие в имени папки прогона сервер в списке пишет как `%3A`, так же оно и запрашивается. Какие
 * часы уже выложены, видно по списку файлов в папке (проверено 06.12.2026, прогон 18 UTC: файлы часов 0–2 через 44 мин
 * после старта, весь прогон через 65 мин).
 */
object IconD2Files {
    private const val BASE = "https://opendata.dwd.de/weather/nwp/v1/m/icon-d2/p/"
    private val RunStep: Duration = Duration.ofHours(3)

    /**
     * Сколько часов вперёд считает прогон: 06.12.2026 у всех прогонов файлы до PT048H00M. Есть ли нужный час на самом
     * деле, проверяет список папки ([listed]).
     */
    const val MAX_LEAD = 48
    private const val LONG_RUN_HOUR = 3

    /** Поля ICON-D2: имя папки поля на сервере. */
    const val CLOUDS = "CLCT_MOD"
    const val TEMPERATURE = "T_2M"
    const val WIND_U = "U_10M"
    const val WIND_V = "V_10M"
    const val RAIN = "TOT_PREC"

    /** Широты и долготы центров ячеек сетки (в градусах), один файл на прогон (`PT000H00M`). */
    const val LATITUDES = "CLAT"
    const val LONGITUDES = "CLON"

    /** Сколько прогонов назад пробовать, если последний ещё не выложен. */
    private const val RUNS_BACK = 3

    private val RunStamp: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH'%3A'mm").withZone(ZoneOffset.UTC)

    fun runFolder(run: Instant, field: String = CLOUDS): String = BASE + field + "/r/" + RunStamp.format(run) + "/s/"

    /** Имя файла на [minutes] минут после старта прогона: `PT003H15M.grib2`. */
    fun stepName(minutes: Long): String = String.format(Locale.ROOT, "PT%03dH%02dM.grib2", minutes / 60, minutes % 60)

    fun fileName(frame: IconD2Frame): String = stepName(frame.lead * 60L)

    /** Есть ли в списке папки (HTML сервера) файл [name]. */
    fun listed(listing: String, name: String): Boolean = listing.contains("href=\"$name\"")

    /**
     * Прогоны, из которых можно взять час [hour], от лучшего к худшему: для прошедших часов ближайший прогон до этого
     * часа (короткий срок прогноза точнее), для будущих последний начавшийся прогон и до [RUNS_BACK] более ранних;
     * в конце последний прогон 03 UTC (раньше он один считал дальше 27 часов; оставлен как запасной). Кадр попадает
     * в список, только если час в пределах срока своего прогона.
     */
    fun candidates(hour: Instant, now: Instant): List<IconD2Frame> {
        val base = if (hour.isBefore(now)) hour else now
        val latest = MapTimeline.floorTo(base, RunStep)
        val runs = (0..RUNS_BACK).map { back -> latest.minus(RunStep.multipliedBy(back.toLong())) }.toMutableList()
        val dayStart = MapTimeline.floorTo(base, Duration.ofDays(1))
        var long = dayStart.plus(Duration.ofHours(LONG_RUN_HOUR.toLong()))
        if (long.isAfter(base)) long = long.minus(Duration.ofDays(1))
        if (long !in runs) runs += long
        return runs.mapNotNull { run ->
            val lead = Duration.between(run, hour).toHours()
            if (lead in 0..MAX_LEAD.toLong()) IconD2Frame(run, lead.toInt()) else null
        }
    }
}
