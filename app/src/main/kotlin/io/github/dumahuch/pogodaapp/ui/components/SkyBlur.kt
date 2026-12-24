package io.github.dumahuch.pogodaapp.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.random.Random

/** Каким цветом стекло красит размытое небо: у карточек от дымчатости и заливки, у кнопок и нижней панели всегда одинаково. */
enum class BlurTint { Card, Button }

/** Чем размывать: краска карточек и кнопок (пусто: небо как есть) и доля зерна. */
internal data class SkyBlurStyle(val card: ColorFilter?, val button: ColorFilter?, val noise: Float) {
    fun colour(tint: BlurTint): ColorFilter? = if (tint == BlurTint.Card) card else button
}

/**
 * Одно размытое небо на всё стекло (шаг 271). Небо рисуется в картинку, картинка размывается целиком один раз на кадр, и
 * каждая карточка берёт из готового свой кусок. Раньше каждая карточка размывала небо сама (Haze): несколько проходов
 * видеокарты на карточку, при переходе между страницами вдвое больше. На Pixel 6 Pro драйверу на это не хватало рабочей
 * памяти, и приложение закрывалось (`VK_ERROR_DEVICE_LOST`, `MEM_GROWTH_FAILED`; claude/topics/gpu-crash.md).
 *
 * Картинки по цепочке: небо в полный размер → уменьшенное с размытием и зерном → готовое в краске карточек и в краске кнопок.
 * Последние две отдельно, потому что готовое карточка только выводит: ни размытия, ни отдельного буфера у неё нет.
 * Ненужная картинка (на экране нет ни одного стекла) не рисуется.
 */
@Stable
class SkyBlur internal constructor(private val graphics: GraphicsContext) {

    private class Layers(val sky: GraphicsLayer, val blurred: GraphicsLayer, val tinted: Map<BlurTint, GraphicsLayer>) {
        val all get() = tinted.values + blurred + sky
    }

    private var layers by mutableStateOf<Layers?>(null)
    private var recorded by mutableStateOf<Recorded?>(null)

    /** Место неба в окне: от него карточка считает свой кусок. */
    internal var origin by mutableStateOf(Offset.Zero)

    /** От чего зависят уменьшенные картинки: пока это то же самое, их записи не повторяются, меняется только само небо. */
    private data class Recorded(val size: IntSize, val density: Float, val noise: Float)

    /** Рисует небо на экран и готовит размытое; зовётся из рисования самого неба. */
    internal fun drawSky(scope: ContentDrawScope, style: SkyBlurStyle) = with(scope) {
        val full = IntSize(ceil(size.width).toInt(), ceil(size.height).toInt())
        if (full.width == 0 || full.height == 0) {
            drawContent()
            return@with
        }
        val current = layers?.takeUnless { ready -> ready.all.any { it.isReleased } } ?: create().also {
            recorded = null
            layers = it
        }
        current.sky.record(full) { this@with.drawContent() }
        val key = Recorded(full, density, style.noise)
        if (recorded != key) {
            recorded = key
            record(this, current, full, style.noise)
        }
        current.tinted.forEach { (tint, layer) -> layer.colorFilter = style.colour(tint) }
        drawLayer(current.sky)
    }

    private fun record(scope: ContentDrawScope, layers: Layers, full: IntSize, noise: Float) = with(scope) {
        val small = blurSize(full)
        layers.blurred.renderEffect = blurEffect(GlassBlur.Radius.toPx() * BLUR_SCALE, noise).asComposeRenderEffect()
        layers.blurred.record(small) {
            scale(small.width / full.width.toFloat(), small.height / full.height.toFloat(), Offset.Zero) { drawLayer(layers.sky) }
        }
        layers.tinted.values.forEach { layer -> layer.record(small) { drawLayer(layers.blurred) } }
    }

    /** Кусок размытого неба под стеклом, которое стоит в [position] (место в окне). Пока неба нет, не рисует ничего. */
    internal fun drawBehind(scope: ContentDrawScope, tint: BlurTint, position: Offset) = with(scope) {
        val layer = layers?.tinted?.getValue(tint)?.takeUnless { it.isReleased } ?: return@with
        val full = recorded?.size ?: return@with
        val shift = origin - position
        clipRect {
            withTransform({
                translate(shift.x, shift.y)
                scale(full.width / layer.size.width.toFloat(), full.height / layer.size.height.toFloat(), Offset.Zero)
            }) { drawLayer(layer) }
        }
    }

    /** Освобождает видеопамять: приложение ушло с экрана или стекло без размытия. Следующий кадр неба соберёт всё заново. */
    internal fun release() {
        layers?.all?.forEach(graphics::releaseGraphicsLayer)
        layers = null
        recorded = null
    }

