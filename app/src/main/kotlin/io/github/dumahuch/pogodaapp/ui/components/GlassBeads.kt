package io.github.dumahuch.pogodaapp.ui.components

import android.graphics.Paint
import android.graphics.RuntimeShader
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo

/**
 * Бисер мороси на стекле (доска 12, принята 23.12.2026): редкие круглые прозрачные капли с бликом у нижнего края. До шага 274
 * капля считалась на карте толщины, где была мельче клетки, и выходила тёмным ромбиком; здесь круг считает видеокарта по
 * формуле, поэтому он ровный при любой плотности экрана, а карты в памяти нет. На клетку 8 dp не больше одной капли.
 */
internal const val CARD_BEADS_AGSL = """
uniform float px;
uniform float soak;
uniform float seed;
uniform float smoke;

const float CELL = 8.0;
const float SHARE = 0.155;

float hash12(float2 p) {
    float3 p3 = fract(float3(p.x, p.y, p.x) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float2 hash22(float2 p) {
    float3 p3 = fract(float3(p.x, p.y, p.x) * float3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}

half4 main(float2 p) {
    float2 q = p / px;
    float2 c = floor(q / CELL) + seed;
    if (hash12(c + 7.13) >= SHARE) return half4(0.0);
    float shown = smoothstep(0.0, 0.03, soak - hash12(c + 53.9) * 0.96);
    if (shown <= 0.0) return half4(0.0);
    float2 h = hash22(c);
    // Большинство около 1 dp, изредка до 3 dp.
    float r = (0.75 + 0.5 * h.x + 1.95 * pow(h.x, 14.0)) * (0.6 + 0.4 * shown);
    float2 center = (floor(q / CELL) + 0.5) * CELL + (hash22(c + 31.7) - 0.5) * (CELL - 2.0 * r - 0.4);
    float2 e = q - center;
    float len = length(e);
    float soft = 0.75 / px;
    float body = 1.0 - smoothstep(r - soft, r + soft, len);
    if (body <= 0.0) return half4(0.0);
    float line = max(0.3, 0.2 * r);
    float ring = smoothstep(r - line - soft, r - line + soft, len);
    float down = e.y / max(len, 0.001);
    float gleam = ring * smoothstep(0.25, 0.75, down) * mix(0.8, 0.5, smoke);
    float shade = ring * smoothstep(0.45, 0.85, -down) * mix(0.2, 0.3, smoke);
    float fill = mix(0.26, 0.13, smoke) * (1.0 - 0.35 * down * len / r);
    float white = max(fill, gleam);
    float a = (white + shade * (1.0 - white)) * body * shown;
    return half4(half3(white * body * shown) + half3(0.08, 0.13, 0.18) * shade * (1.0 - white) * body * shown, a);
}
"""

/** Капли появляются по одной за столько секунд мороси. */
private const val SOAK_SECONDS = 90.0

/** Шагов появления за это время: чаще карточку ради бисера не перерисовывать. */
private const val SOAK_STEPS = 900

private var nextSeed = 1

/** [smoke]: 0 светлое небо (капли ярче), 1 тёмное (капли тише, чтобы не спорили со светлым текстом). */
internal fun Modifier.glassBeads(rain: RainOnGlass, smoke: Float): Modifier = this then GlassBeadsElement(rain, smoke)

private class GlassBeadsElement(val rain: RainOnGlass, val smoke: Float) : ModifierNodeElement<GlassBeadsNode>() {
    override fun create() = GlassBeadsNode(rain, smoke)

    override fun update(node: GlassBeadsNode) = node.update(rain, smoke)

    override fun equals(other: Any?): Boolean = other is GlassBeadsElement && other.rain === rain && other.smoke == smoke

    override fun hashCode(): Int = System.identityHashCode(rain) * 31 + smoke.hashCode()

    override fun InspectorInfo.inspectableProperties() {
        name = "glassBeads"
    }
}

private class GlassBeadsNode(private var rain: RainOnGlass, private var smoke: Float) : Modifier.Node(), DrawModifierNode {
    private val seed = (nextSeed++ * 37 % 997).toFloat()
    private val shader = RuntimeShader(CARD_BEADS_AGSL)
    private val paint = Paint()
    private var soak = soakOf(rain)

    fun update(rain: RainOnGlass, smoke: Float) {
        this.rain = rain
        this.smoke = smoke
        soak = soakOf(rain)
        invalidateDraw()
    }

    private fun soakOf(rain: RainOnGlass) = derivedStateOf {
        if (!rain.animate) 1f
        else (((rain.clock.value - rain.wetSince) / SOAK_SECONDS).coerceIn(0.0, 1.0) * SOAK_STEPS).toInt() / SOAK_STEPS.toFloat()
    }

    override fun ContentDrawScope.draw() {
        shader.setFloatUniform("px", density)
        shader.setFloatUniform("soak", soak.value)
        shader.setFloatUniform("seed", seed)
        shader.setFloatUniform("smoke", smoke.coerceIn(0f, 1f))
        paint.shader = shader
        drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
        drawContent()
    }
}
