package io.github.dumahuch.pogodaapp.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import io.github.dumahuch.pogodaapp.sky.WetGlassMap
import io.github.dumahuch.pogodaapp.sky.WetMap
import io.github.dumahuch.pogodaapp.sky.WetRunners
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer

/**
 * Картинка неба для капель: маленький снимок того, что за стеклом, и где он лежит на экране ([top] в пикселях от
 * верха окна, [widthPx] ширина неба на экране).
 */
@Stable
class LensSky(val image: ImageBitmap, val top: Float, val widthPx: Int) {
    /** Сколько пикселей экрана занимает одна клетка снимка. */
    val texelPx: Float get() = widthPx.toFloat() / image.width
}

/**
 * Дождь на стекле карточек: общие часы осадков [clock] (секунды), сила дождя, ветер [windKmh] (от него, сколько капель
 * долетает до стекла), с какого момента часов идёт дождь [wetSince] (стекло мокнет от него, на всех вкладках одинаково)
 * и картинка неба для капель (пока её нет, капель не видно). [animate] выключено системой: стекло показывается уже мокрым
 * и неподвижным.
 */
@Stable
class RainOnGlass(
    val clock: State<Double>,
    val strength: Double,
    val lens: State<LensSky?>,
    val animate: Boolean,
    val windKmh: Double = 0.0,
    val wetSince: Double = 0.0,
    /** Морось: редкий мелкий бисер ([glassBeads]), от ветра не зависит, ничего не стекает. */
    val drizzle: Boolean = false,
) {
    /** Где на экране карточки, о которые бьётся дождь с неба ([rainLedge]); через них стекло знает удары и отдаёт воду. */
    val ledges = RainLedges()
}

/**
 * Капли поверх заливки стекла и под содержимым карточки; без дождя ничего не делает. [flash] вспышка молнии: капли светлеют
 * вместе с небом. [smoke] светлота текста (0 светлое небо, 1 тёмное), нужна бисеру мороси.
 */
internal fun Modifier.glassDrops(rain: RainOnGlass?, flash: State<Float>?, smoke: Float): Modifier = when {
    rain == null -> this
    rain.drizzle -> glassBeads(rain, smoke)
    else -> this then GlassDropsElement(rain, flash)
}

private class GlassDropsElement(val rain: RainOnGlass, val flash: State<Float>?) : ModifierNodeElement<GlassDropsNode>() {
    override fun create() = GlassDropsNode(rain, flash)

    override fun update(node: GlassDropsNode) = node.update(rain, flash)

    override fun equals(other: Any?): Boolean = other is GlassDropsElement && other.rain === rain && other.flash === flash

    override fun hashCode(): Int = System.identityHashCode(rain) * 31 + System.identityHashCode(flash)

    override fun InspectorInfo.inspectableProperties() {
        name = "glassDrops"
    }
}

private const val TAG = "GlassDrops"

/** Стекло ниже этого (dp) малое: кнопки, плашки, нижнее меню. Капли там только сидят, их меньше. */
private const val COMPACT_HEIGHT_DP = 80f
private const val COMPACT_SHARE = 0.6

/** Карта капель пересоздаётся, только когда размер изменился больше чем на это (dp). */
private const val SIZE_STEP_DP = 2f

/** Стекающие капли проявляются за столько секунд часов дождя после того, как стекло собрано. */
private const val APPEAR_SECONDS = 4.0

/** Россыпь капель набирается за столько секунд дождя: по одной капле (до 0.8.144 за 4 с разом, Дима 02.12.2026: слишком быстро). */
private const val SOAK_SECONDS = 90.0

/** Насколько далеко капля «видит» небо (перевёрнутая картинка внутри), dp на единицу наклона. */
private const val REFRACTION_DP = 22f

/** Непрозрачность капли: чуть меньше единицы, чтобы стекло под ней не пропадало совсем. */
private const val OPACITY = 0.9f

/** Как сильно стекающая капля смывает мелкие на своём пути при самом сильном дожде. */
private const val CLEARING = 0.7f

