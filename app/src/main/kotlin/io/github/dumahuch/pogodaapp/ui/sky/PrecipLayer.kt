package io.github.dumahuch.pogodaapp.ui.sky

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import io.github.dumahuch.pogodaapp.sky.Flake
import io.github.dumahuch.pogodaapp.sky.Gusts
import io.github.dumahuch.pogodaapp.sky.Ledge
import io.github.dumahuch.pogodaapp.sky.LedgeRain
import io.github.dumahuch.pogodaapp.sky.Pose
import io.github.dumahuch.pogodaapp.sky.PrecipClock
import io.github.dumahuch.pogodaapp.sky.PrecipKind
import io.github.dumahuch.pogodaapp.sky.PrecipSpec
import io.github.dumahuch.pogodaapp.sky.RainField
import io.github.dumahuch.pogodaapp.sky.SnowField
import io.github.dumahuch.pogodaapp.sky.strengthStep
import io.github.dumahuch.pogodaapp.sky.wetnessStep
import io.github.dumahuch.pogodaapp.ui.components.RainLedges
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Не чаще: слой лежит под размытием стекла (Haze), и каждое его обновление заставляет пересчитать размытие под карточками.
 * 30 мс: на 60 Гц обновление через кадр, на 120 Гц через четыре. Размытые штрихи и мягкие снежинки при 30 кадрах в секунду
 * выглядят плавно; если на Pixel время кадра не уложится, это число единственная ручка (см. claude/topics/weather-fx.md).
 */
private const val FRAME_INTERVAL_NANOS = 30_000_000L

/** Момент, на котором стоит слой, пока анимации выключены (энергосбережение, «убрать анимацию»): кадр как на фотографии. */
private const val STILL_SECONDS = 3.0

/** Поле частиц пересоздаётся, только когда размер изменился больше чем на эту величину (dp). */
private const val SIZE_STEP_DP = 10

/** Ближние слои дождя рисуются ещё и широким бледным штрихом: так передаётся расфокус. */
private const val HALO_DEPTH = 0.65
private const val HALO_WIDTH = 2.2f
private const val HALO_ALPHA = 0.35f

/** Дальние слои дождя достаточно одного штриха, у ближних хвост плавно гаснет тремя отрезками. */
private const val TAIL_DEPTH = 0.4
private val TAIL_ALPHA = floatArrayOf(0.2f, 0.6f, 1.0f)

/** Цвет струй: на светлом небе темнее его, на тёмном светлее; множитель прозрачности подобран по макету. */
private val LIGHT_SKY_RAIN = Color(0xFF465564)
private val DARK_SKY_RAIN = Color(0xFFE2EAF2)
private const val LIGHT_SKY_GAIN = 0.75f
private const val DARK_SKY_GAIN = 0.9f

private val SNOW_TINT = Color(0xFFF6FAFF)
private val SNOW_SHADE = Color(0xFF3C4E68)
private const val SHADE_ALPHA = 0.34f
private const val SPRITE_PX = 64

/**
 * На светлом небе снежинка белая и под ней мягкая тень (доска 11: с тонкой серой кромкой снег днём почти не был виден и походил
 * на пузырьки). Диск занимает такую долю картинки, тень сдвинута вниз на такую долю её радиуса.
 */
private const val SHADED_DISC_SHARE = 0.62f
private const val SHADE_DROP = 0.12f
private const val NEAR_DEPTH = 0.75
private const val MID_DEPTH = 0.5
private const val NEAR_ALPHA = 0.55f
private const val MID_ALPHA = 0.92f
private const val FAR_ALPHA = 0.85f
private const val CRYSTAL_ALPHA = 0.35f
private const val CRYSTAL_ARMS = 3
private const val CRYSTAL_ARM_LENGTH = 0.85f
private const val CRYSTAL_WIDTH_DP = 0.8f

/**
 * Часы осадков в секундах: общие для неба и капель на стекле. Идут, пока [running] (есть осадки, приложение на виду,
 * анимации не выключены системой); иначе стоят на одном моменте.
 */
@Composable
internal fun rememberPrecipClock(running: Boolean): State<Double> {
    val clock = remember { mutableDoubleStateOf(STILL_SECONDS) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        val timer = PrecipClock(FRAME_INTERVAL_NANOS, clock.doubleValue)
        while (true) withFrameNanos { now -> timer.seconds(now)?.let { clock.doubleValue = it } }
    }
    return clock
}

/**
 * Дождь или снег поверх неба по часам [clock]; небо при этом не перерисовывается. Лежит внутри источника размытия,
 * поэтому стекло карточек размывает и осадки. Дождь идёт за карточками [ledges]: ближние капли разбиваются о их верхние
 * кромки, под нижними копятся и падают капли ([LedgeRain]).
 */
