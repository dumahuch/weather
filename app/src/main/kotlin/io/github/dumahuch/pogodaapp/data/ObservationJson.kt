package io.github.dumahuch.pogodaapp.data

import io.github.dumahuch.pogodaapp.weather.Observation
import io.github.dumahuch.pogodaapp.weather.RadarFrame
import io.github.dumahuch.pogodaapp.weather.Reading
import io.github.dumahuch.pogodaapp.weather.StationNow
import io.github.dumahuch.pogodaapp.weather.StationWeather
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.Instant

/** Последнее наблюдение короткой записью в памяти телефона: виджет и уведомления показываются и без сети. */
object ObservationJson {

    fun encode(seen: Observation): String = JSONObject().apply {
        put("lat", seen.latitude)
        put("lon", seen.longitude)
        put("at", seen.at.epochSecond)
        seen.radar?.let { frames -> put("radar", JSONArray(frames.map { JSONArray(listOf(it.time.epochSecond, it.mmPerHour)) })) }
        seen.station?.let { put("station", station(it)) }
    }.toString()

    private fun station(station: StationNow) = JSONObject().apply {
        put("at", station.at.epochSecond)
        putOpt("name", station.name)
        put("airport", station.airport)
        station.weather?.let { put("weather", reading(it, it.value.name)) }
        fields(station).forEach { (key, value) -> value?.let { put(key, reading(it, it.value)) } }
    }

    private fun fields(s: StationNow) = listOf(
        "t" to s.temperatureC, "rh" to s.humidity, "p" to s.pressureHpa, "cover" to s.coverPercent, "vis" to s.visibilityM,
        "r10" to s.rain10Mm, "r60" to s.rain60Mm,
    )

    private fun reading(reading: Reading<*>, value: Any) = JSONObject().put("v", value).putOpt("d", reading.distanceM).putOpt("h", reading.heightM)

    /** Запись [encode]; null, если её нет, она испорчена или прежнего вида (до 0.9.3): она живёт минуты, переводить незачем. */
    fun decode(text: String?): Observation? = try {
        text?.let(::JSONObject)?.let { root ->
            Observation(
                latitude = root.getDouble("lat"),
                longitude = root.getDouble("lon"),
                at = Instant.ofEpochSecond(root.getLong("at")),
                station = root.optJSONObject("station")?.let(::stationOf),
                radar = root.optJSONArray("radar")?.let { list ->
                    (0 until list.length()).map { list.getJSONArray(it) }.map { RadarFrame(Instant.ofEpochSecond(it.getLong(0)), it.getDouble(1)) }
                },
            )
        }
    } catch (e: JSONException) {
        null
    }

    private fun stationOf(json: JSONObject): StationNow {
        fun number(key: String): Reading<Double>? = json.optJSONObject(key)?.let { Reading(it.getDouble("v"), it.numberOrNull("d"), it.numberOrNull("h")) }
        return StationNow(
            at = Instant.ofEpochSecond(json.getLong("at")),
            name = json.opt("name") as? String,
            airport = json.optBoolean("airport"),
            weather = json.optJSONObject("weather")?.let { seen ->
                StationWeather.entries.firstOrNull { it.name == seen.opt("v") }?.let { Reading(it, seen.numberOrNull("d"), seen.numberOrNull("h")) }
            },
            temperatureC = number("t"),
            humidity = number("rh"),
            pressureHpa = number("p"),
            coverPercent = number("cover"),
            visibilityM = number("vis"),
            rain10Mm = number("r10"),
            rain60Mm = number("r60"),
        )
    }

    private fun JSONObject.numberOrNull(key: String): Double? = if (isNull(key)) null else getDouble(key)
}
