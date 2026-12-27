package io.github.dumahuch.pogodaapp.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize
import io.github.dumahuch.pogodaapp.sky.MistWipe
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Random
import kotlin.math.abs

/**
 * Туман на стекле карточек: густота [level] (0…1, плавно проступает и сходит), снимок неба для капель и свечения [lens]
 * (общий с дождём), [animate] выключено системой: капли не срываются и туман сразу зрелый. Зрелость считается от появления
 * тумана ([SystemClock.elapsedRealtime]), а не от открытия экрана: на всех вкладках она одна.
 */
@Stable
class FogOnGlass(val level: State<Float>, val lens: State<LensSky?>, val animate: Boolean) {
    private val since = SystemClock.elapsedRealtime()

    /** Зрелость тумана 0…1: за [RIPEN_MILLIS] капли сливаются, их становится меньше, а сами они крупнее. */
    val ripe: Float get() = if (!animate) 1f else ((SystemClock.elapsedRealtime() - since) / RIPEN_MILLIS.toFloat()).coerceIn(0f, 1f)
}

/** Туман созревает за столько миллисекунд, пока созревает, стекло перерисовывается раз в [RIPEN_STEP_MILLIS]. */
private const val RIPEN_MILLIS = 120_000L
private const val RIPEN_STEP_MILLIS = 2_000L

/**
 * Запотевшее стекло под содержимым карточки (решение Димы 02.12.2026: по его снимкам запотевших окон, палец стирает
 * дочиста). Касания только читаются, прокрутка и нажатия работают как раньше. С [patch] касания ловит [fogWiping] на
 * внешней коробке.
 */
internal fun Modifier.glassFog(fog: FogOnGlass?, tint: Color, patch: FogPatch? = null, rain: RainOnGlass? = null): Modifier =
    if (fog == null) this else this then GlassMistElement(fog, tint, patch, draws = true, rain = rain)

/** Только ловит палец для тумана, который рисует [glassFog] с тем же [patch]. */
internal fun Modifier.fogWiping(fog: FogOnGlass?, patch: FogPatch): Modifier =
    if (fog == null) this else this then GlassMistElement(fog, Color.Unspecified, patch, draws = false)

private class GlassMistElement(val fog: FogOnGlass, val tint: Color, val patch: FogPatch?, val draws: Boolean, val rain: RainOnGlass? = null) :
    ModifierNodeElement<GlassMistNode>() {
    override fun create() = GlassMistNode(fog, tint, patch ?: FogPatch(), draws, listens = patch == null || !draws, rain = rain)

    override fun update(node: GlassMistNode) = node.update(fog, tint, rain)

    override fun equals(other: Any?): Boolean =
        other is GlassMistElement && other.fog === fog && other.tint == tint && other.patch === patch && other.draws == draws && other.rain === rain

    override fun hashCode(): Int =
        (((System.identityHashCode(fog) * 31 + tint.hashCode()) * 31 + System.identityHashCode(patch)) * 31 + draws.hashCode()) * 31 +
            System.identityHashCode(rain)

    override fun InspectorInfo.inspectableProperties() {
        name = "glassFog"
    }
}

private const val TAG = "GlassMist"

/** Ниже этой густоты тумана нет совсем. */
private const val MIN_LEVEL = 0.02f

/** Один путь капли в списке: x1, y1, x2, y2, полуширина. */
private const val TRAIL_STEP = 5

/** Насколько далеко капля «видит» небо, dp на единицу наклона (как у дождевых капель). */
private const val REFRACTION_DP = 22f

/** Белый для стекла без своего цвета. */
private val NO_TINT = Color(0xFFF1F5F9)

private var nextMistSeed = 1L