/** Не больше стольки чисел путей капель ждёт, пока туман их заберёт. */
private const val MAX_TRAIL_NUMBERS = 1200

private var nextSeed = 1L

/**
 * Мокрое стекло карточки видеокартой (решение Димы 01.12.2026, по его снимкам и видео мокрых окон): тысячи мелких капель
 * и редкие крупные ([WetGlassMap]), стекающие рывками со следами ([WetRunners]). Внутри капли перевёрнутое небо из
 * снимка [LensSky], тёмная кромка и блик. Удары дождя о верхнюю кромку иногда собираются в стекающую каплю, а стёкшая
 * за нижнюю кромку вода уходит в висящие под карточкой капли (через [RainLedges]).
 */
private class GlassDropsNode(private var rain: RainOnGlass, private var flash: State<Float>?) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {

    private val seed = nextSeed++
    private var rootX = 0f
    private var rootY = 0f
    private var look: CardWet? = null
    private var pending: Job? = null
    private var pendingKey: Key? = null
    private var appearFrom = Double.NaN
    private val lens = LensSampler()
    private val paint = Paint()

    private data class Key(val widthDp: Float, val heightDp: Float, val strength: Double, val share: Double)

    fun update(rain: RainOnGlass, flash: State<Float>?) {
        if (rain.strength != this.rain.strength || rain.windKmh != this.rain.windKmh) look = null
        this.rain = rain
        this.flash = flash
        invalidateDraw()
    }

    override fun onDetach() {
        pending?.cancel()
        pending = null
        pendingKey = null
        look = null
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val p = coordinates.positionInRoot()
        rootX = p.x
        rootY = p.y
    }

    override fun ContentDrawScope.draw() {
        val px = density
        val t = rain.clock.value
        val current = lookFor(Key(stepped(size.width / px), stepped(size.height / px), rain.strength, WetGlassMap.scatter(rain.windKmh)), px)
        val sky = rain.lens.value
        if (current != null && sky != null) {
            if (appearFrom.isNaN()) appearFrom = t
            val amount = if (rain.animate) ((t - appearFrom) / APPEAR_SECONDS).coerceIn(0.0, 1.0).toFloat() else 1f
            exchange(current, size.width, size.height)
            val soak = if (rain.animate) ((t - rain.wetSince) / SOAK_SECONDS).coerceIn(0.0, 1.0).toFloat() else 1f
            current.frame(t, amount, soak, flash?.value ?: 0f)
            paint.shader = current.shader.also { it.setInputShader("sky", lens.shaderFor(sky, rootX, rootY)) }
            drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
        }
        drawContent()
    }

    /** Удары сверху становятся стекающими каплями, ушедшие вниз капли отдаются висящим под карточкой. */
    private fun exchange(current: CardWet, width: Float, height: Float) {
        val entry = rain.ledges.at(rootX, rootY, rootX + width, rootY + height) ?: return
        if (rain.animate) {
            for (x in entry.hits) current.runners.hit(x)
            for (x in entry.landed) current.runners.land(x)
        }
        entry.hits.clear()
        entry.landed.clear()
        val exits = current.runners.exits
        if (exits.isNotEmpty()) {
            entry.drains.addAll(exits)
            exits.clear()
        }
        // Запотевшее стекло стирается за стекающей каплей: пути отдаются туману (если он их не забирает, не копятся).
        val path = current.runners.path
        if (path.isNotEmpty()) {
            if (entry.wantsTrails && entry.trails.size < MAX_TRAIL_NUMBERS) entry.trails.addAll(path)
            path.clear()
        }
        if (!entry.wantsTrails) entry.trails.clear()
        current.runners.tracing = entry.wantsTrails
    }

    private fun stepped(dp: Float): Float = (dp / SIZE_STEP_DP).toInt() * SIZE_STEP_DP

