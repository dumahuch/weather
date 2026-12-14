package io.github.dumahuch.pogodaapp.ui.components

import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.sky.GlassFrost

/** Размытие тени под текстом. */
private val InkBlur = 3.dp

/** Тонкие линии букв после размытия почти прозрачны: тень берёт их прозрачность с таким множителем. */
private const val INK_BOOST = 2.2f

/** Слабее этого тени не рисуем: содержимое идёт как обычно, без лишнего буфера. */
private const val MIN_INK = 0.02f

/**
 * Мягкая тёмная тень под содержимым стекла, пока его затягивает иней (Дима 14.12.2026: белый текст тонул в узоре). Сила растёт с
 * густотой инея ([GlassFrost.inkShadow]) и со светлотой текста [smoke] (тёмному тексту на белом инее тень не нужна). Ставится
 * последним в цепочке стекла: тень получает только содержимое, иней и снежинки остаются без неё.
 */
internal fun Modifier.frostInk(frost: State<Float>?, smoke: Float): Modifier =
    if (frost == null || smoke <= 0f) this else this then FrostInkElement(frost, smoke.coerceAtMost(1f))

private class FrostInkElement(val frost: State<Float>, val smoke: Float) : ModifierNodeElement<FrostInkNode>() {
    override fun create() = FrostInkNode(frost, smoke)

    override fun update(node: FrostInkNode) {
        node.frost = frost
        node.smoke = smoke
        node.invalidateDraw()
    }

    override fun equals(other: Any?): Boolean = other is FrostInkElement && other.frost === frost && other.smoke == smoke

    override fun hashCode(): Int = System.identityHashCode(frost) * 31 + smoke.hashCode()

    override fun InspectorInfo.inspectableProperties() {
        name = "frostInk"
    }
}

private class FrostInkNode(var frost: State<Float>, var smoke: Float) : Modifier.Node(), DrawModifierNode {
    private var body: GraphicsLayer? = null
    private var halo: GraphicsLayer? = null
    private var haloRadius = -1f

    override fun ContentDrawScope.draw() {
        val strength = GlassFrost.inkShadow(frost.value) * smoke
        if (strength < MIN_INK) {
            drawContent()
            return
        }
        val graphics = requireGraphicsContext()
        val content = body ?: graphics.createGraphicsLayer().also { body = it }
        val shadow = halo ?: graphics.createGraphicsLayer().also { halo = it }
        content.record { this@draw.drawContent() }
        val radius = InkBlur.toPx()
        if (radius != haloRadius) {
            shadow.renderEffect = inkEffect(radius)
            haloRadius = radius
        }
        shadow.alpha = strength
        shadow.record { drawLayer(content) }
        drawLayer(shadow)
        drawLayer(content)
    }

    override fun onDetach() {
        val graphics = requireGraphicsContext()
        body?.let(graphics::releaseGraphicsLayer)
        halo?.let(graphics::releaseGraphicsLayer)
        body = null
        halo = null
        haloRadius = -1f
    }

    /** Размытое содержимое, перекрашенное в чёрный с усиленной прозрачностью. */
    private fun inkEffect(radius: Float) = RenderEffect.createColorFilterEffect(
        ColorMatrixColorFilter(
            floatArrayOf(
                0f, 0f, 0f, 0f, 0f,
                0f, 0f, 0f, 0f, 0f,
                0f, 0f, 0f, 0f, 0f,
                0f, 0f, 0f, INK_BOOST, 0f,
            ),
        ),
        RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL),
    ).asComposeRenderEffect()
}