private class GlassMistNode(
    private var fog: FogOnGlass,
    private var tint: Color,
    private val patch: FogPatch,
    private val draws: Boolean,
    private val listens: Boolean,
    private var rain: RainOnGlass?,
) : Modifier.Node(), DrawModifierNode, PointerInputModifierNode, GlobalPositionAwareModifierNode {

    private val seed = nextMistSeed++
    private var rootX = 0f
    private var rootY = 0f
    private var shader: RuntimeShader? = null
    private var mask: Bitmap? = null
    private var pixels = IntArray(0)
    private var dirty = true
    private val heads = FloatArray(MistWipe.MAX_DRIPS * 4)
    private var headsOk = true
    private val lens = LensSampler()
    private var plain: Shader? = null
    private var plainColor = 0
    private val paint = Paint()
    private var recovery: Job? = null
    private val listener: () -> Unit = ::wiped

    /** Запись этой карточки у дождя, которой туман сказал, что ждёт пути капель. */
    private var listening: RainLedges.Entry? = null

    fun update(fog: FogOnGlass, tint: Color, rain: RainOnGlass?) {
        if (rain !== this.rain) listening?.wantsTrails = false
        listening = null
        this.fog = fog
        this.tint = tint
        this.rain = rain
        invalidateDraw()
    }

    override fun onAttach() {
        if (!draws) return
        patch.onMistWiped = listener
        if (patch.mist?.active == true) wiped()
        // Густой туман: изредка капля срывается сама.
        coroutineScope.launch {
            val random = Random(seed)
            while (true) {
                val pause = MistWipe.RUN_EVERY_MIN_S + (MistWipe.RUN_EVERY_MAX_S - MistWipe.RUN_EVERY_MIN_S) * random.nextDouble()
                delay((pause * 1000).toLong())
                val glass = patch.mist ?: continue
                val ready = fog.animate && fog.level.value >= MistWipe.RUN_LEVEL && glass.heightDp > MistWipe.RUN_MIN_HEIGHT_DP
                if (ready && glass.startRun()) wiped()
            }
        }
        // Пока туман созревает, капли понемногу крупнеют и редеют.
        coroutineScope.launch {
            while (fog.ripe < 1f) {
                delay(RIPEN_STEP_MILLIS)
                invalidateDraw()
            }
        }
    }

    override fun onDetach() {
        if (patch.onMistWiped === listener) patch.onMistWiped = null
        listening?.wantsTrails = false
        listening = null
        recovery = null
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val p = coordinates.positionInRoot()
        rootX = p.x
        rootY = p.y
    }

    /** Палец или капля что-то стёрли: стекло живёт по кадрам, пока всё не запотеет снова. */
    private fun wiped() {
        dirty = true
        invalidateDraw()
        recover()
    }

    private fun recover() {
        if (recovery?.isActive == true) return
        recovery = coroutineScope.launch {
            var last = -1L
            while (true) {
                val now = withFrameNanos { it }
                if (last < 0) {
                    last = now
                    continue
                }
                val glass = patch.mist ?: break
                val still = glass.step((now - last) / 1e9, fog.level.value.toDouble(), fog.animate)
                last = now
                dirty = true
                invalidateDraw()
                if (!still) break
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val level = fog.level.value
        if (draws && level >= MIN_LEVEL && size.width >= 1f && size.height >= 1f) {
            val glass = glassFor(size.width / density, size.height / density)
            takeRainTrails(glass)
            val look = shader ?: RuntimeShader(CARD_MIST_AGSL).also { shader = it }
            val made = mask
            if (made != null && dirty) {
                glass.pack(pixels)
                made.setPixels(pixels, 0, glass.cols, 0, 0, glass.cols, glass.rows)
                // Новая обёртка: видеокарта заново берёт изменённую картинку.
                val cellPx = (glass.cell * density).toFloat()
                look.setInputShader(
                    "mask",
                    BitmapShader(made, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also {
                        it.filterMode = BitmapShader.FILTER_MODE_LINEAR
                        it.setLocalMatrix(Matrix().apply { setScale(cellPx, cellPx) })
                    },
                )
                dirty = false
            }
            val glassTint = (if (tint.isSpecified) tint else NO_TINT).copy(alpha = 1f)
            look.setFloatUniform("px", density)
            look.setFloatUniform("size", size.width, size.height)
            look.setFloatUniform("level", level)
            look.setFloatUniform("ripe", fog.ripe)
            look.setFloatUniform("tint", glassTint.red, glassTint.green, glassTint.blue)
            look.setFloatUniform("refraction", REFRACTION_DP * density)
            if (headsOk) {
                glass.packDrips(density, heads)
                try {
                    look.setFloatUniform("heads", heads)
                } catch (e: IllegalArgumentException) {
                    // Видеокарта без массивов: дорожки видны, сами стекающие капли нет.
                    Log.w(TAG, "Стекающие капли недоступны", e)
                    headsOk = false
                }
            }
            look.setInputShader("sky", skyFor(glassTint))
            look.setFloatUniform("skyTexel", fog.lens.value?.texelPx ?: 1f)
            paint.shader = look
            drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
        }
        if (level < MIN_LEVEL) {
            listening?.wantsTrails = false
            listening = null
        }
        drawContent()
    }

    /**
     * Дождевые капли, стёкшие по этому стеклу с прошлого кадра, стирают за собой дорожки. Карточку у дождя находят по границам
     * в окне; пока туман виден, дождь записывает пути капель (на кадр позже: капли рисуются после тумана).
     */
    private fun ContentDrawScope.takeRainTrails(glass: MistWipe) {
        val entry = rain?.ledges?.at(rootX, rootY, rootX + size.width, rootY + size.height)
        if (entry == null) {
            listening?.wantsTrails = false
            listening = null
            return
        }
        if (entry !== listening) {
            listening?.wantsTrails = false
            listening = entry
        }
        entry.wantsTrails = true
        val trails = entry.trails
        var changed = false
        var i = 0
        while (i + 4 < trails.size) {
            if (glass.trail(trails[i], trails[i + 1], trails[i + 2], trails[i + 3], trails[i + 4])) changed = true
            i += TRAIL_STEP
        }
        trails.clear()
        if (changed) {
            dirty = true
            recover()
        }
    }

    /** Небо за стеклом из снимка; пока снимка нет, ровный цвет стекла. */
    private fun skyFor(glassTint: Color): Shader {
        fog.lens.value?.let { return lens.shaderFor(it, rootX, rootY) }
        val color = glassTint.toArgb()
        return plain?.takeIf { plainColor == color }
            ?: LinearGradient(0f, 0f, 1f, 0f, color, color, Shader.TileMode.CLAMP).also {
                plain = it
                plainColor = color
            }
    }

    /** Стекло этого размера; новое (без следов) при заметной смене размера. */
    private fun glassFor(widthDp: Float, heightDp: Float): MistWipe {
        val current = patch.mist?.takeIf { abs(it.widthDp - widthDp) < 1 && abs(it.heightDp - heightDp) < 1 }
        if (current != null && mask != null) return current
        val fresh = current ?: MistWipe(widthDp.toDouble(), heightDp.toDouble(), seed)
        patch.mist = fresh
        pixels = IntArray(fresh.cols * fresh.rows)
        mask = Bitmap.createBitmap(fresh.cols, fresh.rows, Bitmap.Config.ARGB_8888)
        dirty = true
        return fresh
    }

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (!listens || pass != PointerEventPass.Initial || fog.level.value < MIN_LEVEL) return
        val glass = patch.mist ?: return
        val px = requireDensity().density
        var touched = false
        for (change in pointerEvent.changes) {
            if (!change.pressed) continue
            val from = if (change.previousPressed) change.previousPosition else change.position
            if (!change.previousPressed) glass.press()
            glass.wipe((from.x / px).toDouble(), (from.y / px).toDouble(), (change.position.x / px).toDouble(), (change.position.y / px).toDouble())
            touched = true
        }
        if (touched && glass.active) patch.onMistWiped?.invoke()
    }

    override fun onCancelPointerInput() = Unit
}

/** Снимок неба, сдвинутый так, что точка стекла видит то небо, что прямо за ней (капли дождя и туман). */
internal class LensSampler {
    private var image: ImageBitmap? = null
    private var shader: BitmapShader? = null
    private val matrix = Matrix()

    fun shaderFor(sky: LensSky, rootX: Float, rootY: Float): BitmapShader {
        val ready = shader?.takeIf { sky.image === image }
            ?: BitmapShader(sky.image.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also {
                it.filterMode = BitmapShader.FILTER_MODE_LINEAR
                shader = it
                image = sky.image
            }
        matrix.setScale(sky.texelPx, sky.texelPx)
        matrix.postTranslate(-rootX, sky.top - rootY)
        ready.setLocalMatrix(matrix)
        return ready
    }
}