    /** Стекло этого размера и силы дождя; карта капель строится в фоне, до неё капель нет. */
    private fun lookFor(key: Key, px: Float): CardWet? {
        if (key.widthDp < 1f || key.heightDp < 1f) return null
        look?.takeIf { it.key == key }?.let { return it }
        if (pendingKey == key) return look
        pending?.cancel()
        pendingKey = key
        val compact = key.heightDp <= COMPACT_HEIGHT_DP
        val animate = rain.animate
        pending = coroutineScope.launch {
            try {
                val map = withContext(Dispatchers.Default) {
                    WetGlassMap.generate(
                        key.widthDp.toDouble(),
                        key.heightDp.toDouble(),
                        key.strength * (if (compact) COMPACT_SHARE else 1.0),
                        seed,
                        key.share,
                    )
                }
                look = CardWet(key, map, px, compact, seed, animate)
                appearFrom = Double.NaN
                invalidateDraw()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Мокрое стекло не собралось", e)
            } finally {
                if (pendingKey == key) pendingKey = null
            }
        }
        return look
    }

    private inner class CardWet(val key: Key, map: WetMap, private val px: Float, compact: Boolean, seed: Long, animate: Boolean) {
        val shader = RuntimeShader(CARD_WET_AGSL)
        val runners = WetRunners(map.cols / map.texelsPerDp, map.rows / map.texelsPerDp, key.strength, seed, compact, map)
        private val heads = FloatArray(WetRunners.MAX_RUNNERS * 4)
        private val boxes = FloatArray(WetRunners.MAX_RUNNERS * 4)
        private val points = FloatArray(WetRunners.MAX_RUNNERS * WetRunners.MAX_POINTS * 4)
        private var moving = animate

        init {
            val texelPx = px / map.texelsPerDp.toFloat()
            shader.setInputShader("water", mapShader(alphaBitmap(map.cols, map.rows, map.water), texelPx, linear = true))
            shader.setInputShader("keys", mapShader(alphaBitmap(map.cols, map.rows, map.keys), texelPx, linear = false))
            shader.setInputShader("order", mapShader(alphaBitmap(map.cols, map.rows, map.order), texelPx, linear = false))
            shader.setFloatUniform("texel", texelPx)
            shader.setFloatUniform("slopeScale", (WetGlassMap.MAX_HEIGHT_DP * map.texelsPerDp / 2).toFloat())
            shader.setFloatUniform("refraction", REFRACTION_DP * px)
            shader.setFloatUniform("clearing", CLEARING * key.strength.toFloat())
            shader.setFloatUniform("px", px)
            shader.setFloatUniform("opacity", OPACITY)
            // Без анимации капли стоят: прогон в начале часов показывает их уже стёкшими.
            runners.advance(0.0)
            upload()
        }

        fun frame(t: Double, amount: Float, soak: Float, flash: Float) {
            if (moving) {
                runners.advance(t)
                upload()
            }
            shader.setFloatUniform("time", t.toFloat())
            shader.setFloatUniform("amount", amount)
            shader.setFloatUniform("soak", soak)
            shader.setFloatUniform("flash", flash)
        }

        private fun upload() {
            runners.pack(px, heads, points, boxes)
            try {
                shader.setFloatUniform("heads", heads)
                shader.setFloatUniform("boxes", boxes)
                shader.setFloatUniform("points", points)
            } catch (e: IllegalArgumentException) {
                // Видеокарта без массивов: остаются неподвижные капли.
                Log.w(TAG, "Стекающие капли недоступны", e)
                moving = false
            }
        }
    }
}

private fun mapShader(bitmap: Bitmap, scale: Float, linear: Boolean): BitmapShader =
    BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also {
        it.filterMode = if (linear) BitmapShader.FILTER_MODE_LINEAR else BitmapShader.FILTER_MODE_NEAREST
        it.setLocalMatrix(Matrix().apply { setScale(scale, scale) })
    }

/** Картинка только из прозрачности (1 байт на клетку): строки картинки могут быть шире данных. */
private fun alphaBitmap(width: Int, height: Int, data: ByteArray): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8)
    val stride = bitmap.rowBytes
    val buffer = ByteBuffer.allocate(stride * height)
    for (row in 0 until height) {
        buffer.position(row * stride)
        buffer.put(data, row * width, width)
    }
    buffer.rewind()
    bitmap.copyPixelsFromBuffer(buffer)
    return bitmap
}