@Composable
internal fun PrecipLayer(
    spec: PrecipSpec?,
    clock: State<Double>,
    lightSky: Boolean,
    modifier: Modifier = Modifier,
    ledges: RainLedges? = null,
) {
    if (spec == null) return
    val density = LocalDensity.current.density
    var size by remember { mutableStateOf(IntSize.Zero) }
    val widthDp = size.width / density / SIZE_STEP_DP
    val heightDp = size.height / density / SIZE_STEP_DP
    val stepWidth = widthDp.roundToInt() * SIZE_STEP_DP.toDouble()
    val stepHeight = heightDp.roundToInt() * SIZE_STEP_DP.toDouble()
    val step = strengthStep(spec.strength)
    val rain = remember(spec.kind, spec.drizzle, step, stepWidth, stepHeight) {
        if (spec.kind == PrecipKind.Rain && stepWidth > 0) RainField.create(step, stepWidth, stepHeight, drizzle = spec.drizzle) else null
    }
    val wet = wetnessStep(spec.snowWetness)
    val snow = remember(spec.kind, step, wet, stepWidth, stepHeight) {
        if (spec.kind == PrecipKind.Snow && stepWidth > 0) SnowField.create(step, stepWidth, stepHeight, wetness = wet) else null
    }
    val sprites = remember(spec.kind, lightSky) { if (spec.kind == PrecipKind.Snow) Sprites(lightSky) else null }
    val pose = remember { Pose() }
    val paint = remember { Paint().apply { isAntiAlias = true; filterQuality = FilterQuality.Low } }
    // Морось о кромки карточек не разбивается и воды под ними не копит: капли слишком мелкие и медленные.
    val catcher = remember(rain, spec.drizzle) { rain?.takeUnless { spec.drizzle }?.let { LedgeCatcher() } }
    Box(
        modifier
            .onSizeChanged { size = it }
            .onGloballyPositioned { catcher?.origin = it.positionInRoot() }
            .drawBehind {
                val t = clock.value
                if (rain != null) {
                    val cards = catcher?.ledges(ledges, density).orEmpty()
                    catcher?.step(rain, spec, t, cards)
                    drawRain(rain, spec, t, lightSky, pose, cards, catcher?.rain)
                } else if (snow != null && sprites != null) {
                    drawSnow(snow, sprites, spec, t, pose, paint)
                }
            },
    )
}

private fun DrawScope.drawRain(
    field: RainField,
    spec: PrecipSpec,
    t: Double,
    lightSky: Boolean,
    pose: Pose,
    cards: List<Ledge>,
    catcher: LedgeRain?,
) {
    val px = density
    // Наклон в этот миг (с порывом): голова падает по прямой, а хвост тянется назад вдоль неё.
    val tilt = spec.rainTilt * Gusts.rainFactor(t)
    val unit = 1.0 / sqrt(1.0 + tilt * tilt)
    val dirX = (tilt * unit).toFloat()
    val dirY = unit.toFloat()
    val base = if (lightSky) LIGHT_SKY_RAIN else DARK_SKY_RAIN
    val gain = if (lightSky) LIGHT_SKY_GAIN else DARK_SKY_GAIN
    for (drop in field.drops) {
        field.head(drop, t, spec.rainTilt, pose)
        var hx = pose.x.toFloat() * px
        var hy = pose.y.toFloat() * px
        val tx = hx - dirX * drop.length.toFloat() * px
        val ty = hy - dirY * drop.length.toFloat() * px
        if (catcher != null && drop.depth >= LedgeRain.COLLIDE_DEPTH) {
            // Ближняя капля кончается на верхней кромке первой карточки на своём пути (там она разбилась).
            val stop = catcher.firstTop(pose.x, cards).toFloat() * px
            if (ty >= stop) continue
            if (hy > stop) {
                val k = (stop - ty) / (hy - ty)
                hx = tx + (hx - tx) * k
                hy = stop
            }
        }
        val width = drop.width.toFloat() * px
        val alpha = drop.alpha.toFloat() * gain
        if (drop.depth >= HALO_DEPTH) {
            drawLine(base.copy(alpha = alpha * HALO_ALPHA), Offset(tx, ty), Offset(hx, hy), width * HALO_WIDTH)
        }
        if (drop.depth < TAIL_DEPTH) {
            drawLine(base.copy(alpha = alpha * TAIL_ALPHA[1]), Offset(tx, ty), Offset(hx, hy), width)
        } else {
            val parts = TAIL_ALPHA.size
            for (i in 0 until parts) {
                val from = Offset(tx + (hx - tx) * i / parts, ty + (hy - ty) * i / parts)
                val to = Offset(tx + (hx - tx) * (i + 1) / parts, ty + (hy - ty) * (i + 1) / parts)
                drawLine(base.copy(alpha = alpha * TAIL_ALPHA[i]), from, to, width)
            }
        }
    }
    if (catcher != null) drawLedgeWater(catcher, cards, t, lightSky)
}

