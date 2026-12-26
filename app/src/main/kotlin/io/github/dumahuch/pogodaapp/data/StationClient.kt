package io.github.dumahuch.pogodaapp.data

import io.github.dumahuch.pogodaapp.weather.Reading
import io.github.dumahuch.pogodaapp.weather.StationNow
import io.github.dumahuch.pogodaapp.weather.StationWeather
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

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

/**
 * Разбор ответа `/current_weather`: `{"weather":{…,"fallback_source_ids":{поле:id}},"sources":[{"id","distance","height"},…]}`.
 * Чего нет у ближайшей станции, сервис берёт у следующей, поэтому у каждого показания своё расстояние (в Ганновере осадкомер в
 * 5,4 км, а температура и облачность в 11,1). Повреждённый ответ даёт null.
 */
object StationParser {
    private const val KELVIN = 273.15
    private const val PA_IN_HPA = 100.0

    fun parse(json: String): StationNow? = if (JsonGuard.tooDeep(json)) null else try {
        val root = JSONObject(json)
        val weather = root.getJSONObject("weather")
        (weather.opt("timestamp") as? String)?.let(::timeOf)?.let { read(root, weather, it) }
    } catch (e: JSONException) {
        null
    }

    private fun read(root: JSONObject, weather: JSONObject, at: Instant): StationNow {
        val list = root.optJSONArray("sources")
        val sources = (0 until (list?.length() ?: 0)).mapNotNull { list?.optJSONObject(it) }.associateBy { it.opt("id") }
        val fallback = weather.optJSONObject("fallback_source_ids")
        fun sourceOf(key: String) = sources[fallback?.opt(key) ?: weather.opt("source_id")]
        fun <T> from(key: String, value: T): Reading<T> {
            val source = sourceOf(key)
            return Reading(value, source?.let { number(it, "distance") }, source?.let { number(it, "height") })
        }
        fun reading(key: String, convert: (Double) -> Double? = { it }): Reading<Double>? =
            number(weather, key)?.let(convert)?.let { from(key, it) }
        fun amount(key: String) = reading(key) { value -> value.takeIf { it >= 0 } }
        return StationNow(
            at = at,
            name = (sourceOf("temperature")?.opt("station_name") as? String)?.take(MAX_NAME),
            weather = weatherOf(weather.opt("condition"))?.let { from("condition", it) },
            temperatureC = reading("temperature") { it - KELVIN },
            humidity = reading("relative_humidity") { it.coerceIn(0.0, 100.0) },
            pressureHpa = reading("pressure_msl") { it / PA_IN_HPA },
            coverPercent = reading("cloud_cover") { it.coerceIn(0.0, 100.0) },
            visibilityM = amount("visibility"),
            rain10Mm = amount("precipitation_10"),
            rain60Mm = amount("precipitation_60"),
        )
    }

    private fun weatherOf(condition: Any?): StationWeather? = when (condition) {
        "dry" -> StationWeather.Dry
        "fog" -> StationWeather.Fog
        "rain" -> StationWeather.Rain
        "sleet" -> StationWeather.Sleet
        "snow" -> StationWeather.Snow
        "hail" -> StationWeather.Hail
        "thunderstorm" -> StationWeather.Storm
        else -> null
    }

    private const val MAX_NAME = 60

    private fun number(obj: JSONObject, key: String): Double? =
        (obj.opt(key) as? Number)?.toDouble()?.takeIf { it.isFinite() }

    private fun timeOf(text: String): Instant? = try {
        OffsetDateTime.parse(text).toInstant()
    } catch (e: DateTimeParseException) {
        null
    }
}
