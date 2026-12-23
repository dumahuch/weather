package io.github.dumahuch.pogodaapp.ui.map

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import io.github.dumahuch.pogodaapp.map.CloudRaster
import io.github.dumahuch.pogodaapp.map.HourlyField
import io.github.dumahuch.pogodaapp.map.LevelPacking
import io.github.dumahuch.pogodaapp.map.MapArea
import io.github.dumahuch.pogodaapp.map.MapDataException
import io.github.dumahuch.pogodaapp.map.RadarComposite
import io.github.dumahuch.pogodaapp.map.RainPalette
import io.github.dumahuch.pogodaapp.map.RainSource
import io.github.dumahuch.pogodaapp.map.TemperatureField
import io.github.dumahuch.pogodaapp.map.WindField

/** Из готовых данных кадра в картинки для карты (вынесено из [MapViewModel] в 0.8.151). */
internal object MapBitmaps {
    private const val MAX_SIDE = 2048
    private val rainHeight = MapArea.heightFor(MapArea.RAIN_WIDTH)

    /** Картинка и точки кадра часа поля [field]. */
    fun fieldImages(field: HourlyField, frame: ByteArray): MapImages = when (field) {
        HourlyField.Temperature -> MapImages(
            temperature = Bitmap.createBitmap(
                TemperatureField.pixels(frame),
                TemperatureField.PICTURE_WIDTH,
                TemperatureField.PICTURE_HEIGHT,
                Bitmap.Config.ARGB_8888,
            ),
            numbers = TemperatureField.numbersJson(frame),
        )
        HourlyField.Wind -> WindField.flow(frame).let { flow ->
            MapImages(
                wind = Bitmap.createBitmap(WindField.pixels(flow), WindField.PICTURE_WIDTH, WindField.PICTURE_HEIGHT, Bitmap.Config.ARGB_8888),
                windFlow = flow,
            )
        }
    }

    /** Облака часа картинкой из непрозрачности пикселей. */
    fun clouds(alpha: ByteArray): Bitmap = Bitmap.createBitmap(
        CloudRaster.fromAlpha(alpha),
        MapArea.CLOUD_WIDTH,
        MapArea.heightFor(MapArea.CLOUD_WIDTH),
        Bitmap.Config.ARGB_8888,
    )

    /** Уровни дождя ICON-D2 картинкой в наших цветах; картинка того же размера, что у радара. */
    fun levels(packed: ByteArray): Bitmap? {
        val levels = LevelPacking.unpack(packed, MapArea.RAIN_WIDTH, rainHeight) ?: return null
        return Bitmap.createBitmap(RainPalette.colorize(levels), MapArea.RAIN_WIDTH, rainHeight, Bitmap.Config.ARGB_8888)
    }

    /** Снимок радара файлом ([RadarComposite]); null, если файл не читается. */
    fun radar(file: ByteArray): Bitmap? = try {
        Bitmap.createBitmap(RadarComposite.pixels(file), MapArea.RAIN_WIDTH, rainHeight, Bitmap.Config.ARGB_8888)
    } catch (_: MapDataException) {
        null
    }

    /** Картинка DWD как Bitmap в наших цветах ([RainPalette.recolor]); null, если размер не тот. */
    fun decodeRain(png: ByteArray, source: RainSource): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(png, 0, png.size, bounds)
        if (bounds.outWidth !in 1..MAX_SIDE || bounds.outHeight !in 1..MAX_SIDE) return null
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = true
        }
        val bitmap = BitmapFactory.decodeByteArray(png, 0, png.size, options) ?: return null
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        RainPalette.recolor(source, pixels)
        bitmap.setPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return bitmap
    }
}