    private fun create() = Layers(sky = buffer(), blurred = buffer(), tinted = BlurTint.entries.associateWith { buffer() })

    /** Картинка в своём буфере: видеокарта рисует её раз в кадр, сколько бы карточек её ни брали. */
    private fun buffer(): GraphicsLayer = graphics.createGraphicsLayer().apply { compositingStrategy = CompositingStrategy.Offscreen }
}

/** Небо размывается на 79 % стороны: так же, как раньше у Haze. Мельче зерно стекла становилось крупнее (замер 18.11.2026). */
internal const val BLUR_SCALE = 0.79f

/** Размер уменьшенной картинки для неба [full], не меньше одного пикселя. */
internal fun blurSize(full: IntSize): IntSize =
    IntSize((full.width * BLUR_SCALE).roundToInt().coerceAtLeast(1), (full.height * BLUR_SCALE).roundToInt().coerceAtLeast(1))

/** Размытие радиусом [radius] пикселей, поверх него зерно с долей [noise] (мягкий свет). */
private fun blurEffect(radius: Float, noise: Float): RenderEffect {
    val blur = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
    if (noise <= 0f) return blur
    // Зерно лежит в точках экрана, а не уменьшенной картинки.
    val grain = BitmapShader(grainBitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
        setLocalMatrix(Matrix().apply { setScale(1f / BLUR_SCALE, 1f / BLUR_SCALE) })
    }
    val faint = ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setScale(1f, 1f, 1f, noise) })
    return RenderEffect.createBlendModeEffect(
        blur,
        RenderEffect.createColorFilterEffect(faint, RenderEffect.createShaderEffect(grain)),
        BlendMode.SOFT_LIGHT,
    )
}

private const val GRAIN_SIDE = 64

/** Плитка зерна: у каждой точки случайная яркость и случайная прозрачность, всегда одни и те же. */
private val grainBitmap: Bitmap by lazy {
    val random = Random(GRAIN_SIDE)
    val pixels = IntArray(GRAIN_SIDE * GRAIN_SIDE) {
        val light = random.nextInt(256)
        android.graphics.Color.argb(random.nextInt(256), light, light, light)
    }
    Bitmap.createBitmap(pixels, GRAIN_SIDE, GRAIN_SIDE, Bitmap.Config.ARGB_8888)
}

/** Небо: рисуется как обычно и заодно становится источником размытия [blur]. Свой слой: смена цвета стекла не перерисовывает всё окно. */
internal fun Modifier.skyBlurSource(blur: SkyBlur, style: SkyBlurStyle): Modifier = this.graphicsLayer() then SkySourceElement(blur, style)

private data class SkySourceElement(val blur: SkyBlur, val style: SkyBlurStyle) : ModifierNodeElement<SkySourceNode>() {
    override fun create() = SkySourceNode(blur, style)

    override fun update(node: SkySourceNode) {
        node.blur = blur
        node.style = style
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "skyBlurSource"
    }
}

private class SkySourceNode(var blur: SkyBlur, var style: SkyBlurStyle) :
    Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode, LayoutAwareModifierNode {

    override fun onPlaced(coordinates: LayoutCoordinates) = place(coordinates)

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) = place(coordinates)

    private fun place(coordinates: LayoutCoordinates) {
        blur.origin = coordinates.positionInRoot()
    }

    override fun ContentDrawScope.draw() = blur.drawSky(this, style)
}

/** Размытое небо под содержимым; куска за краем этого места нет, по форме карточки режет её `clip`. */
internal fun Modifier.skyBlurBehind(blur: SkyBlur, tint: BlurTint): Modifier = this then SkyBehindElement(blur, tint)

private data class SkyBehindElement(val blur: SkyBlur, val tint: BlurTint) : ModifierNodeElement<SkyBehindNode>() {
    override fun create() = SkyBehindNode(blur, tint)

    override fun update(node: SkyBehindNode) {
        node.blur = blur
        node.tint = tint
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "skyBlurBehind"
    }
}

/** Место карточки запоминается при раскладке и при сдвиге; небо под стоящей карточкой меняется без её перерисовки. */
private class SkyBehindNode(var blur: SkyBlur, var tint: BlurTint) :
    Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode, LayoutAwareModifierNode {

    private var position = Offset.Unspecified

    override fun onPlaced(coordinates: LayoutCoordinates) = place(coordinates)

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) = place(coordinates)

    private fun place(coordinates: LayoutCoordinates) {
        val now = coordinates.positionInRoot()
        if (now == position) return
        position = now
        invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        if (position != Offset.Unspecified) blur.drawBehind(this, tint, position)
        drawContent()
    }
}
