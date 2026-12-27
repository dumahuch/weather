package io.github.dumahuch.pogodaapp.weather

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlin.math.roundToInt

/** Как получилось «сейчас»: что сказала модель, что увидели станция и радар. Для строк «откуда взято» на экране проверки. */
data class NowTrace(
    val model: CurrentWeather,
    val station: StationNow?,
    val radar: List<RadarFrame>,
    val radarSays: Wet,
    val stationSays: Wet,
)

/**
 * Единственное место, где прогноз превращается в «сейчас» (шаг 273): возраст ([ForecastAge]), станция, радар, правила осадков
 * ([RainRules]). На выходе обычный [Forecast]: в нём уже поправлены [Forecast.current], нынешний и ближайшие часы и края дня.
 * «Главная», страницы, небо, виджет и уведомления читают его и поэтому не расходятся. Чистая логика: [NowForecastTest].
 *
 * Температуру, влажность, давление и ветер станция НЕ поправляет: замер 27.12.2026 (60 дней, 72 станции, пары ближе 20 км) показал, что
 * модель для места точнее соседней станции. Температура: ошибка 0,50° у модели и 0,68° с поправкой, при разнице высот 100–200 м
 * 0,66° и 0,84°; то же при любой величине расхождения.
 */
object NowForecast {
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
        val (current, rain) = current(aged, observation, index, now)
        val hour = aged.hours.getOrNull(index)
        val hours = aged.hours.mapIndexed { i, point ->
            if (i < index) return@mapIndexed point
            val seen = withRadar(point, aged, observation?.radar, isNow = i == index, dryIsSure = rain.confirmedDry)
            if (i == index) headOf(seen, current, dried = aged.current.isWet && !current.isWet) else seen
        }
        val today = now.atZone(aged.zone).toLocalDate()
        val result = aged.copy(
            current = current,
            hours = hours,
            hourDetails = aged.hourDetails.map { if (it.time == hour?.time) detailsNow(it, current, observation?.station, now) else it },
        ).withRange(today, aged)
        val frames = RainRules.recentFrames(observation?.radar, now)
        return result to NowTrace(aged.current, observation?.station, frames, RainRules.radar(frames), RainRules.station(observation?.station, now))
    }

    private fun current(aged: Forecast, observation: Observation?, index: Int, now: Instant): Pair<CurrentWeather, RainNow> {
        val model = aged.current
        val details = aged.detailsAt(now)
        val humidity = model.humidity ?: details?.humidity?.toDouble()
        val wind = model.windKmh ?: details?.windKmh
        val modelMm = model.precipitationMm ?: aged.hours.getOrNull(index)?.precipitationMm
        val rain = RainRules.now(
            model.condition,
            model.drizzle,
            modelMm,
            modelNear = (index - 1..index + 1).any { aged.hours.getOrNull(it)?.condition?.isWet == true },
            observation?.radar,
            observation?.station,
            humidity?.let { Moisture.wetBulb(model.temperature, it) },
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
            feelsLike = if (wind == null && humidity == null) model.feelsLike else FeelsLike.of(model.temperature, wind, humidity),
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

    /** Нынешний час ленты говорит то же, что крупная цифра и слово над ней; [dried] обещанный дождь отменили наблюдения. */
    private fun headOf(hour: HourPoint, current: CurrentWeather, dried: Boolean): HourPoint = hour.copy(
        temperature = current.temperature,
        condition = current.condition,
        isDay = current.isDay,
        drizzle = current.drizzle,
        cloudCover = current.cloudCover ?: hour.cloudCover,
        precipitationMm = if (dried) 0.0 else hour.precipitationMm,
        snowfallCm = if (dried) 0.0 else hour.snowfallCm,
        // «Морось» и рядом «5 %»: вероятность модели про её сухой час, а осадки уже идут.
        precipitationProbability = hour.precipitationProbability.takeUnless { current.isWet && !hour.condition.isWet },
    )

    /**
     * Час по радару: он видит дождь на два часа вперёд точнее модели. Сухой радар отменяет дождь часа, только если ему можно верить
     * ([dryIsSure] или он видел дождь в другой час); морось он не видит и не отменяет.
     */
    private fun withRadar(hour: HourPoint, forecast: Forecast, frames: List<RadarFrame>?, isNow: Boolean, dryIsSure: Boolean): HourPoint {
        val end = hour.time.plusSeconds(SECONDS_IN_HOUR.toLong())
        val own = frames.orEmpty().filter { it.time.isAfter(hour.time) && !it.time.isAfter(end) }
        if (own.size < if (isNow) FRAMES_NOW else FRAMES_IN_HOUR) return hour
        val mm = own.sumOf { it.mmPerHour } / own.size
        val wet = hour.condition == Condition.Rain || hour.condition == Condition.Snow
        return when (RainRules.radarHour(own)) {
            Wet.Yes -> {
                val humidity = forecast.hourDetails.firstOrNull { it.time == hour.time }?.humidity?.toDouble()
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

    /** Значения нынешнего часа для страниц: те же, что в [current]; видимость от станции (от неё густота тумана на небе). */
    private fun detailsNow(hour: HourDetails, current: CurrentWeather, station: StationNow?, now: Instant): HourDetails = hour.copy(
        humidity = current.humidity?.roundToInt() ?: hour.humidity,
        windKmh = current.windKmh ?: hour.windKmh,
        visibilityM = station?.takeIf { it.isRecent(now) }?.visibilityM?.takeIf { (it.distanceM ?: 0.0) <= COVER_REACH_M }?.value ?: hour.visibilityM,
        feelsLikeC = current.feelsLike,
    ).withLayers(current.cloudCover)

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

    /** Края дня вмещают то, что уже на улице: «сейчас» не бывает теплее «максимума»; сумма дня следует за радаром. */
    private fun Forecast.withRange(today: LocalDate, before: Forecast): Forecast {
        val own = hoursOf(today)
        fun widened(max: Double, min: Double) = maxOf(max, current.temperature) to minOf(min, current.temperature)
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
