package io.github.dumahuch.pogodaapp.ui.sky

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import io.github.dumahuch.pogodaapp.sky.PrecipKind
import io.github.dumahuch.pogodaapp.sky.PrecipSpec
import io.github.dumahuch.pogodaapp.sky.WetGlassMap
import io.github.dumahuch.pogodaapp.sky.WetMap
import io.github.dumahuch.pogodaapp.sky.WetRunners
import io.github.dumahuch.pogodaapp.sky.strengthStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import kotlin.math.roundToInt

private const val TAG = "WetGlass"

/** Карта капель пересоздаётся, только когда размер изменился больше чем на эту величину (dp). */
private const val SIZE_STEP_DP = 10

/** Капли проявляются после начала дождя (или запуска) за это время. */
private const val APPEAR_MILLIS = 4_000

/** Насколько далеко капля «видит» небо (перевёрнутая картинка внутри), dp на единицу наклона. */
private const val REFRACTION_DP = 22f

/** Размытие неба за мокрым стеклом, dp: в морось слабее, в ливень сильнее (фон за стеклом не в фокусе). */
private const val BLUR_MIN_DP = 1.5f
private const val BLUR_SPAN_DP = 2.5f

/** Как сильно стекающая капля смывает мелкие на своём пути при самом сильном дожде (в ливне путь чистый, в морось нет). */
private const val CLEARING = 0.7f

/**
 * Мокрое стекло видеокартой. Неподвижные капли из карты толщины ([WetMap]): по разности соседних клеток наклон
 * поверхности, по наклону преломление (внутри капли перевёрнутое небо), тёмная кромка и блик сверху. Ключ жизни решает,
 * когда капля появляется и высыхает. Стекающие капли и их следы приходят массивами: голова, ломаная следа, рамка.
 * Под следом мелкие капли смыты (сильнее в ливень).
 */
private const val WET_AGSL = """
uniform shader content;
uniform shader water;
uniform shader keys;
uniform float2 size;
uniform float texel;
uniform float slopeScale;
uniform float time;
uniform float refraction;
uniform float amount;
uniform float clearing;
uniform float px;
uniform float4 heads[10];
uniform float4 boxes[10];
uniform float4 points[120];

const float MAX_H = 2.0;
const float TRAIL_H = 0.6;

float life(float key, float t) {
    if (key < 0.002 || key > 0.998) return 1.0;
    float k = floor(key * 255.0 + 0.5);
    float period = 9.0 + 15.0 * fract(k * 0.381966);
    float u = fract(t / period + fract(k * 0.618034));
    return smoothstep(0.0, 0.03, u) * (1.0 - smoothstep(0.86, 1.0, u));
}

half4 main(float2 p) {
    half4 base = content.eval(p);
    float h = water.eval(p).a;
    float hx = water.eval(p + float2(texel, 0.0)).a - water.eval(p - float2(texel, 0.0)).a;
    float hy = water.eval(p + float2(0.0, texel)).a - water.eval(p - float2(0.0, texel)).a;
    float2 g = float2(hx, hy) * slopeScale;
    float hs = h - (1.0 - life(keys.eval(p).a, time)) - (1.0 - amount);

    float hd = 0.0;
    float2 gd = float2(0.0);
    float wash = 0.0;
    for (int i = 0; i < 10; i++) {
        float4 b = boxes[i];
        if (p.x < b.x || p.x > b.y || p.y < b.z || p.y > b.w) continue;
        float4 head = heads[i];
        if (head.z > 0.0) {
            float2 e = p - head.xy;
            if (e.y < 0.0) e.y /= (1.0 + head.w);
            float len = length(e);
            float rr = len / head.z;
            if (rr < 1.0) {
                float r = head.z / px;
                float top = min(MAX_H, 0.55 * r);
                float v = top / MAX_H * sqrt(1.0 - rr * rr) * amount;
                if (v > hd) {
                    hd = v;
                    float2 dir = e / max(len, 0.001);
                    gd = -dir * (top / r) * rr / sqrt(max(1.0 - rr * rr, 0.04));
                }
            }
        }
        for (int j = 0; j < 11; j++) {
            float4 a = points[i * 12 + j];
            float4 c = points[i * 12 + j + 1];
            if (a.w < 0.5 || c.w < 0.5) continue;
            float2 v = c.xy - a.xy;
            float2 q = p - a.xy;
            float vv = max(dot(v, v), 0.0001);
            float t = clamp(dot(q, v) / vv, 0.0, 1.0);
            float2 near = a.xy + v * t;
            float w = mix(a.z, c.z, t);
            if (w <= 0.0) continue;
            float d = length(p - near);
            float rho = d / w;
            if (rho < 1.0) {
                float film = TRAIL_H * w / px;
                float vt = film / MAX_H * (1.0 - rho * rho) * amount;
                wash = max(wash, 1.0 - smoothstep(0.3, 1.0, rho));
                if (vt > hd) {
                    hd = vt;
                    float2 dir = (p - near) / max(d, 0.001);
                    gd = -dir * 2.0 * film * rho / (w / px);
                }
            }
        }
    }
    hs -= wash * clearing;

    float hsel = hs;
    float2 gsel = g;
    if (hd > hs) {
        hsel = hd;
        gsel = gd;
    }
    float m = smoothstep(0.0, 0.015, hsel);
    if (m <= 0.0) return base;
    float2 at = clamp(p + gsel * refraction, float2(0.5), size - float2(0.5));
    half4 seen = content.eval(at);
    float slope = length(gsel);
    float rim = smoothstep(0.7, 2.4, slope);
    float3 n = normalize(float3(-gsel, 1.0));
    float3 light = normalize(float3(-0.35, -0.8, 0.5));
    float spec = pow(max(dot(n, light), 0.0), 28.0);
    float under = clamp(n.y, 0.0, 1.0);
    half3 col = seen.rgb * (1.0 - 0.5 * rim) * (1.0 - 0.25 * under) + half3(spec * 0.7);
    return half4(mix(base.rgb, col, m), base.a);
}
"""

