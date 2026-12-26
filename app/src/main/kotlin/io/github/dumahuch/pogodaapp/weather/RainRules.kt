package io.github.dumahuch.pogodaapp.weather

import java.time.Duration
import java.time.Instant
import kotlin.math.abs

/** Мокро, сухо или неизвестно (наблюдения нет, оно старое или спорное). */
enum class Wet { Yes, No, Unknown }

/** Идёт ли что-то сейчас: вид погоды, морось ли это, сила (мм/ч, пусто если неизвестна), подтвердили ли сухость и радар, и станция. */
data class RainNow(val condition: Condition, val drizzle: Boolean, val mmPerHour: Double?, val confirmedDry: Boolean)

/**
 * Все правила «идёт ли дождь» в одном месте (шаг 273). До 26.12.2026 порогов было пять, и при 0,3 мм/ч шапка писала «Дождь», а
 * карточка радара «без осадков».
 *
 * Мокро, если это видит радар, осадкомер или датчик погоды станции. Отменить дождь прогноза может только радар вместе со
 * станцией: пропавший радар приходит теми же нулями, что сухой. Морось радар не видит (мелкие капли из низких облаков), поэтому
 * станция «дождь» при сухом радаре значит морось. Замер 26.12.2026: у станций DWD «дождь» при нулевом осадкомере это
 * настоящая морось (аэропорт рядом сообщает её в 45 % таких минут против 1,5 % при «сухо»).
 */
object RainRules {
    /** Дождь по радару, мм/ч: два кадра подряд от этого (наименьшее, что он отдаёт, 0,12) или один от [RADAR_SURE_MM]. */
    const val RADAR_WET_MM = 0.1
    private const val RADAR_SURE_MM = 0.5

    /** Радар сух, когда оба кадра ниже этого; между порогами он ничего не решает. */
    private const val RADAR_DRY_MM = 0.05

    /** Час с осадками: от этого количества, мм (меньше округляется до «0,0»), или любая морось. */
    const val WET_HOUR_MM = 0.05

    /** Осадкомер за 10 минут: морось даёт сотые доли, меньше этого роса и шум. */
    private const val GAUGE_WET_MM = 0.02

    /** Осадкомер намерил столько за 10 минут, а радар над местом сух: у станции ливень, а не морось, к месту он не относится. */
    private const val SHOWER_10_MIN_MM = 0.2

    /** Морось портит видимость; дальше этого «дождь» датчика при пустом осадкомере ошибка (замер 26.12.2026). */
    private const val DRIZZLE_MAX_VISIBILITY_M = 20_000.0

    /** Дальше этого станция видит другой дождь. */
    private const val STATION_REACH_M = 20_000.0

    /** Кадр радара «сейчас» не старше этого. */
    private val FRAME_AGE: Duration = Duration.ofMinutes(12)

    /**
     * Снег, если смоченный термометр не выше этого, °C (станции DWD, 60 дней до 26.12.2026: на 0° снега и дождя поровну, с 1° почти
     * всегда дождь). Ближе [PHASE_DOUBT_C] к порогу решает то, что видит станция.
     */
    private const val SNOW_WET_BULB_C = 0.0
    private const val PHASE_DOUBT_C = 1.0

    private val RAINY = setOf(StationWeather.Drizzle, StationWeather.Rain, StationWeather.Hail)
    private val SNOWY = setOf(StationWeather.Snow, StationWeather.Sleet)

    /** Кадры радара от прошлых до нынешнего, по порядку. */
    fun recentFrames(frames: List<RadarFrame>?, now: Instant): List<RadarFrame> =
        frames.orEmpty().filter { !it.time.isAfter(now.plusSeconds(150)) && Duration.between(it.time, now) <= FRAME_AGE }.sortedBy { it.time }

    fun radar(recent: List<RadarFrame>): Wet {
        val last = recent.lastOrNull()?.mmPerHour ?: return Wet.Unknown
        val before = recent.getOrNull(recent.size - 2)?.mmPerHour
        return when {
            last >= RADAR_SURE_MM || (last >= RADAR_WET_MM && before != null && before >= RADAR_WET_MM) -> Wet.Yes
            last < RADAR_DRY_MM && (before == null || before < RADAR_DRY_MM) -> Wet.No
            else -> Wet.Unknown
        }
    }

