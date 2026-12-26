package io.github.dumahuch.pogodaapp.weather

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/** Как получилось «сейчас»: что сказала модель, что увидели станция и радар. Для строк «откуда взято» на экране проверки. */
data class NowTrace(
    val model: CurrentWeather,
    val station: StationNow?,
    /** Поправка температуры по станции, °C; пусто, если станция не подошла. */
    val temperatureShift: Double?,
    val radar: List<RadarFrame>,
    val radarSays: Wet,
    val stationSays: Wet,
)

/**
 * Единственное место, где прогноз превращается в «сейчас» (шаг 273): возраст ([ForecastAge]), станция, радар, правила осадков
 * ([RainRules]). На выходе обычный [Forecast]: в нём уже поправлены [Forecast.current], нынешний и ближайшие часы и края дня.
 * «Главная», страницы, небо, виджет и уведомления читают его и поэтому не расходятся. Чистая логика: [NowForecastTest].
 */
object NowForecast {
    /** Станция поправляет температуру, влажность и давление, если она не дальше [REACH_M] и не выше и не ниже места на [CLIMB_M]. */
    private const val REACH_M = 20_000.0
    private const val CLIMB_M = 200.0

    /** На столько градусов в среднем холоднее на метр выше. */
    private const val LAPSE_C_PER_M = 0.0065

    /** Разница со станцией больше этой значит другую погоду или сбой датчика: не верим. */
    private const val MAX_SHIFT_C = 6.0

    private val SAME_MOMENT: Duration = Duration.ofMinutes(30)

    /** Поправка по станции плавно сходит на нет за столько часов. */
    private const val FADE_HOURS = 6.0

    /** Облачность дальше этого или старше этого уже про другое небо. */
    private const val COVER_REACH_M = 30_000.0
    private val COVER_AGE: Duration = Duration.ofMinutes(100)

    /** Облачность (%), с которой небо «переменное» и «пасмурное»: как у кодов погоды прогноза. */
    private const val PARTLY_FROM = 50.0
    private const val CLOUDY_FROM = 80.0

    /** Станция меняет слово, только если её облачность дальше этого от ступени прогноза: на самой границе слово не скачет. */
    private const val COVER_SLACK = 10.0

    /** Дождь и морось идут из сплошных облаков. */
    private const val WET_COVER = 90.0

    /** Радар описывает час, если в нём столько кадров: будущий час весь, нынешний хотя бы прошлыми 15 минутами. */
    private const val FRAMES_IN_HOUR = 12
    private const val FRAMES_NOW = 3

    /** Прогноз на момент [now] с наблюдением [observation] (о том же месте); null, если прогноз старше суток. */
    fun at(forecast: Forecast, observation: Observation?, now: Instant): Forecast? = traced(forecast, observation, now)?.first

    fun traced(forecast: Forecast, observation: Observation?, now: Instant): Pair<Forecast, NowTrace>? {
        val aged = ForecastAge.asOf(forecast, now) ?: return null
        val index = aged.hours.indexOfLast { !it.time.isAfter(now) }.coerceAtLeast(0)
        val station = observation?.station?.takeIf { it.isRecent(now) }
        val shifts = Shifts.of(aged, station)
        val current = current(aged, observation, shifts, now)
        val rain = current.second
        val hour = aged.hours.getOrNull(index)
        val hours = aged.hours.mapIndexed { i, point ->
            if (i < index) return@mapIndexed point
            val warmed = point.copy(temperature = point.temperature + shifts.temperature.at(point.time))
            val seen = withRadar(warmed, aged, observation?.radar, isNow = i == index, dryIsSure = rain.confirmedDry, shifts)
            if (i == index) headOf(seen, current.first, rain) else seen
        }
        val today = now.atZone(aged.zone).toLocalDate()
        val result = aged.copy(
            current = current.first,
            hours = hours,
            hourDetails = details(aged, hours, hour?.time, current.first, observation?.station, shifts, now),
        ).withRange(today, aged)
        val trace = NowTrace(
            aged.current, observation?.station, shifts.temperature.delta.takeIf { shifts.temperature.from != null },
            RainRules.recentFrames(observation?.radar, now), RainRules.radar(RainRules.recentFrames(observation?.radar, now)),
            RainRules.station(observation?.station, now),
        )
        return result to trace
    }