/** Мокрое стекло одного размера и силы дождя: шейдер, карты капель видеокарте и стекающие капли. */
internal class WetGlassLook(map: WetMap, strength: Double, private val px: Float) {
    private val shader = RuntimeShader(WET_AGSL)
    private val runners = WetRunners(map.cols / map.texelsPerDp, map.rows / map.texelsPerDp, strength)
    private val heads = FloatArray(WetRunners.MAX_RUNNERS * 4)
    private val boxes = FloatArray(WetRunners.MAX_RUNNERS * 4)
    private val points = FloatArray(WetRunners.MAX_RUNNERS * WetRunners.MAX_POINTS * 4)
    private val blurPx = (BLUR_MIN_DP + BLUR_SPAN_DP * strength.toFloat()) * px
    private val clearing = CLEARING * strength.toFloat()

    /** Стекающих капель нет, если видеокарта не приняла массивы (тогда только неподвижные капли). */
    private var moving = true

    init {
        val texelPx = px / map.texelsPerDp.toFloat()
        shader.setInputShader("water", shaderOf(alphaBitmap(map.cols, map.rows, map.water), texelPx, linear = true))
        shader.setInputShader("keys", shaderOf(alphaBitmap(map.keyCols, map.keyRows, map.keys), texelPx * WetGlassMap.KEY_STEP, linear = false))
        shader.setFloatUniform("texel", texelPx)
        shader.setFloatUniform("slopeScale", (WetGlassMap.MAX_HEIGHT_DP * map.texelsPerDp / 2).toFloat())
        shader.setFloatUniform("refraction", REFRACTION_DP * px)
        shader.setFloatUniform("clearing", clearing)
        shader.setFloatUniform("px", px)
        upload()
    }

    /** Кадр в момент [time] часов дождя при доле проявления [amount] на слое размером [width] × [height] px. */
    fun effect(time: Double, amount: Float, width: Float, height: Float): RenderEffect {
        if (moving) {
            runners.advance(time)
            upload()
        }
        shader.setFloatUniform("size", width, height)
        shader.setFloatUniform("time", time.toFloat())
        shader.setFloatUniform("amount", amount)
        val drops = RenderEffect.createRuntimeShaderEffect(shader, "content")
        val blur = RenderEffect.createBlurEffect(blurPx * amount + 0.01f, blurPx * amount + 0.01f, Shader.TileMode.CLAMP)
        return RenderEffect.createChainEffect(drops, blur)
    }

    private fun upload() {
        if (moving) runners.pack(px, heads, points, boxes) else { heads.fill(0f); points.fill(0f); boxes.fill(-1f) }
        try {
            shader.setFloatUniform("heads", heads)
            shader.setFloatUniform("boxes", boxes)
            shader.setFloatUniform("points", points)
        } catch (e: IllegalArgumentException) {
            // Старая видеокарта без массивов: остаются неподвижные капли.
            Log.w(TAG, "Стекающие капли недоступны", e)
            moving = false
        }
    }

    private fun shaderOf(bitmap: Bitmap, scale: Float, linear: Boolean): BitmapShader =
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
}

/**
 * Небо за мокрым стеклом: всё, что внутри [content], видно сквозь капли (решение Димы 01.12.2026 вместо падающих полос).
 * Капли есть, пока идёт дождь [spec]; движутся по часам дождя [clock]. Без анимации капли проявляются сразу и стоят.
 */
@Composable
internal fun WetGlassBox(
    spec: PrecipSpec?,
    clock: State<Double>,
    animate: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current.density
    var layoutSize by remember { mutableStateOf(IntSize.Zero) }
    val widthDp = (layoutSize.width / density / SIZE_STEP_DP).roundToInt() * SIZE_STEP_DP.toDouble()
    val heightDp = (layoutSize.height / density / SIZE_STEP_DP).roundToInt() * SIZE_STEP_DP.toDouble()
    val strength = spec?.takeIf { it.kind == PrecipKind.Rain }?.let { strengthStep(it.strength) }
    val look by produceState<WetGlassLook?>(null, strength, widthDp, heightDp, density) {
        value = null
        if (strength == null || widthDp <= 0 || heightDp <= 0) return@produceState
        value = try {
            val map = withContext(Dispatchers.Default) { WetGlassMap.generate(widthDp, heightDp, strength) }
            WetGlassLook(map, strength, density)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Мокрое стекло не собралось", e)
            null
        }
    }
    val appear = remember(look) { Animatable(0f) }
    LaunchedEffect(look, animate) {
        if (look == null) return@LaunchedEffect
        if (animate) appear.animateTo(1f, tween(APPEAR_MILLIS)) else appear.snapTo(1f)
    }
    Box(
        modifier
            .onSizeChanged { layoutSize = it }
            .graphicsLayer {
                val current = look
                renderEffect = current?.effect(clock.value, appear.value, this.size.width, this.size.height)?.asComposeRenderEffect()
            },
        content = content,
    )
}