    /** То же для часа из кадров радара (в том числе будущих): середина часа может быть мокрой, конец сухим. */
    fun radarHour(frames: List<RadarFrame>): Wet = when {
        frames.isEmpty() -> Wet.Unknown
        frames.any { it.mmPerHour >= RADAR_SURE_MM } || frames.count { it.mmPerHour >= RADAR_WET_MM } >= 2 -> Wet.Yes
        frames.all { it.mmPerHour < RADAR_DRY_MM } -> Wet.No
        else -> Wet.Unknown
    }

    private fun <T> Reading<T>?.near(): T? = this?.takeIf { (it.distanceM ?: 0.0) <= STATION_REACH_M }?.value

    /** Что о дожде говорит станция: осадкомер и датчик погоды вместе. */
    fun station(station: StationNow?, now: Instant): Wet {
        if (station == null || !station.isRecent(now)) return Wet.Unknown
        val rain10 = station.rain10Mm.near()
        val rain60 = station.rain60Mm.near()
        val weather = station.weather.near()
        if (rain10 != null && rain10 >= GAUGE_WET_MM) return Wet.Yes
        if (weather in RAINY || weather in SNOWY) {
            val clear = (station.visibilityM.near() ?: 0.0) >= DRIZZLE_MAX_VISIBILITY_M
            return if (clear && !station.airport && (rain60 ?: 0.0) < GAUGE_WET_MM) Wet.Unknown else Wet.Yes
        }
        return when {
            weather == StationWeather.Dry || weather == StationWeather.Fog -> Wet.No
            weather == null && rain10 == 0.0 && rain60 == 0.0 -> Wet.No
            else -> Wet.Unknown
        }
    }

    /**
     * Погода сейчас: прогноз [model] ([modelDrizzle], [modelMm] мм/ч), поправленный радаром и станцией. [wetBulbC] смоченный
     * термометр на месте. Гроза прогноза остаётся грозой.
     */
    fun now(
        model: Condition,
        modelDrizzle: Boolean,
        modelMm: Double?,
        radarFrames: List<RadarFrame>?,
        station: StationNow?,
        wetBulbC: Double?,
        now: Instant,
    ): RainNow {
        val recent = recentFrames(radarFrames, now)
        val radar = radar(recent)
        val rate = recent.lastOrNull()?.mmPerHour?.takeIf { radar == Wet.Yes }
        val ground = station(station, now)
        val rain10 = station?.rain10Mm.near() ?: 0.0
        val elsewhere = radar == Wet.No && rain10 >= SHOWER_10_MIN_MM
        val weather = station?.weather.near()?.takeIf { ground == Wet.Yes }
        val wet = model == Condition.Rain || model == Condition.Snow
        return when {
            model == Condition.Storm || (weather == StationWeather.Storm && radar == Wet.Yes) ->
                RainNow(Condition.Storm, false, rate ?: modelMm, false)
            radar == Wet.Yes -> {
                val kind = if (wet) model else phase(wetBulbC, weather)
                RainNow(kind, wet && modelDrizzle && kind == Condition.Rain, rate, false)
            }
            ground == Wet.Yes && !elsewhere -> {
                val kind = if (wet) model else phase(wetBulbC, weather)
                val drizzle = kind == Condition.Rain && (if (wet) modelDrizzle else station?.airport != true || weather == StationWeather.Drizzle)
                val measured = (rain10 * TEN_MINUTES_IN_HOUR).takeIf { it > 0 }
                RainNow(kind, drizzle, measured ?: modelMm?.takeIf { wet && it > 0 } ?: RADAR_WET_MM, false)
            }
            wet && radar == Wet.No && ground == Wet.No -> RainNow(Condition.Cloudy, false, null, confirmedDry = true)
            else -> RainNow(model, modelDrizzle && model == Condition.Rain, modelMm, radar == Wet.No && ground == Wet.No)
        }
    }

    /** Снег или дождь при температуре смоченного термометра [wetBulbC]; у самого порога решает [seen] станции. */
    fun phase(wetBulbC: Double?, seen: StationWeather? = null): Condition {
        val doubt = wetBulbC == null || abs(wetBulbC - SNOW_WET_BULB_C) < PHASE_DOUBT_C
        val snow = when {
            doubt && seen in SNOWY -> true
            doubt && seen in RAINY -> false
            else -> wetBulbC != null && wetBulbC <= SNOW_WET_BULB_C
        }
        return if (snow) Condition.Snow else Condition.Rain
    }

    private const val TEN_MINUTES_IN_HOUR = 6
}
