package io.github.dumahuch.pogodaapp.ui.sky

import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import io.github.dumahuch.pogodaapp.sky.Rgb

/**
 * Снег на гряде «Ди» ([io.github.dumahuch.pogodaapp.sky.HillSnow]). Шейдер рисует гряду вместо простой картинки: где лежит
 * снег, цвет бумаги заменяется снегом. Снег держится у верхней кромки гряды (кромку ищут четыре пробы прозрачности выше точки,
 * толщина шапки растёт с долей и неровная), пятна задаёт шум в координатах картины, поэтому при прокрутке они не плывут. Цвет
 * снега: свет времени суток, ниже кромки голубая тень, рельеф бумаги сохраняется, немного своего цвета гряды остаётся, ночью
 * темнее (по яркости самой гряды). Прототип подобран в numpy на всех грядах дня и ночи (13.12).
 */
private const val HILL_SNOW_AGSL = """
uniform shader img;
uniform float cover;
uniform float full;
uniform float3 light;

float hash(float2 c) { return fract(sin(c.x * 127.1 + c.y * 311.7) * 43758.5453); }

float noise(float2 p) {
    float2 i = floor(p);
    float2 f = p - i;
    float2 u = f * f * (3.0 - 2.0 * f);
    float a = hash(i);
    float b = hash(i + float2(1.0, 0.0));
    float c = hash(i + float2(0.0, 1.0));
    float d = hash(i + float2(1.0, 1.0));
    return a + (b - a) * u.x + (c - a) * u.y + (a - b - c + d) * u.x * u.y;
}

half4 main(float2 p) {
    half4 c = img.eval(p);
    if (c.a < 0.004) return c;
    float3 rgb = float3(c.rgb) / float(c.a);
    float n = noise(p / float2(46.0, 26.0)) * 0.6 + noise(p / float2(14.0, 9.0)) * 0.4;
    float cap = (8.0 + 120.0 * cover) * (0.7 + 0.6 * noise(p / 90.0 + 7.0));
    float inside = img.eval(p - float2(0.0, cap * 0.25)).a + img.eval(p - float2(0.0, cap * 0.5)).a
        + img.eval(p - float2(0.0, cap * 0.75)).a + img.eval(p - float2(0.0, cap)).a;
    float near = 1.0 - inside * 0.25;
    float m = smoothstep(0.5, 0.55, near * 0.55 + (n - 0.5) * 0.5 + cover * 0.75 + full * 0.6);
    if (m <= 0.0) return c;
    float deep = (img.eval(p - float2(0.0, 75.0)).a + img.eval(p - float2(0.0, 150.0)).a) * 0.5;
    float lum = dot(rgb, float3(0.3, 0.59, 0.11));
    half4 c2 = img.eval(p + float2(3.0, 3.0));
    float lum2 = c2.a > 0.004 ? dot(float3(c2.rgb) / float(c2.a), float3(0.3, 0.59, 0.11)) : lum;
    float k = 0.55 + 0.45 * smoothstep(0.1, 0.55, lum);
    float3 lit = float3(0.97, 0.98, 1.0) * light;
    float3 shade = float3(0.66, 0.74, 0.92) * light;
    float3 snow = mix(lit, shade, deep * 0.35) * k * (1.0 + (lum - lum2) * 1.6);
    snow = snow * 0.88 + rgb * 0.12;
    float3 outc = mix(rgb, clamp(snow, 0.0, 1.0), m);
    return half4(half3(outc) * c.a, c.a);
}
"""

/** Сколько шейдеров картин держать: два времени суток по пять гряд и запас. */
private const val KEPT_SHADERS = 12

/** Доля снега, с которой гряды белые целиком (пятна внизу закрываются). */
private const val FULL_FROM = 0.7

internal class HillSnowLook {
    private val shader = RuntimeShader(HILL_SNOW_AGSL)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shaders = object : LinkedHashMap<ImageBitmap, BitmapShader>(KEPT_SHADERS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<ImageBitmap, BitmapShader>?) = size > KEPT_SHADERS
    }

    /** Гряда [image] со снегом [cover] там же, где её рисует [drawScaled]: сдвиг [left], [top], масштаб [scale], прозрачность [alpha]. */
    fun draw(scope: DrawScope, image: ImageBitmap, left: Float, top: Float, scale: Float, alpha: Float, cover: Double, tint: Rgb) {
        val bitmap = shaders.getOrPut(image) {
            BitmapShader(image.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also {
                it.filterMode = BitmapShader.FILTER_MODE_LINEAR
            }
        }
        shader.setInputShader("img", bitmap)
        shader.setFloatUniform("cover", cover.toFloat())
        shader.setFloatUniform("full", smooth01((cover - FULL_FROM) / (1 - FULL_FROM)).toFloat())
        shader.setFloatUniform("light", (tint.r / 255).toFloat(), (tint.g / 255).toFloat(), (tint.b / 255).toFloat())
        paint.shader = shader
        paint.alpha = (alpha * 255).toInt().coerceIn(0, 255)
        scope.withTransform({
            translate(left, top)
            scale(scale, scale, pivot = Offset.Zero)
        }) {
            drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, image.width.toFloat(), image.height.toFloat(), paint) }
        }
    }

    private fun smooth01(x: Double): Double {
        val t = x.coerceIn(0.0, 1.0)
        return t * t * (3 - 2 * t)
    }
}
