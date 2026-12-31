package io.github.dumahuch.pogodaapp.launch

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection
import java.net.URLStreamHandler
import java.net.URLStreamHandlerFactory
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Интернет для запуска приложения в проверке: все адреса https отвечает эта заглушка, наружу ничего не уходит, итог не
 * зависит от сети и настоящей погоды. Отвечает только прогноз, остальные источники «недоступны»: приложение должно
 * работать и так; [weakRainOutside] добавляет станцию и радар. [online] ложь: сети нет совсем.
 */
internal object FakeWeb {
    @Volatile
    var online = true

    /** Код погоды ВМО на все часы и дни. */
    @Volatile
    var weatherCode = 3

    /** Станция и радар DWD отвечают: идёт самый слабый дождь, который радар умеет показать, а в прогнозе его нет. */
    @Volatile
    var weakRainOutside = false

    /** Служба городов отвечает, что такого города нет; иначе она не отвечает вовсе. */
    @Volatile
    var noCities = false

    /** DWD прислал предупреждения всех четырёх уровней. */
    @Volatile
    var warnings = false

    /** Свой ответ на адрес, для снимков магазина ([StoreShots]); null: отвечает заглушка как обычно. */
    @Volatile
    var own: ((URL) -> String?)? = null

    /** Какие адреса спросили. */
    val asked = ConcurrentLinkedQueue<String>()

    /** Ставится один раз на процесс проверки: второй раз Java не разрешает. */
    private val installed: Unit by lazy {
        URL.setURLStreamHandlerFactory(
            URLStreamHandlerFactory { protocol ->
                if (protocol != "https") null else object : URLStreamHandler() {
                    override fun openConnection(url: URL): URLConnection = Reply(url)
                }
            },
        )
    }

    fun install() = installed

    private class Reply(url: URL) : HttpURLConnection(url) {
        private val body: ByteArray by lazy {
            asked += url.host + url.path
            if (!online) throw IOException("no network")
            own?.invoke(url)?.let { return@lazy it.toByteArray() }
            when {
                url.host == "api.open-meteo.com" -> forecast(Instant.now(), weatherCode)
                warnings && url.path == "/alerts" -> warningList(Instant.now())
                noCities && url.host == "geocoding-api.open-meteo.com" -> "{}"
                weakRainOutside && url.path == "/current_weather" -> wetStation(Instant.now())
                weakRainOutside && url.path == "/radar" -> weakRadar(Instant.now())
                else -> throw IOException("this source is down")
            }.toByteArray()
        }

        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getResponseCode(): Int = if (body.isNotEmpty()) 200 else 500
        override fun getInputStream(): InputStream = ByteArrayInputStream(body)
        override fun getContentLengthLong(): Long = body.size.toLong()
    }

    private fun warningList(now: Instant): String {
        val soon = now.plusSeconds(1800)
        val later = now.plusSeconds(7200)
        fun one(id: Int, severity: String, event: String, onset: Instant) = """{"alert_id":"$id","status":"actual",""" +
            """"severity":"$severity","onset":"$onset","expires":"${now.plusSeconds(36_000)}",""" +
            """"event_de":"$event","headline_de":"$event","description_de":"Test"}"""
        return listOf(
            one(1, "extreme", "ORKANBÖEN", now.minusSeconds(600)),
            one(2, "severe", "GEWITTER", soon),
            one(3, "moderate", "DAUERREGEN", later),
            one(4, "minor", "FROST", later),
        ).joinToString(",", """{"alerts":[""", """],"location":{"name":"Hannover"}}""")
    }

    private fun wetStation(now: Instant) = """{"weather":{"source_id":1,"timestamp":"${now.minusSeconds(600)}","condition":"rain",""" +
        """"precipitation_10":0.0,"precipitation_60":0.0,"visibility":4300,"cloud_cover":100,"temperature":281.35},""" +
        """"sources":[{"id":1,"station_name":"Hannover","distance":5400.0}]}"""

