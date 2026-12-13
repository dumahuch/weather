package io.github.dumahuch.pogodaapp.ui.sky

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.dumahuch.pogodaapp.sky.PrecipKind
import io.github.dumahuch.pogodaapp.sky.PrecipSpec
import io.github.dumahuch.pogodaapp.sky.SkyOverride
import io.github.dumahuch.pogodaapp.sky.SnowDriftShape
import io.github.dumahuch.pogodaapp.ui.components.SnowOnCards
import io.github.dumahuch.pogodaapp.weather.Condition
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Снег на карточках по данным (решение Димы 13.12: заметно быстро). Высота сугроба из [SnowDriftShape.targetDp]: идёт ли снег,
 * сколько лежит или выпало за последние часы, температура, ветер. При открытии приложения, если снег уже лежит, сугроб сразу
 * почти готов ([SnowDriftShape.OPEN_SHARE]) и дорастает за 2–3 с; снег только начался: растёт с нуля за 5–8 с; тепло и снега
 * нет: тает. На экране проверки подставленный снег считается выпавшим ([CHECK_LYING_CM]), температура [snowTemperatureC].
 * Ещё здесь снежинки, прилипшие к стеклу ([SnowOnCards.stuck]).
 */
@Composable
internal fun rememberSnowOnCards(
    precip: PrecipSpec?,
    input: SkyInput?,
    override: SkyOverride,
    animationsOn: Boolean,
    running: Boolean,
    clock: State<Double>,
): SnowOnCards {
    val level = remember { Animatable(0f) }
    var opened by remember { mutableStateOf(false) }
    val snowing = precip?.kind == PrecipKind.Snow
    val lyingCm = lyingSnowCm(input, override)
    val temperature = snowTemperatureC(input, override)
    val windMs = (precip?.windKmh ?: input?.windKmh ?: 0.0) / KMH_PER_MS
    val target = SnowDriftShape.targetDp(snowing, lyingCm, temperature, windMs).toFloat()
    val settled = lyingCm >= SnowDriftShape.LYING_MIN_CM
    val strength = precip?.strength ?: 0.0
    LaunchedEffect(target, animationsOn, running) {
        if (!running) return@LaunchedEffect
        val first = !opened
        opened = true
        if (!animationsOn) {
            level.snapTo(target)
            return@LaunchedEffect
        }
        val opening = first && settled && target > 0f
        if (opening && level.value < target * SnowDriftShape.OPEN_SHARE.toFloat()) level.snapTo(target * SnowDriftShape.OPEN_SHARE.toFloat())
        val distance = target - level.value
        val seconds = when {
            distance == 0f -> return@LaunchedEffect
            distance < 0f -> -distance / SnowDriftShape.meltDpPerSecond(temperature)
            opening -> SnowDriftShape.OPEN_FINISH_SECONDS
            else -> SnowDriftShape.growSeconds(strength) * distance / target
        }
        level.animateTo(target, tween((seconds * MILLIS_PER_SECOND).toInt(), easing = LinearEasing))
    }
    val stuck = rememberStuckFlakes(snowing, temperature, settled, animationsOn, running)
    // Сугроб перерисовывает карточки, поэтому высота отдаётся ступенями в десятую долю dp, а не каждый кадр.
    val stepped = remember(level) { derivedStateOf { (level.value * DRIFT_STEPS_PER_DP).roundToInt() / DRIFT_STEPS_PER_DP } }
    val windStep = (windMs / WIND_STEP_MS).roundToInt() * WIND_STEP_MS
    val lean = ((precip?.lean ?: 0.0) / LEAN_STEP).roundToInt() * LEAN_STEP
    return remember(stepped, windStep, lean, clock, stuck) { SnowOnCards(stepped, windStep, lean, clock, stuck) }
}

/**
 * Снежинки, прилипшие к стеклу карточек (0 нет, 1 сколько поместится): пока идёт снег и не теплее [STICK_C], набираются за
 * [STICK_MILLIS]; снег кончился в мороз: держатся; в тепло тают за [MELT_MILLIS] (дальше стекло мокрое, если снег идёт).
 * При открытии, если снег уже лежит, сразу на месте.
 */
@Composable
private fun rememberStuckFlakes(snowing: Boolean, temperature: Double?, settled: Boolean, animationsOn: Boolean, running: Boolean): State<Float> {
    val level = remember { Animatable(0f) }
    var opened by remember { mutableStateOf(false) }
    val cold = (temperature ?: 0.0) <= STICK_C
    val target = when {
        snowing && cold -> 1f
        !cold -> 0f
        else -> null
    }
    LaunchedEffect(target, animationsOn, running) {
        if (!running) return@LaunchedEffect
        val first = !opened
        opened = true
        if (target == null) return@LaunchedEffect
        if (!animationsOn || (first && settled)) {
            level.snapTo(target)
            return@LaunchedEffect
        }
        val millis = if (target > level.value) STICK_MILLIS else MELT_MILLIS
        level.animateTo(target, tween((abs(target - level.value) * millis).toInt().coerceAtLeast(1), easing = LinearEasing))
    }
    return remember(level) { derivedStateOf { (level.value * STUCK_STEPS).roundToInt() / STUCK_STEPS } }
}

/** Сколько снега лежит (см): по данным покров или выпавшее за последние часы; на экране проверки подставленный снег [CHECK_LYING_CM]. */
internal fun lyingSnowCm(input: SkyInput?, override: SkyOverride): Double = when {
    override.condition != null -> if (override.condition == Condition.Snow) CHECK_LYING_CM else 0.0
    else -> max(input?.snowDepthCm ?: 0.0, input?.recentSnowCm ?: 0.0)
}

/**
 * Температура для снега: с кнопок мороза экрана проверки, при подставленном снеге без них лёгкий минус [CHECK_SNOW_C] (иначе
 * снег на экране проверки летом шёл бы в +20 и таял каплями), иначе настоящая.
 */
internal fun snowTemperatureC(input: SkyInput?, override: SkyOverride): Double? =
    override.frostC ?: if (override.condition == Condition.Snow) CHECK_SNOW_C else input?.temperatureC

/** Не теплее этого (°C) снежинки прилипают к стеклу; теплее тают каплями ([SNOW_MELT_ON_GLASS_C]). */
private const val STICK_C = 0.5
internal const val SNOW_MELT_ON_GLASS_C = STICK_C
private const val STICK_MILLIS = 8_000
private const val MELT_MILLIS = 4_000
private const val STUCK_STEPS = 50f
private const val CHECK_SNOW_C = -1.0

/** Слой снега (см), который считается выпавшим при снеге на экране проверки: сугроб сразу виден с перекосом и козырьком. */
private const val CHECK_LYING_CM = 5.0

private const val KMH_PER_MS = 3.6
private const val MILLIS_PER_SECOND = 1000.0

/** Шагов высоты сугроба на dp: ступень 0,1 dp, рост виден плавным, а карточки перерисовываются 2–5 раз в секунду, не каждый кадр. */
private const val DRIFT_STEPS_PER_DP = 10f

/** Ветер и сторона сугроба ступенями: карточки не пересоздают снег от каждой десятой м/с. */
private const val WIND_STEP_MS = 0.5
private const val LEAN_STEP = 0.1
