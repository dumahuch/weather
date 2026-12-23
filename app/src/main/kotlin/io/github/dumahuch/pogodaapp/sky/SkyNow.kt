package io.github.dumahuch.pogodaapp.sky

import io.github.dumahuch.pogodaapp.weather.Condition
import io.github.dumahuch.pogodaapp.weather.RadarFrame
import java.time.Duration
import java.time.Instant

/** Облачность по ярусам, доли неба 0…1: низкие (до 3 км), средние (3–8 км), высокие (выше 8 км, перистые). */
internal data class CloudLayers(val low: Double, val mid: Double, val high: Double) {
    /** Плотные облака (низкие и средние вместе): серое небо и тучи. */
    val thick: Double get() = 1 - (1 - low.coerceIn(0.0, 1.0)) * (1 - mid.coerceIn(0.0, 1.0))

    /** Общая облачность, если бы ярусы не перекрывались по-разному. */
    val total: Double get() = 1 - (1 - thick) * (1 - high.coerceIn(0.0, 1.0))

    companion object {
        /** Ярусы из процентов прогноза; без любого из них null. */
        fun ofPercent(low: Int?, mid: Int?, high: Int?): CloudLayers? =
            if (low == null || mid == null || high == null) null else CloudLayers(low / 100.0, mid / 100.0, high / 100.0)
    }
}

/** Идёт ли дождь прямо сейчас по радару: да, нет или неизвестно (радара нет, вне Германии, спорный кадр). */
internal enum class RadarNow { Wet, Dry, Unknown }

/** Что намерил осадкомер ближайшей станции: осадки были, их не было, или неизвестно (нет осадкомера, нет станции). */
internal enum class GaugeNow { Wet, Dry, Unknown }

/** Небо сейчас для фона и шапки: вид погоды, осадки часа (мм), облачность (%), ярусы, ветер (км/ч). */
internal data class LiveSky(
    val condition: Condition,
    val precipitationMm: Double?,
    val coverPercent: Double?,
    val layers: CloudLayers?,
    val windKmh: Double?,
    /** Вид погоды поменяли наблюдения: радар, осадкомер или облачность станции (прогноз говорил другое). */
    val observed: Boolean = false,
    /** Сейчас морось: по коду прогноза или по осадкомеру, когда радар осадков не видит. */
    val drizzle: Boolean = false,
)

/**
 * Небо «как сейчас за окном» (решение Димы 02.12.2026): облачность наблюдает ближайшая станция DWD, если она свежая и близко;
 * иначе прогноз на текущие 15 минут, иначе час ленты. Идёт ли дождь, решает радар: по радару мокро, а прогноз сухой, значит
 * дождь (или снег в мороз); прогноз обещает осадки, а радар сух, значит пасмурно без осадков. Гроза остаётся грозой.
 * Морось радар часто не видит (мелкие капли из низких облаков): с 0.8.153 сухой радар не отменяет морось прогноза, если
 * осадкомер станции не подтвердил, что сухо; а если осадкомер намерил осадки, которых не видит радар, это морось.
 * Ярусы облаков из прогноза делятся в той же пропорции, что у прогноза, только общий итог берётся у станции.
 */
internal object SkyNow {

    /** Наблюдение станции старше этого не верим. */
    val MAX_AGE: Duration = Duration.ofMinutes(100)

    /** Дальше этого станция видит другое небо. */
    const val MAX_DISTANCE_M = 30_000.0

    /** Порог дождя по радару, мм/ч: один кадр от [WET_MM], или два подряд от [WET_PAIR_MM]; сухо, когда оба ниже [DRY_MM]. */
    const val WET_MM = 0.5
    const val WET_PAIR_MM = 0.15
    const val DRY_MM = 0.05

