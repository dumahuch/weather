package io.github.dumahuch.pogodaapp.launch

import java.net.URL
import java.time.Instant
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos

/** Выдуманная, но правдоподобная погода Берлина для [StoreShots]: сцена `rain`, `sunset`, `snow` или `day`. */
internal class StoreWeather(private val scene: String) {
    private val zone = ZoneId.of("Europe/Berlin")
    private val now = Instant.now()
    private val day = now.atZone(zone).toLocalDate()
    private val midnight = day.atStartOfDay(zone).toEpochSecond()
    private val nowHour = ((now.epochSecond - midnight) / 3600).toInt()

    /** Самая низкая и самая высокая температура сегодня. */
    private val range = when (scene) {
        "snow" -> -9.0 to -3.0
        "sunset" -> 7.0 to 19.0
        "rain" -> 6.0 to 14.0
        else -> 7.0 to 17.0
    }

    /** Код ВМО на сегодня. */
    private val today = when (scene) {
        "snow" -> 73
        "sunset" -> 1
        "rain" -> 63
        else -> 2
    }

    /** Коды, прибавки к температуре и вода по дням после сегодняшнего: обычная неделя, где что-то меняется. */
    private val codes = intArrayOf(3, 61, 80, 2, 0, 1, 3, 63, 95, 2, 1, 3, 61, 2)
    private val shifts = doubleArrayOf(-1.0, -3.0, -2.0, 1.0, 3.0, 5.0, 4.0, 0.0, 2.0, 1.0, 2.0, 0.0, -2.0, -1.0)

    fun answer(url: URL): String? = when {
        url.host == "api.open-meteo.com" -> forecast()
        url.host == "air-quality-api.open-meteo.com" -> air()
        url.host == "opendata.dwd.de" && url.path.endsWith("s31fg.json") -> pollen()
        url.path == "/alerts" -> """{"alerts":[],"location":{"name":"Berlin"}}"""
        else -> null
    }

    private fun code(d: Int) = if (d == 0) today else if (scene == "snow") SNOWY[d % SNOWY.size] else codes[(d - 1) % codes.size]
    private fun shift(d: Int) = if (d == 0) 0.0 else shifts[(d - 1) % shifts.size]

    /** Суточный ход: минимум в пять утра, максимум в три дня. */
    private fun temperature(i: Int): Double {
        val hour = i % 24
        val warmth = if (hour in 5..15) (1 - cos((hour - 5) / 10.0 * PI)) / 2 else (1 + cos(((hour - 15 + 24) % 24) / 14.0 * PI)) / 2
        return Math.round((range.first + (range.second - range.first) * warmth + shift(i / 24)) * 10) / 10.0
    }

    private fun water(i: Int): Double {
        val code = code(i / 24)
        if (code < 51) return 0.0
        if (i / 24 == 0 && scene == "rain") return RAIN_HOURS[Math.floorMod(i - nowHour, RAIN_HOURS.size)]
        if (i / 24 == 0 && scene == "snow") return SNOW_HOURS[Math.floorMod(i - nowHour, SNOW_HOURS.size)]
        return if (i % 24 in 9..17) SHOWERS[i % SHOWERS.size] else 0.0
    }

    private fun hourCode(i: Int): Int {
        val code = code(i / 24)
        return if (code >= 51 && water(i) == 0.0) 3 else code
    }

    private fun cloud(i: Int) = when (code(i / 24)) {
        0 -> 5
        1 -> 20
        2 -> 50
        else -> 90
    }