private fun DrawScope.drawSnow(field: SnowField, sprites: Sprites, spec: PrecipSpec, t: Double, pose: Pose, paint: Paint) {
    val px = density
    val tilt = spec.snowTilt
    drawIntoCanvas { canvas ->
        for (flake in field.flakes) {
            field.centre(flake, t, tilt, pose)
            val outer = flake.radius.toFloat() * px * sprites.outerScale
            val near = flake.depth >= NEAR_DEPTH
            paint.alpha = when {
                near -> NEAR_ALPHA
                flake.depth >= MID_DEPTH -> MID_ALPHA
                else -> FAR_ALPHA
            }
            canvas.save()
            canvas.translate(pose.x.toFloat() * px - outer, pose.y.toFloat() * px - outer)
            val scale = 2 * outer / SPRITE_PX
            canvas.scale(scale, scale)
            canvas.drawImage(if (near) sprites.bokeh else sprites.soft, Offset.Zero, paint)
            canvas.restore()
        }
    }
    // Лучи у самых крупных.
    for (flake in field.flakes) if (flake.crystal) drawCrystal(field, flake, t, tilt, pose)
}

private fun DrawScope.drawCrystal(field: SnowField, flake: Flake, t: Double, tilt: Double, pose: Pose) {
    field.centre(flake, t, tilt, pose)
    val px = density
    val cx = pose.x.toFloat() * px
    val cy = pose.y.toFloat() * px
    val arm = flake.radius.toFloat() * px * CRYSTAL_ARM_LENGTH
    val color = SNOW_TINT.copy(alpha = CRYSTAL_ALPHA)
    val angle = flake.phase + flake.spin * t
    for (i in 0 until CRYSTAL_ARMS) {
        val a = angle + Math.PI * i / CRYSTAL_ARMS
        val dx = (cos(a) * arm).toFloat()
        val dy = (sin(a) * arm).toFloat()
        drawLine(color, Offset(cx - dx, cy - dy), Offset(cx + dx, cy + dy), CRYSTAL_WIDTH_DP * px)
    }
}

/** Картинки снежинок: мягкая (дальние и средние) и расфокусированная с колечком (ближние), на светлом небе с тенью. */
private class Sprites(lightSky: Boolean) {
    val soft: ImageBitmap = disc(near = false, shaded = lightSky)
    val bokeh: ImageBitmap = disc(near = true, shaded = lightSky)

    /** Во сколько раз картинка больше самого диска (диск плюс тень). */
    val outerScale: Float = if (lightSky) 1f / SHADED_DISC_SHARE else 1f
}

private fun disc(near: Boolean, shaded: Boolean): ImageBitmap {
    val bitmap = ImageBitmap(SPRITE_PX, SPRITE_PX)
    val canvas = Canvas(bitmap)
    val centre = Offset(SPRITE_PX / 2f, SPRITE_PX / 2f)
    val outer = SPRITE_PX / 2f
    val paint = Paint().apply { isAntiAlias = true }
    if (shaded) {
        val drop = Offset(centre.x, centre.y + outer * SHADE_DROP)
        val reach = outer * (1 - SHADE_DROP)
        val shade = SNOW_SHADE.copy(alpha = SHADE_ALPHA)
        paint.shader = RadialGradientShader(drop, reach, listOf(shade, shade, SNOW_SHADE.copy(alpha = 0f)), listOf(0f, 0.5f, 1f))
        canvas.drawCircle(drop, reach, paint)
    }
    val radius = if (shaded) outer * SHADED_DISC_SHARE else outer
    val white = if (shaded) Color.White else SNOW_TINT
    val colors: List<Color>
    val stops: List<Float>
    if (near) {
        colors = if (shaded) listOf(white.copy(alpha = 0.92f), white.copy(alpha = 0.88f), white.copy(alpha = 0.95f), white.copy(alpha = 0f))
        else listOf(white.copy(alpha = 0.55f), white.copy(alpha = 0.5f), white.copy(alpha = 0.68f), white.copy(alpha = 0f))
        stops = listOf(0f, 0.55f, 0.8f, 1f)
    } else {
        colors = listOf(white, white.copy(alpha = 0.9f), white.copy(alpha = 0f))
        stops = listOf(0f, 0.55f, 1f)
    }
    paint.shader = RadialGradientShader(centre, radius, colors, stops)
    canvas.drawCircle(centre, radius, paint)
    return bitmap
}
