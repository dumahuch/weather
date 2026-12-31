package io.github.dumahuch.pogodaapp.data

import io.github.dumahuch.pogodaapp.weather.PollenForecast
import io.github.dumahuch.pogodaapp.weather.PollenKind
import io.github.dumahuch.pogodaapp.weather.PollenLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneOffset

/** Пыльца вне Германии в виде сырого ответа для точки; в тестах подменяется. */
interface EuropePollenSource {
    suspend fun fetchRaw(latitude: Double, longitude: Double): String
}

/**
 * Пыльца по Европе из того же сервиса, что и качество воздуха ([OpenMeteoAirQualityClient]): модель CAMS, зёрна в м³ по
 * часам. Только Европа и только в сезон (https://open-meteo.com/en/docs/air-quality-api).
 */
class OpenMeteoPollenClient(
    private val baseUrl: String = OpenMeteoAirQualityClient.DEFAULT_BASE_URL,
    private val userAgent: String = "PogodaApp",
) : EuropePollenSource {

    override suspend fun fetchRaw(latitude: Double, longitude: Double): String = withContext(Dispatchers.IO) {
        HttpJson.get(buildUrl(latitude, longitude), userAgent)
    }

    internal fun buildUrl(latitude: Double, longitude: Double): String {
        val lat = Coordinates.param(latitude)
        val lon = Coordinates.param(longitude)
        val hourly = PollenKind.entries.mapNotNull { it.camsKey }.joinToString(",")
        return "$baseUrl?latitude=$lat&longitude=$lon&hourly=$hourly&timezone=auto&timeformat=unixtime" +
            "&forecast_days=${PollenForecast.DAYS_COVERED}"
    }
}

/**
 * Разбор ответа: среднее за местные сутки переводится в ступень шкалы DWD (0 нет, 1 слабая, 2 средняя, 3 высокая).
 * Промежуточных ступеней нет: DWD даёт их по своим наблюдениям, из одного среднего они были бы выдуманы.
 */
object EuropePollenParser {

    /**
     * Границы ступеней, зёрна в м³ за сутки: верх слабой и верх средней. Берёза, злаки, полынь и амброзия по DWD
     * (https://www.dwd.de/DE/leistungen/gefahrenindizespollen/erklaerungen.html), ольха как лещина там же; оливы у DWD нет,
     * взяты пороги Испанской сети аэробиологии (https://www.zaragoza.es/sede/servicio/informacion-polen/).
     */
    private fun limits(kind: PollenKind): Pair<Int, Int> = when (kind) {
        PollenKind.Birch -> 10 to 50
        PollenKind.Grass -> 5 to 30
        PollenKind.Mugwort, PollenKind.Ragweed -> 5 to 10
        PollenKind.Olive -> 50 to 200
        PollenKind.Alder, PollenKind.Hazel, PollenKind.Ash, PollenKind.Rye -> 10 to 100
    }

    /** Меньше часов с данными в сутках не считаем: среднее по обрывку суток обманывает. */
    private const val MIN_HOURS = 12

    fun level(kind: PollenKind, grains: Double): PollenLevel {
        val rounded = Math.round(grains)
        val (low, middle) = limits(kind)
        return PollenLevel(
            when {
                rounded <= 0 -> 0
                rounded <= low -> 2
                rounded <= middle -> 4
                else -> 6
            },
        )
    }

    /**
     * Прогноз с дня, в который попадает [now] по часам самого места. Null, если ответ не разобран. Прогноз без единого
     * вида ([PollenForecast.kinds] пуст): разобран, но данных для места сейчас нет (вне сезона или вне Европы).
     */
    fun parse(json: String, now: Instant): PollenForecast? = if (JsonGuard.tooDeep(json)) null else try {
        val root = JSONObject(json)
        val offset = ZoneOffset.ofTotalSeconds(root.getInt("utc_offset_seconds"))
        val hourly = root.getJSONObject("hourly")
        val times = hourly.getJSONArray("time")
        val dates = (0 until times.length()).map { Instant.ofEpochSecond(times.getLong(it)).atOffset(offset).toLocalDate() }
        val today = now.atOffset(offset).toLocalDate()
        val levels = HashMap<PollenKind, List<PollenLevel?>>()
        for (kind in PollenKind.entries) {
            val values = kind.camsKey?.let { hourly.optJSONArray(it) } ?: continue
            val days = (0 until PollenForecast.DAYS_COVERED).map { day ->
                val date = today.plusDays(day.toLong())
                val known = dates.indices.filter { dates[it] == date && it < values.length() && !values.isNull(it) }
                    .map { values.getDouble(it) }
                if (known.size < MIN_HOURS) null else level(kind, known.average())
            }
            if (days.any { it != null }) levels[kind] = days
        }
        PollenForecast(regionKey = null, issued = today, levels = levels)
    } catch (e: JSONException) {
        null
    } catch (e: DateTimeException) {
        null
    }
}