    /** Поправка [delta], найденная в момент [from], во всё более далёкие часы входит всё слабее. */
    private class Shift(val delta: Double, val from: Instant?) {
        fun at(time: Instant): Double {
            if (from == null) return 0.0
            val hours = Duration.between(from, time).toMinutes() / 60.0
            return delta * (1 - hours / FADE_HOURS).coerceIn(0.0, 1.0)
        }
    }

    private class Shifts(val temperature: Shift, val humidity: Shift, val pressure: Shift) {
        companion object {
            private val NONE = Shift(0.0, null)

            fun of(forecast: Forecast, station: StationNow?): Shifts {
                if (station == null) return Shifts(NONE, NONE, NONE)
                val place = forecast.elevationM
                // Блок «сейчас» точнее прямой между часами; годится, пока запись станции почти того же времени.
                val close = Duration.between(station.at, forecast.current.time).abs() <= SAME_MOMENT
                fun near(reading: Reading<Double>?) = reading?.takeIf {
                    (it.distanceM ?: 0.0) <= REACH_M && (place == null || it.heightM == null || abs(it.heightM - place) <= CLIMB_M)
                }
                fun shift(seen: Double?, model: Double?): Shift =
                    if (seen == null || model == null) NONE else Shift(seen - model, station.at)
                val warmth = near(station.temperatureC)?.let {
                    val up = if (place == null || it.heightM == null) 0.0 else it.heightM - place
                    val then = forecast.current.temperature.takeIf { close } ?: forecast.between(station.at, forecast.hours, { h -> h.time }) { h -> h.temperature }
                    shift(it.value + up * LAPSE_C_PER_M, then)
                }?.takeIf { abs(it.delta) <= MAX_SHIFT_C }
                return Shifts(
                    warmth ?: NONE,
                    shift(near(station.humidity)?.value, forecast.current.humidity.takeIf { close } ?: forecast.between(station.at, forecast.hourDetails, { it.time }) { it.humidity?.toDouble() }),
                    shift(near(station.pressureHpa)?.value, forecast.between(station.at, forecast.hourDetails, { it.time }) { it.pressureHpa }),
                )
            }
        }
    }

    /** Значение модели в момент [at]: между двумя часами по прямой. */
    private fun <T> Forecast.between(at: Instant, points: List<T>, time: (T) -> Instant, value: (T) -> Double?): Double? {
        val i = points.indexOfLast { !time(it).isAfter(at) }
        val from = points.getOrNull(i)?.let(value) ?: return null
        val to = points.getOrNull(i + 1)?.let(value) ?: return from
        return from + (to - from) * (Duration.between(time(points[i]), at).seconds / SECONDS_IN_HOUR).coerceIn(0.0, 1.0)
    }

    private fun current(aged: Forecast, observation: Observation?, shifts: Shifts, now: Instant): Pair<CurrentWeather, RainNow> {
        val model = aged.current
        val temperature = model.temperature + shifts.temperature.at(now)
        val details = aged.detailsAt(now)
        val humidity = (model.humidity ?: details?.humidity?.toDouble())?.let { (it + shifts.humidity.at(now)).coerceIn(0.0, 100.0) }
        val wind = model.windKmh ?: details?.windKmh
        val modelMm = model.precipitationMm ?: aged.hours.lastOrNull { !it.time.isAfter(now) }?.precipitationMm
        val rain = RainRules.now(
            model.condition,
            model.drizzle,
            modelMm,
            observation?.radar,
            observation?.station,
            humidity?.let { Moisture.wetBulb(temperature, it) },
            now,
        )
        val seenCover = observation?.station?.let { station ->
            station.coverPercent?.takeIf { (it.distanceM ?: 0.0) <= COVER_REACH_M && Duration.between(station.at, now) <= COVER_AGE }?.value
        }
        val wet = rain.condition == Condition.Rain || rain.condition == Condition.Snow
        val observedWet = wet && (rain.condition != model.condition || rain.mmPerHour != modelMm)
        val cover = (seenCover ?: model.cloudCover?.toDouble())?.let { if (observedWet) maxOf(it, WET_COVER) else it } ?: WET_COVER.takeIf { observedWet }
        // Фон рисуется по облачности станции, и слово со значком обязаны быть про то же небо (Дима 23.12.2026).
        val condition = if (seenCover != null) byCover(rain.condition, seenCover) else rain.condition
        return model.copy(
            temperature = temperature,
            feelsLike = if (wind == null && humidity == null) model.feelsLike else FeelsLike.of(temperature, wind, humidity),
            condition = condition,
            drizzle = rain.drizzle,
            cloudCover = cover?.roundToInt(),
            precipitationMm = rain.mmPerHour,
            humidity = humidity,
            windKmh = wind,
        ) to rain
    }

