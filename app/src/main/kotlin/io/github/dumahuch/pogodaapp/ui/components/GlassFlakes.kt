package io.github.dumahuch.pogodaapp.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private var nextFlakeSeed = 1

/**
 * Снежинки, прилипшие к стеклу карточки в снег у нуля и в мороз ([SnowOnCards.stuck]): маленькие шестилучевые звёздочки
 * поверх стекла и инея, под текстом. Появляются по одной в случайном порядке, редкие (одна на [AREA_PER_FLAKE_DP2] dp²,
 * не больше [MAX_FLAKES]), чтобы текст читался. Свои у каждой карточки; перерисовка только при смене доли.
 */
internal fun Modifier.glassFlakes(snow: SnowOnCards?): Modifier = if (snow == null) this else this then GlassFlakesElement(snow)

private class GlassFlakesElement(val snow: SnowOnCards) : ModifierNodeElement<GlassFlakesNode>() {
    override fun create() = GlassFlakesNode(snow)

    override fun update(node: GlassFlakesNode) = node.update(snow)

    override fun equals(other: Any?): Boolean = other is GlassFlakesElement && other.snow === snow

    override fun hashCode(): Int = System.identityHashCode(snow)

    override fun InspectorInfo.inspectableProperties() {
        name = "glassFlakes"
    }
}

private class Stuck(val u: Float, val v: Float, val radius: Float, val turn: Float, val from: Float)

private class GlassFlakesNode(private var snow: SnowOnCards) : Modifier.Node(), DrawModifierNode {
    private val random = Random(nextFlakeSeed++ * SEED_STEP)
    private val flakes = List(MAX_FLAKES) {
        Stuck(
            u = random.nextFloat(),
            v = random.nextFloat(),
            radius = RADIUS_MIN + random.nextFloat() * (RADIUS_MAX - RADIUS_MIN),
            turn = random.nextFloat() * TURN,
            from = random.nextFloat() * (1 - APPEAR),
        )
    }

    fun update(snow: SnowOnCards) {
        this.snow = snow
        invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        drawFlakes()
        drawContent()
    }

    private fun ContentDrawScope.drawFlakes() {
        val stuck = snow.stuck.value
        if (stuck <= 0f || size.minDimension <= 0f) return
        val px = density
        val count = (size.width * size.height / (px * px) / AREA_PER_FLAKE_DP2).toInt().coerceIn(MIN_FLAKES, MAX_FLAKES)
        for (i in 0 until count) {
            val flake = flakes[i]
            val shown = ((stuck - flake.from) / APPEAR).coerceIn(0f, 1f)
            if (shown <= 0f) continue
            val centre = Offset(flake.u * size.width, flake.v * size.height)
            val r = flake.radius * px * (HALF + HALF * shown)
            val color = Color.White.copy(alpha = ALPHA * shown)
            for (arm in 0 until ARMS) {
                val angle = flake.turn + arm * ARM_STEP
                val dx = cos(angle) * r
                val dy = sin(angle) * r
                drawLine(color, Offset(centre.x - dx, centre.y - dy), Offset(centre.x + dx, centre.y + dy), STROKE_DP * px, StrokeCap.Round)
            }
            drawCircle(color, r * CORE, centre)
        }
    }
}

private const val SEED_STEP = 7_877
private const val AREA_PER_FLAKE_DP2 = 2_200f
private const val MIN_FLAKES = 3
private const val MAX_FLAKES = 48
private const val RADIUS_MIN = 1.6f
private const val RADIUS_MAX = 3.4f
private const val ARMS = 3
private const val ARM_STEP = (Math.PI / 3).toFloat()
private const val TURN = (Math.PI / 3).toFloat()
private const val STROKE_DP = 0.7f
private const val CORE = 0.35f
private const val ALPHA = 0.8f

/** Каждая снежинка проявляется за такую долю общего роста. */
private const val APPEAR = 0.15f
private const val HALF = 0.5f