    private fun forecast(): String {
        val hours = 0 until 15 * 24
        val days = 0 until 15
        fun hourly(value: (Int) -> Any) = hours.joinToString(",", "[", "]") { value(it).toString() }
        fun daily(value: (Int) -> Any) = days.joinToString(",", "[", "]") { value(it).toString() }
        fun at(d: Int, hour: Int, minute: Int) = day.plusDays(d.toLong()).atTime(hour, minute).atZone(zone).toEpochSecond()
        val winter = scene == "snow"
        val dayWater: (Int) -> Double = { d -> Math.round((d * 24 until d * 24 + 24).sumOf(::water) * 10) / 10.0 }
        val hourFields = mapOf<String, (Int) -> Any>(
            "time" to { midnight + it * 3600L },
            "temperature_2m" to ::temperature,
            "weather_code" to ::hourCode,
            "precipitation" to ::water,
            "is_day" to { if (it % 24 in (if (winter) 9..15 else 6..19)) 1 else 0 },
            "relative_humidity_2m" to { if (water(it) > 0) 88 else 62 - (it % 24 - 4).coerceIn(0, 12) },
            "pressure_msl" to { 1012.0 + (it - nowHour).coerceIn(-12, 48) / 6.0 },
            "visibility" to { if (water(it) > 0) 9000.0 else 30000.0 },
            "wind_speed_10m" to { 9 + it % 7 },
            "wind_direction_10m" to { 250 + it % 5 * 6 },
            "wind_gusts_10m" to { 22 + it % 9 * 2 },
            "uv_index" to { if (winter || it % 24 !in 8..18) 0.0 else Math.round((8 - kotlin.math.abs(it % 24 - 13)).coerceAtLeast(0) * 5.0) / 10.0 },
            "dew_point_2m" to { temperature(it) - if (water(it) > 0) 2 else 7 },
            "cloud_cover_low" to { cloud(it) * 6 / 10 },
            "cloud_cover_mid" to { cloud(it) * 4 / 10 },
            "cloud_cover_high" to { if (code(it / 24) == 1) 45 else cloud(it) * 3 / 10 },
            "cloud_cover" to ::cloud,
            "precipitation_probability" to { if (water(it) > 0) 85 else 10 },
            "snowfall" to { if (hourCode(it) in 71..77) water(it) * 0.7 else 0.0 },
            "snow_depth" to { if (winter) 0.08 else 0.0 },
        )
        val dayFields = mapOf<String, (Int) -> Any>(
            "time" to { day.plusDays(it.toLong()).atStartOfDay(zone).toEpochSecond() },
            "weather_code" to ::code,
            "temperature_2m_max" to { d -> (d * 24 until d * 24 + 24).maxOf(::temperature) },
            "temperature_2m_min" to { d -> (d * 24 until d * 24 + 24).minOf(::temperature) },
            "precipitation_sum" to dayWater,
            "precipitation_probability_max" to { if (dayWater(it) > 0) 85 else 10 },
            "wind_speed_10m_max" to { 15 + it % 4 * 3 },
            "wind_gusts_10m_max" to { 34 + it % 5 * 4 },
            "uv_index_max" to { if (winter) 0.6 else 4.0 },
            "sunrise" to { if (winter) at(it, 8, 11) - it * 60L else at(it, 6, 6) - it * 120L },
            "sunset" to { if (winter) at(it, 16, 22) + it * 90L else at(it, 20, 6) + it * 100L },
        )
        val current = """"time":${now.epochSecond / 900 * 900},"interval":900,"temperature_2m":${temperature(nowHour)},""" +
            """"precipitation":${water(nowHour) / 4},"relative_humidity_2m":${if (water(nowHour) > 0) 88 else 55},"wind_speed_10m":12,""" +
            """"weather_code":${hourCode(nowHour)},"is_day":${if (scene == "snow") 0 else 1},"cloud_cover":${cloud(nowHour)}"""
        val offset = zone.rules.getOffset(now).totalSeconds
        return """{"timezone":"Europe/Berlin","utc_offset_seconds":$offset,"current":{$current},""" +
            """"hourly":{${hourFields.entries.joinToString(",") { (k, v) -> "\"$k\":${hourly(v)}" }}},""" +
            """"daily":{${dayFields.entries.joinToString(",") { (k, v) -> "\"$k\":${daily(v)}" }}}}"""
    }

    private fun air(): String {
        val hours = 0 until 5 * 24
        fun list(value: (Int) -> Any) = hours.joinToString(",", "[", "]") { value(it).toString() }
        return """{"hourly":{"time":${list { midnight + it * 3600L }},"european_aqi":${list { 28 + it % 9 }},""" +
            """"pm2_5":${list { 7 + it % 4 }},"pm10":${list { 14 + it % 6 }},"nitrogen_dioxide":${list { 12 + it % 8 }},""" +
            """"ozone":${list { 66 + it % 10 }},"sulphur_dioxide":${list { 2 }}}}"""
    }

    /** Весна: цветут берёза и ясень. Берлин в файле DWD это район 50 без частей. */
    private fun pollen(): String {
        val levels = mapOf("Hasel" to "0", "Erle" to "0-1", "Esche" to "2", "Birke" to "2-3", "Graeser" to "0", "Roggen" to "0", "Beifuss" to "0", "Ambrosia" to "0")
        val all = levels.entries.joinToString(",") { (kind, level) -> """"$kind":{"today":"$level","tomorrow":"$level","dayafter_to":"$level"}""" }
        return """{"last_update":"$day 11:00 Uhr","content":[{"region_id":50,"partregion_id":-1,"Pollen":{$all}}]}"""
    }

    private companion object {
        val RAIN_HOURS = doubleArrayOf(1.8, 2.4, 1.6, 0.9, 0.4, 0.2, 0.0, 0.0, 0.3, 0.7, 1.1, 0.5)
        val SNOW_HOURS = doubleArrayOf(0.8, 1.1, 0.9, 0.6, 0.4, 0.2, 0.2, 0.0, 0.0, 0.3, 0.5, 0.4)
        val SHOWERS = doubleArrayOf(0.4, 0.9, 1.3, 0.6, 0.0, 0.2, 0.7)
        val SNOWY = intArrayOf(73, 3, 71, 2, 3, 71, 1)
    }
}
