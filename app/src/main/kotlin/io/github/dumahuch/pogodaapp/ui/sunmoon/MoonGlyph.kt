package io.github.dumahuch.pogodaapp.ui.sunmoon

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import android.util.Log
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import io.github.dumahuch.pogodaapp.sky.Celestial
import io.github.dumahuch.pogodaapp.sky.MoonShade
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Значок фазы луны на карточках: та же бумажная луна и та же маска тени ([MoonShade]), что на небе, но без свечения и с видимой
 * тёмной частью. [litOnRight]: у растущей луны в северном полушарии свет справа, у убывающей слева; в южном наоборот.
 */
@Composable
internal fun MoonGlyph(illumination: Double, litOnRight: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val key = MoonShade.key(illumination, litOnRight)
    val image by produceState(MoonDiscs.cached(key), key) {
        value = MoonDiscs.cached(key) ?: withContext(Dispatchers.Default) { MoonDiscs.make(context, key) }
    }
    val disc = image
    if (disc == null) Box(modifier) else Image(disc, contentDescription = null, modifier = modifier, filterQuality = FilterQuality.High)
}

/** Готовые диски по ключу фазы: собираются один раз вне главного потока, при прокрутке рисуется обычная картинка. */
private object MoonDiscs {
    private const val SIDE = 256

    /** Диск занимает ту же долю значка, что и прежний нарисованный. */
    private const val FILL = 0.86f

    /** Картинка неба уменьшается так, чтобы диск был примерно [SIDE] пикселей. */
    private const val SOURCE_SIDE = 480

    /** Цвет тёмной части: умножается на картинку, рельеф остаётся чуть виден. */
    private const val SHADOW = 0xFF2B364F.toInt()

    private val cache = LruCache<Int, ImageBitmap>(8)
    private var source: Bitmap? = null

    fun cached(key: Int): ImageBitmap? = cache.get(key)

    @Synchronized
    fun make(context: Context, key: Int): ImageBitmap? {
        cached(key)?.let { return it }
        val art = source ?: read(context)?.also { source = it } ?: return null
        // Картинка и маска ложатся в один прямоугольник, как на небе; за край значка уходит свечение картинки.
        val radius = SIDE / 2f * FILL
        val half = radius / Celestial.MOON_FRACTION.toFloat()
        val dst = RectF(SIDE / 2f - half, SIDE / 2f - half, SIDE / 2f + half, SIDE / 2f + half)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val layers = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(layers)
        paint.colorFilter = PorterDuffColorFilter(SHADOW, PorterDuff.Mode.MULTIPLY)
        canvas.drawBitmap(art, null, dst, paint)
        paint.colorFilter = null
        canvas.saveLayer(dst, null)
        canvas.drawBitmap(art, null, dst, paint)
        val side = MoonShade.SIDE
        val mask = Bitmap.createBitmap(MoonShade.mask(MoonShade.litOf(key), key % 2 == 1), side, side, Bitmap.Config.ARGB_8888)
        canvas.drawBitmap(mask, null, dst, Paint(Paint.FILTER_BITMAP_FLAG).apply { blendMode = BlendMode.MODULATE })
        canvas.restore()
        val disc = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
        val round = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(layers, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        Canvas(disc).drawCircle(SIDE / 2f, SIDE / 2f, radius.roundToInt().toFloat(), round)
        return disc.asImageBitmap().also { cache.put(key, it) }
    }

    private fun read(context: Context): Bitmap? = try {
        val file = ImageDecoder.createSource(context.assets, "sky/celestial/${Celestial.FULL_MOON}.webp")
        ImageDecoder.decodeBitmap(file) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize(SOURCE_SIDE, SOURCE_SIDE)
        }
    } catch (e: IOException) {
        Log.w("PogodaSky", "Не удалось прочитать картинку луны", e)
        null
    }
}