    /** Слово сухого неба по облачности [cover]; осадки, гроза и туман остаются. */
    private fun byCover(condition: Condition, cover: Double): Condition {
        val band = when (condition) {
            Condition.Clear -> 0.0..PARTLY_FROM
            Condition.Partly -> PARTLY_FROM..CLOUDY_FROM
            Condition.Cloudy -> CLOUDY_FROM..100.0
            else -> return condition
        }
        return if (cover >= band.start - COVER_SLACK && cover <= band.endInclusive + COVER_SLACK) condition else ofCover(cover)
    }

    /** Вид сухого неба по облачности, теми же ступенями, что у кодов прогноза. */
    fun ofCover(cover: Double): Condition = when {
        cover < PARTLY_FROM -> Condition.Clear
        cover < CLOUDY_FROM -> Condition.Partly
        else -> Condition.Cloudy
    }

    /** Нынешний час ленты говорит то же, что крупная цифра и слово над ней. */
    private fun headOf(hour: HourPoint, current: CurrentWeather, rain: RainNow): HourPoint = hour.copy(
        temperature = current.temperature,
        condition = current.condition,
        isDay = current.isDay,
        drizzle = current.drizzle,
        cloudCover = current.cloudCover ?: hour.cloudCover,
        precipitationMm = if (rain.confirmedDry) 0.0 else hour.precipitationMm,
        snowfallCm = if (rain.confirmedDry) 0.0 else hour.snowfallCm,
        // «Морось» и рядом «5 %»: вероятность модели про её сухой час, а осадки уже идут.
        precipitationProbability = hour.precipitationProbability.takeUnless { current.isWet && !hour.condition.isWet },
    )

    /**
     * Час по радару: он видит дождь на два часа вперёд точнее модели. Сухой радар отменяет дождь часа, только если ему можно верить
     * ([dryIsSure] или он видел дождь в другой час); морось он не видит и не отменяет.
     */
    private fun withRadar(hour: HourPoint, forecast: Forecast, frames: List<RadarFrame>?, isNow: Boolean, dryIsSure: Boolean, shifts: Shifts): HourPoint {
        val end = hour.time.plusSeconds(SECONDS_IN_HOUR.toLong())
        val own = frames.orEmpty().filter { it.time.isAfter(hour.time) && !it.time.isAfter(end) }
        if (own.size < if (isNow) FRAMES_NOW else FRAMES_IN_HOUR) return hour
        val mm = own.sumOf { it.mmPerHour } / own.size
        val wet = hour.condition == Condition.Rain || hour.condition == Condition.Snow
        return when (RainRules.radarHour(own)) {
            Wet.Yes -> {
                val humidity = forecast.hourDetails.firstOrNull { it.time == hour.time }?.humidity?.let { it + shifts.humidity.at(hour.time) }
                val kind = when {
                    wet || hour.condition == Condition.Storm -> hour.condition
                    else -> RainRules.phase(Moisture.wetBulb(hour.temperature, humidity ?: DEFAULT_HUMIDITY))
                }
                val snowShare = if (wet) HourSnow.share(hour.precipitationMm, hour.snowfallCm) else 0.0
                val snowMm = mm * if (kind == Condition.Snow) maxOf(snowShare, if (hour.snowfallCm > 0) 0.0 else 1.0) else snowShare
                hour.copy(
                    condition = kind,
                    precipitationMm = mm,
                    snowfallCm = snowMm * HourSnow.CM_PER_MM,
                    // Вероятность модели относится к её сухому часу; рядом с дождём радара она сбивала бы с толку.
                    precipitationProbability = hour.precipitationProbability.takeIf { wet || hour.condition == Condition.Storm },
                )
            }
            Wet.No -> if (wet && !hour.drizzle && (dryIsSure || frames.orEmpty().any { it.mmPerHour > 0 })) {
                hour.copy(condition = ofCover(hour.cloudCover?.toDouble() ?: 100.0), precipitationMm = 0.0, snowfallCm = 0.0, precipitationProbability = null)
            } else {
                hour
            }
            Wet.Unknown -> hour
        }
    }