    /**
     * Осадкомер «мокро»: за 10 минут не меньше [GAUGE_WET_10_MM] или за час не меньше [GAUGE_WET_60_MM]; «сухо»: за час меньше
     * [GAUGE_DRY_MM] (и за 10 минут тоже). Слабая морось меньше 0,1 мм в час, поэтому пороги низкие; ниже них роса и шум.
     */
    const val GAUGE_WET_10_MM = 0.02
    const val GAUGE_WET_60_MM = 0.05
    const val GAUGE_DRY_MM = 0.01

    /** Кадр радара «сейчас» не старше этого. */
    private val FRAME_AGE: Duration = Duration.ofMinutes(12)

    /** При дожде по радару облачность не меньше. */
    private const val WET_MIN_COVER = 90.0

    /** Облачность (%), с которой небо «переменное» и «пасмурное»: как у кодов погоды прогноза ([Condition.Partly], [Condition.Cloudy]). */
    private const val PARTLY_FROM = 50.0
    private const val CLOUDY_FROM = 80.0

    /** Станция меняет слово, только если её облачность дальше этого от ступени прогноза: на самой границе слово не скачет. */
    private const val COVER_SLACK = 10.0

    /** Снег вместо дождя при температуре не выше, °C. */
    private const val SNOW_BELOW_C = 0.5

    fun radarNow(frames: List<RadarFrame>?, now: Instant): RadarNow {
        val past = past(frames, now)
        if (past.isEmpty()) return RadarNow.Unknown
        val last = past.last().mmPerHour
        val before = past.getOrNull(past.size - 2)?.mmPerHour
        return when {
            last >= WET_MM -> RadarNow.Wet
            before != null && last >= WET_PAIR_MM && before >= WET_PAIR_MM -> RadarNow.Wet
            last < DRY_MM && (before == null || before < DRY_MM) -> RadarNow.Dry
            else -> RadarNow.Unknown
        }
    }

    fun gaugeNow(rain10Mm: Double?, rain60Mm: Double?): GaugeNow = when {
        (rain10Mm ?: 0.0) >= GAUGE_WET_10_MM - 1e-9 || (rain60Mm ?: 0.0) >= GAUGE_WET_60_MM - 1e-9 -> GaugeNow.Wet
        rain60Mm != null && rain60Mm < GAUGE_DRY_MM && (rain10Mm == null || rain10Mm < GAUGE_DRY_MM) -> GaugeNow.Dry
        else -> GaugeNow.Unknown
    }

    /** Наблюдение станции свежее (не старше [MAX_AGE]) и близкое (не дальше [MAX_DISTANCE_M], если расстояние известно). */
    fun fresh(at: Instant, distanceM: Double?, now: Instant): Boolean {
        if (Duration.between(at, now) > MAX_AGE || at.isAfter(now.plus(Duration.ofMinutes(15)))) return false
        return distanceM == null || distanceM <= MAX_DISTANCE_M
    }

    /** Сила осадков по последнему кадру радара не старше [FRAME_AGE], мм/ч. */
    fun radarLatest(frames: List<RadarFrame>?, now: Instant): Double? = past(frames, now).lastOrNull()?.mmPerHour

    private fun past(frames: List<RadarFrame>?, now: Instant): List<RadarFrame> =
        frames.orEmpty().filter { !it.time.isAfter(now.plusSeconds(150)) && Duration.between(it.time, now) <= FRAME_AGE }
            .sortedBy { it.time }

