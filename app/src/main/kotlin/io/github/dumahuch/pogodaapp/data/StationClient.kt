package io.github.dumahuch.pogodaapp.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/**
 * Что сейчас видит ближайшая метеостанция DWD: облачность (%), средний ветер за 10 минут (км/ч), время записи и расстояние
 * до станции (м), видимость (м), осадки по осадкомеру за последние 10 и 60 минут (мм). Любое значение может отсутствовать:
 * не каждая автоматическая станция меряет облачность или осадки.
 */
data class StationNow(
    val coverPercent: Double?,
    val windKmh: Double?,
    val at: Instant,
    val distanceM: Double?,
    val visibilityM: Double? = null,
    val rain10Mm: Double? = null,
    val rain60Mm: Double? = null,
)

/**
 * Текущая погода на станциях DWD через Bright Sky (https://api.brightsky.dev/current_weather, описание:
 * https://api.brightsky.dev/openapi.json): наблюдения SYNOP за последние полтора часа, сведённые в одну запись.
 * Станция не дальше [MAX_DIST_M]; единицы СИ (ветер в м/с), чтобы не гадать с единицами набора DWD. Ключа не нужно, к данным
 * применяются условия DWD, как у радара.
 */
class BrightSkyStationClient(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val userAgent: String = "PogodaApp",
) {
    suspend fun fetchRaw(latitude: Double, longitude: Double): String = withContext(Dispatchers.IO) {
        HttpJson.get(buildUrl(latitude, longitude), userAgent, source = "Bright Sky")
    }

    internal fun buildUrl(latitude: Double, longitude: Double): String =
        "$baseUrl?lat=${Coordinates.param(latitude)}&lon=${Coordinates.param(longitude)}&max_dist=$MAX_DIST_M&units=si&tz=UTC"

    companion object {
        const val DEFAULT_BASE_URL = "https://api.brightsky.dev/current_weather"
        const val MAX_DIST_M = 30_000
    }
}

/** Разбор ответа `/current_weather`: `{"weather":{…},"sources":[{"distance":…},…]}`. Повреждённый ответ даёт null. */
object StationParser {

    private const val MS_TO_KMH = 3.6

    fun parse(json: String): StationNow? = if (JsonGuard.tooDeep(json)) null else try {
        val root = JSONObject(json)
        val weather = root.getJSONObject("weather")
        val at = (weather.opt("timestamp") as? String)?.let(::timeOf)
        if (at == null) {
            null
        } else {
            val source = weather.opt("source_id")
            val sources = root.optJSONArray("sources")
            var distance: Double? = null
            if (sources != null) {
                for (i in 0 until sources.length()) {
                    val s = sources.optJSONObject(i) ?: continue
                    if (distance == null || s.opt("id") == source) distance = number(s, "distance")
                }
            }
            StationNow(
                coverPercent = number(weather, "cloud_cover")?.coerceIn(0.0, 100.0),
                windKmh = number(weather, "wind_speed_10")?.let { (it * MS_TO_KMH).coerceAtLeast(0.0) },
                at = at,
                distanceM = distance,
                visibilityM = number(weather, "visibility")?.takeIf { it >= 0 },
                rain10Mm = number(weather, "precipitation_10")?.takeIf { it >= 0 },
                rain60Mm = number(weather, "precipitation_60")?.takeIf { it >= 0 },
            )
        }
    } catch (e: JSONException) {
        null
    }

    private fun number(obj: JSONObject, key: String): Double? =
        (obj.opt(key) as? Number)?.toDouble()?.takeIf { it.isFinite() }

    private fun timeOf(text: String): Instant? = try {
        OffsetDateTime.parse(text).toInstant()
    } catch (e: DateTimeParseException) {
        null
    }
}
