package io.github.dumahuch.pogodaapp.data

import io.github.dumahuch.pogodaapp.location.GeoPoint
import io.github.dumahuch.pogodaapp.location.distanceKm
import io.github.dumahuch.pogodaapp.weather.Moisture
import io.github.dumahuch.pogodaapp.weather.Reading
import io.github.dumahuch.pogodaapp.weather.StationNow
import io.github.dumahuch.pogodaapp.weather.StationWeather
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import java.util.Locale
import kotlin.math.cos

/**
 * Погодные сводки аэропортов мира (METAR) авиационной службы погоды США: https://aviationweather.gov/data/api/, без ключа, до 100
 * запросов в минуту, со своей подписью запроса. «Сейчас» для мест вне Германии, где станций DWD нет. Служба получает не точку, а
 * округлённый до десятых градуса прямоугольник: точнее ей знать незачем.
 */
class AirportClient(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val userAgent: String = "PogodaApp",
) {
    suspend fun fetchRaw(latitude: Double, longitude: Double): String = withContext(Dispatchers.IO) {
        HttpJson.get(buildUrl(latitude, longitude), userAgent, source = "Aviation Weather Center")
    }

    internal fun buildUrl(latitude: Double, longitude: Double): String {
        val high = REACH_DEGREES
        val wide = REACH_DEGREES / cos(Math.toRadians(latitude)).coerceAtLeast(MIN_COS)
        fun tenth(degrees: Double, limit: Double) = String.format(Locale.ROOT, "%.1f", degrees.coerceIn(-limit, limit))
        val south = tenth(latitude - high, POLE)
        val north = tenth(latitude + high, POLE)
        return "$baseUrl?bbox=$south,${tenth(longitude - wide, DATE_LINE)},$north,${tenth(longitude + wide, DATE_LINE)}&format=json"
    }

    private companion object {
        const val DEFAULT_BASE_URL = "https://aviationweather.gov/api/data/metar"

        /** Около 33 км на север и на юг: дальше аэропорт не нужен. */
        const val REACH_DEGREES = 0.3
        const val MIN_COS = 0.2
        const val POLE = 90.0
        const val DATE_LINE = 180.0
    }
}

/** Разбор списка сводок: берётся ближайший к месту аэропорт. Пустой ответ (аэропортов рядом нет) и повреждённый дают null. */
object AirportParser {
    private const val METERS_IN_KM = 1000.0

    /** Больше этого записей не читается: в прямоугольнике их единицы. */
    private const val MAX_REPORTS = 60

    /** Доля неба по самому плотному слою, %: середины ступеней FEW 1–2, SCT 3–4, BKN 5–7 восьмых. */
    private val COVER = mapOf("CLR" to 0.0, "SKC" to 0.0, "FEW" to 19.0, "SCT" to 44.0, "BKN" to 75.0, "OVC" to 100.0)

    fun parse(json: String, latitude: Double, longitude: Double): StationNow? = if (JsonGuard.tooDeep(json)) null else try {
        val list = JSONArray(json)
        val here = GeoPoint(latitude, longitude)
        (0 until minOf(list.length(), MAX_REPORTS)).mapNotNull { list.optJSONObject(it) }
            .mapNotNull { report ->
                val lat = number(report, "lat") ?: return@mapNotNull null
                val lon = number(report, "lon") ?: return@mapNotNull null
                report to distanceKm(here, GeoPoint(lat, lon)) * METERS_IN_KM
            }
            .sortedBy { it.second }
            .firstNotNullOfOrNull { (report, distance) -> read(report, distance) }
    } catch (e: JSONException) {
        null
    }

    private fun read(report: JSONObject, distanceM: Double): StationNow? {
        val at = number(report, "obsTime")?.toLong()?.let(Instant::ofEpochSecond) ?: return null
        val temperature = number(report, "temp") ?: return null
        val height = number(report, "elev")
        fun <T : Any> reading(value: T?): Reading<T>? = value?.let { Reading(it, distanceM, height) }
        return StationNow(
            at = at,
            name = (report.opt("icaoId") as? String)?.take(4),
            airport = true,
            weather = reading(weatherOf(report.opt("wxString") as? String, report)),
            temperatureC = reading(temperature),
            humidity = reading(number(report, "dewp")?.let { Moisture.humidity(temperature, it) }),
            pressureHpa = reading(number(report, "slp") ?: number(report, "altim")),
            coverPercent = reading(COVER[report.opt("cover")]),
        )
    }

    /**
     * Группы погоды сводки: «-DZ», «+SHRA», «FG», «VCSH». Рядом с аэропортом (VC) не считается. Пустая строка значит «ничего нет»,
     * только если сводка полная: у автомата без датчика погоды в тексте стоит «//».
     */
    private fun weatherOf(groups: String?, report: JSONObject): StationWeather? {
        val codes = groups.orEmpty().split(' ').filter { it.isNotEmpty() && !it.startsWith("VC") }
        fun any(vararg parts: String) = codes.any { group -> parts.any { it in group } }
        return when {
            any("TS") -> StationWeather.Storm
            any("SN", "SG", "PL", "IC") -> if (any("RA", "DZ")) StationWeather.Sleet else StationWeather.Snow
            any("GR", "GS") -> StationWeather.Hail
            any("RA", "UP") -> StationWeather.Rain
            any("DZ") -> StationWeather.Drizzle
            codes.any { it == "FG" || it == "FZFG" } -> StationWeather.Fog
            " // " in (report.opt("rawOb") as? String).orEmpty() -> null
            else -> StationWeather.Dry
        }
    }

    private fun number(obj: JSONObject, key: String): Double? = (obj.opt(key) as? Number)?.toDouble()?.takeIf { it.isFinite() }
}