    private fun details(
        aged: Forecast,
        hours: List<HourPoint>,
        nowHour: Instant?,
        current: CurrentWeather,
        station: StationNow?,
        shifts: Shifts,
        now: Instant,
    ): List<HourDetails> {
        if (nowHour == null) return aged.hourDetails
        val warmth = hours.associate { it.time to it.temperature }
        return aged.hourDetails.map { hour ->
            if (hour.time.isBefore(nowHour)) return@map hour
            val isNow = hour.time == nowHour
            val temperature = warmth[hour.time]
            val humidity = if (isNow) current.humidity else hour.humidity?.let { (it + shifts.humidity.at(hour.time)).coerceIn(0.0, 100.0) }
            val wind = if (isNow) current.windKmh else hour.windKmh
            val moved = isNow || shifts.temperature.at(hour.time) != 0.0 || shifts.humidity.at(hour.time) != 0.0
            hour.copy(
                humidity = humidity?.roundToInt() ?: hour.humidity,
                windKmh = wind,
                pressureHpa = hour.pressureHpa?.plus(shifts.pressure.at(if (isNow) now else hour.time)),
                visibilityM = station?.takeIf { isNow && it.isRecent(now) }?.visibilityM?.takeIf { (it.distanceM ?: 0.0) <= COVER_REACH_M }?.value ?: hour.visibilityM,
                feelsLikeC = when {
                    isNow -> current.feelsLike
                    moved && temperature != null -> FeelsLike.of(temperature, wind, humidity)
                    else -> hour.feelsLikeC
                },
                dewPointC = if (moved && temperature != null && humidity != null) Moisture.dewPoint(temperature, humidity) else hour.dewPointC,
            ).let { if (isNow) it.withLayers(current.cloudCover) else it }
        }
    }

    /**
     * Ярусы облаков, подогнанные под общую облачность [cover]: доли как у прогноза. Прогноз почти без облаков, а станция их видит:
     * облака считаются низкими (станция меряет снизу и лучше всего видит низкие).
     */
    private fun HourDetails.withLayers(cover: Int?): HourDetails {
        val low = cloudLowPercent
        val mid = cloudMidPercent
        val high = cloudHighPercent
        if (cover == null || low == null || mid == null || high == null) return this
        val total = 100 - (100 - low) * (100 - mid) / 100.0 * (100 - high) / 100.0
        if (total < THIN_COVER) return copy(cloudLowPercent = cover, cloudMidPercent = 0, cloudHighPercent = 0)
        fun scaled(part: Int) = (part * cover / total).roundToInt().coerceIn(0, 100)
        return copy(cloudLowPercent = scaled(low), cloudMidPercent = scaled(mid), cloudHighPercent = scaled(high))
    }

    /** Края дня вмещают то, что уже на улице, и поправленные часы: «сейчас» не бывает теплее «максимума»; сумма дня следует за радаром. */
    private fun Forecast.withRange(today: LocalDate, before: Forecast): Forecast {
        val own = hoursOf(today)
        val changed = own.zip(before.hoursOf(today)).filter { (a, b) -> a.temperature != b.temperature }.map { it.first.temperature } + current.temperature
        fun widened(max: Double, min: Double) = maxOf(max, changed.max()) to minOf(min, changed.min())
        val rain = own.sumOf { it.precipitationMm } - before.hoursOf(today).sumOf { it.precipitationMm }
        val (max, min) = widened(this.today.max, this.today.min)
        return copy(
            today = DayRange(max, min),
            days = days.map { day ->
                if (day.date != today) return@map day
                val (dayMax, dayMin) = widened(day.max, day.min)
                day.copy(
                    max = dayMax,
                    min = dayMin,
                    precipitationProbability = if (current.isWet && !before.current.isWet) CERTAIN else day.precipitationProbability,
                    precipitationMm = if (rain == 0.0) day.precipitationMm else (day.precipitationMm + rain).coerceAtLeast(0.0),
                )
            },
        )
    }

    private val Condition.isWet: Boolean get() = this == Condition.Rain || this == Condition.Snow || this == Condition.Storm
    private val CurrentWeather.isWet: Boolean get() = condition.isWet

    /** Осадки, которые уже идут, больше не вероятность. */
    private const val CERTAIN = 100
    private const val SECONDS_IN_HOUR = 3600.0
    private const val DEFAULT_HUMIDITY = 90.0
    private const val THIN_COVER = 10.0
}