    private fun weakRadar(now: Instant): String {
        val first = now.epochSecond / 300 * 300 - 900
        val weak = "[[1,1,1],[1,1,1],[1,1,1]]"
        return (0..27).joinToString(",", """{"radar":[""", "]}") {
            """{"timestamp":"${Instant.ofEpochSecond(first + it * 300)}","precipitation_5":$weak}"""
        }
    }

    /** Ответ Open-Meteo на 15 суток с нынешнего дня: погода [code] всё время, у осадков есть вода, у снега сугроб. */
    fun forecast(now: Instant, code: Int): String {
        val zone = ZoneId.of("Europe/Berlin")
        val day = now.atZone(zone).toLocalDate()
        val midnight = day.atStartOfDay(zone).toEpochSecond()
        val snow = code in 71..77
        val wet = code >= 51
        val temperature = if (snow) -4.0 else 8.0
        val hours = 0 until 15 * 24
        val days = 0 until 15
        fun hourly(value: (Int) -> Any) = hours.joinToString(",", "[", "]") { value(it).toString() }
        fun daily(value: (Int) -> Any) = days.joinToString(",", "[", "]") { value(it).toString() }
        val hourFields = mapOf<String, (Int) -> Any>(
            "time" to { midnight + it * 3600L },
            "temperature_2m" to { temperature + it % 5 },
            "weather_code" to { code },
            "precipitation" to { if (wet) 1.4 else 0.0 },
            "is_day" to { if (it % 24 in 8..16) 1 else 0 },
            "relative_humidity_2m" to { if (code == 45) 100 else 80 },
            "pressure_msl" to { 1010.0 + it % 12 },
            "visibility" to { if (code == 45) 300.0 else 20000.0 },
            "wind_speed_10m" to { 18.0 },
            "wind_direction_10m" to { 250 },
            "wind_gusts_10m" to { 42.0 },
            "uv_index" to { if (it % 24 in 10..14) 1.2 else 0.0 },
            "dew_point_2m" to { temperature - 2 },
            "cloud_cover_low" to { if (code == 0) 0 else 70 },
            "cloud_cover_mid" to { if (code == 0) 0 else 40 },
            "cloud_cover_high" to { if (code == 0) 0 else 30 },
            "cloud_cover" to { if (code == 0) 0 else 80 },
            "precipitation_probability" to { if (wet) 90 else 5 },
            "snowfall" to { if (snow) 1.0 else 0.0 },
            "snow_depth" to { if (snow) 0.12 else 0.0 },
        )
        val dayFields = mapOf<String, (Int) -> Any>(
            "time" to { day.plusDays(it.toLong()).atStartOfDay(zone).toEpochSecond() },
            "weather_code" to { code },
            "temperature_2m_max" to { temperature + 4 },
            "temperature_2m_min" to { temperature },
            "precipitation_sum" to { if (wet) 12.0 else 0.0 },
            "precipitation_probability_max" to { if (wet) 90 else 5 },
            "wind_speed_10m_max" to { 24.0 },
            "wind_gusts_10m_max" to { 48.0 },
            "uv_index_max" to { 1.2 },
            "sunrise" to { day.plusDays(it.toLong()).atTime(8, 20).atZone(zone).toEpochSecond() },
            "sunset" to { day.plusDays(it.toLong()).atTime(16, 10).atZone(zone).toEpochSecond() },
        )
        val current = """"time":${now.epochSecond / 900 * 900},"interval":900,"temperature_2m":$temperature,""" +
            """"precipitation":${if (wet) 0.35 else 0.0},"relative_humidity_2m":80,"wind_speed_10m":18.0,"weather_code":$code,"is_day":1,"cloud_cover":80"""
        return """{"timezone":"Europe/Berlin","utc_offset_seconds":3600,"current":{$current},""" +
            """"hourly":{${hourFields.entries.joinToString(",") { (k, v) -> "\"$k\":${hourly(v)}" }}},""" +
            """"daily":{${dayFields.entries.joinToString(",") { (k, v) -> "\"$k\":${daily(v)}" }}}}"""
    }
}