    fun resolve(
        condition: Condition,
        precipitationMm: Double?,
        forecastCoverPercent: Double?,
        layers: CloudLayers?,
        windKmh: Double?,
        temperatureC: Double?,
        stationCoverPercent: Double? = null,
        stationWindKmh: Double? = null,
        radar: RadarNow = RadarNow.Unknown,
        radarMmPerHour: Double? = null,
        drizzle: Boolean = false,
        gauge: GaugeNow = GaugeNow.Unknown,
        gaugeMmPerHour: Double? = null,
    ): LiveSky {
        val station = stationCoverPercent?.coerceIn(0.0, 100.0)
        var cover = station ?: forecastCoverPercent
        var shared = layers
        if (station != null && layers != null) shared = scaled(layers, station / 100.0)
        var kind = condition
        var mm = precipitationMm
        var observed = false
        var drizzleNow = drizzle && condition == Condition.Rain
        val wetKinds = setOf(Condition.Rain, Condition.Snow)
        val cold = temperatureC != null && temperatureC <= SNOW_BELOW_C
        if (radar == RadarNow.Wet && condition !in wetKinds && condition != Condition.Storm) {
            kind = if (cold) Condition.Snow else Condition.Rain
            mm = radarMmPerHour ?: precipitationMm
            observed = true
        } else if (gauge == GaugeNow.Wet && radar != RadarNow.Wet && condition !in wetKinds && condition != Condition.Storm) {
            // Осадкомер мокрый, радар не видит: мелкие капли из низких облаков, то есть морось (в мороз снег).
            kind = if (cold) Condition.Snow else Condition.Rain
            drizzleNow = kind == Condition.Rain
            mm = gaugeMmPerHour ?: precipitationMm
            observed = true
        } else if (radar == RadarNow.Dry && condition in wetKinds && gauge != GaugeNow.Wet && !(drizzleNow && gauge == GaugeNow.Unknown)) {
            kind = Condition.Cloudy
            mm = null
            drizzleNow = false
            observed = true
        } else if (radar == RadarNow.Wet && radarMmPerHour != null) {
            // Прогноз и радар согласны: сила по радару (он видит, что идёт сейчас).
            mm = radarMmPerHour
        } else if (station != null && radar != RadarNow.Wet) {
            // Фон рисуется по облачности станции, и слово со значком обязаны быть про то же небо (Дима 23.12.2026).
            val seen = byCover(condition, station)
            if (seen != condition) {
                kind = seen
                observed = true
            }
        }
        // Мокро по радару или осадкомеру: небо затянуто (дождь и морось идут из сплошных облаков).
        if (radar == RadarNow.Wet || (gauge == GaugeNow.Wet && kind in wetKinds)) {
            cover = maxOf(cover ?: WET_MIN_COVER, WET_MIN_COVER)
            if (shared != null && shared.thick < WET_MIN_COVER / 100.0) shared = shared.copy(low = maxOf(shared.low, WET_MIN_COVER / 100.0))
        }
        return LiveSky(kind, mm, cover, shared, stationWindKmh ?: windKmh, observed, drizzleNow)
    }

    /** Слово сухого неба по облачности станции [cover]; без осадков и тумана, остальное остаётся как в прогнозе. */
    private fun byCover(condition: Condition, cover: Double): Condition {
        val band = when (condition) {
            Condition.Clear -> 0.0..PARTLY_FROM
            Condition.Partly -> PARTLY_FROM..CLOUDY_FROM
            Condition.Cloudy -> CLOUDY_FROM..100.0
            else -> return condition
        }
        if (cover >= band.start - COVER_SLACK && cover <= band.endInclusive + COVER_SLACK) return condition
        return when {
            cover < PARTLY_FROM -> Condition.Clear
            cover < CLOUDY_FROM -> Condition.Partly
            else -> Condition.Cloudy
        }
    }

    /**
     * Ярусы прогноза, подогнанные под общую облачность [total] со станции: доли ярусов как у прогноза. Если прогноз почти
     * без облаков, а станция их видит, облака считаются низкими (станция меряет снизу и лучше всего видит низкие).
     */
    private fun scaled(layers: CloudLayers, total: Double): CloudLayers {
        val t = total.coerceIn(0.0, 1.0)
        val forecastTotal = layers.total
        if (forecastTotal < 0.1) return CloudLayers(low = t, mid = 0.0, high = 0.0)
        val k = t / forecastTotal
        return CloudLayers((layers.low * k).coerceIn(0.0, 1.0), (layers.mid * k).coerceIn(0.0, 1.0), (layers.high * k).coerceIn(0.0, 1.0))
    }
}
