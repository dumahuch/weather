package io.github.dumahuch.pogodaapp.sky

import java.util.Random
import kotlin.math.floor

/**
 * Туман на самом небе (решение Димы 13.11.2026: «затуманено стекло, а тумана как такового нет»): дымка, гуще к низу,
 * и поверх неё медленно плывущие полосы. Цвет берётся от горизонта неба, поэтому ночью туман тёмный и приглушённый, днём
 * молочный. С 02.12.2026 (снимки тумана Димы) густота по видимости: контраст падает с расстоянием по экспоненте (закон
 * Кошмидера), поэтому дальнее (низ неба, горизонт) тонет первым, а в густом тумане и верх затянут почти целиком; низкий
 * туман под ясным небом лежит у земли, над ним небо видно; полосы плывут по ветру; солнце и луна светятся пятном.
 * Рисует [io.github.dumahuch.pogodaapp.ui.sky.FogLayer].
 */
internal object SkyFog {
    /** Насколько виден туман по туманности погоды неба (у «тумана» 0,6…1, у дождя и снега меньше 0,2): только настоящий туман. */
    fun amount(weatherFog: Double): Double = smooth(0.3, DENSITY_THIN, weatherFog)

    /**
     * Туманность погоды неба при тумане по видимости [visibilityM]: от [DENSITY_THIN] (видно километр и дальше) до 1 (150 м и
     * меньше); без видимости [DEFAULT_THICKNESS] (туманность 0,9, как до 02.12.2026).
     */
    fun density(visibilityM: Double?): Double {
        val thick = visibilityM?.let { 1 - smooth(THICK_M, THIN_M, it) } ?: DEFAULT_THICKNESS
        return DENSITY_THIN + (1 - DENSITY_THIN) * thick
    }

    /** Насколько туман густой (0 видно на километр, 1 на 150 м) по туманности погоды неба [weatherFog]. */
    fun thickness(weatherFog: Double): Double = smooth(DENSITY_THIN, 1.0, weatherFog)

    /**
     * Насколько туман низкий (0 лежит под сплошными облаками, 1 только у земли под ясным небом): по средним и высоким облакам
     * над ним (в прогнозе туман считается низкими облаками). Густой туман ([weatherFog] его туманность) обычно и толще:
     * сквозь него небо видно хуже, поэтому он низкий не больше чем наполовину.
     */
    fun ground(layers: CloudLayers, weatherFog: Double): Double {
        val above = 1 - (1 - layers.mid.coerceIn(0.0, 1.0)) * (1 - layers.high.coerceIn(0.0, 1.0))
        return (1 - smooth(ABOVE_CLEAR, ABOVE_CLOUDY, above)) * (1 - THICK_HIDES * thickness(weatherFog))
    }

    /** Непрозрачность дымки сверху, посередине, на трёх четвертях и внизу экрана. */
    class Veil(val top: Double, val mid: Double, val low: Double, val bottom: Double)

    /**
     * Дымка при густоте [thickness] и низкости [ground]: внизу (горизонт, дальше всего) плотнее всего; густой туман затягивает
     * и верх, низкий оставляет верх почти чистым.
     */
    fun veil(thickness: Double, ground: Double): Veil {
        val t = thickness.coerceIn(0.0, 1.0)
        val g = ground.coerceIn(0.0, 1.0)
        return Veil(
            top = (0.12 + 0.35 * t) * (1 - 0.85 * g),
            mid = (0.22 + 0.35 * t) * (1 - 0.6 * g),
            low = (0.32 + 0.4 * t) * (1 - 0.15 * g),
            bottom = 0.4 + 0.4 * t,
        )
    }

    /** Скорость полос по ветру [windKmh]: в тумане обычно штиль (4 км/ч это 1), сильнее ветер, быстрее полосы. */
    fun drift(windKmh: Double): Double = ((windKmh.coerceAtLeast(0.0) + 2) / 6).coerceIn(MIN_DRIFT, MAX_DRIFT)

    /** Цвет тумана: горизонт неба, чуть светлее. */
    fun color(horizon: Rgb): Rgb = mix(horizon, Rgb.White, LIGHTEN)

    /** Полоса тумана: середина и высота (доли высоты экрана), скорость (dp в секунду), ширина узора (доли ширины экрана), непрозрачность. */
    class Band(val centre: Double, val height: Double, val speed: Double, val width: Double, val alpha: Double)

    /** Дальние полосы выше, медленнее и прозрачнее, ближние ниже, быстрее и плотнее; последняя стелется у земли. */
    val Bands = listOf(
        Band(centre = 0.3, height = 0.34, speed = 3.0, width = 1.9, alpha = 0.45),
        Band(centre = 0.52, height = 0.36, speed = 6.0, width = 1.6, alpha = 0.6),
        Band(centre = 0.74, height = 0.44, speed = 10.0, width = 1.3, alpha = 0.75),
        Band(centre = 0.9, height = 0.26, speed = 4.0, width = 2.2, alpha = 0.8),
    )

    /** Непрозрачность полосы [band] при густоте [thickness] и низкости [ground]: у низкого тумана верхние полосы гаснут. */
    fun bandAlpha(band: Band, thickness: Double, ground: Double): Double {
        val upper = 1 - smooth(0.55, 0.8, band.centre)
        return band.alpha * (0.6 + 0.4 * thickness.coerceIn(0.0, 1.0)) * (1 - ground.coerceIn(0.0, 1.0) * upper)
    }

    /** Свечение вокруг диска: радиус в радиусах диска и непрозрачность в середине (солнце, луна) при густоте [thickness]. */
    fun glowRadius(thickness: Double): Double = 3.0 + 5.0 * thickness.coerceIn(0.0, 1.0)

    fun glowAlpha(moon: Boolean, thickness: Double): Double = (if (moon) 0.25 else 0.5) * (0.5 + 0.5 * thickness.coerceIn(0.0, 1.0))

    /** Туманность при видимости около километра и дальше; густота без видимости. */
    private const val DENSITY_THIN = 0.6
    private const val DEFAULT_THICKNESS = 0.75
    private const val THICK_M = 150.0
    private const val THIN_M = 1000.0

    /** Над туманом облаков меньше [ABOVE_CLEAR]: туман низкий; больше [ABOVE_CLOUDY]: лежит под облаками. */
    private const val ABOVE_CLEAR = 0.25
    private const val ABOVE_CLOUDY = 0.6
    private const val THICK_HIDES = 0.5
    private const val MIN_DRIFT = 0.5
    private const val MAX_DRIFT = 4.0

    private const val LIGHTEN = 0.12
    private const val OCTAVES = 4
    private const val PERSISTENCE = 0.5

    /**
     * Клочья: в каждой строке узора самая редкая доля [CLUMP_FROM] пустая, самая густая начиная с [CLUMP_TO] полная (доли
     * по порядку значений в строке). Так в любой полосе есть и просветы, и плотные клочья, какой бы ни выпал узор.
     */
    private const val CLUMP_FROM = 0.3
    private const val CLUMP_TO = 0.8

    /**
     * Узор полосы [width] × [height] (значения 0…1, построчно): клочья тумана, повторяется по горизонтали без шва, сверху и
     * снизу сходит на нет.
     */
    fun texture(width: Int, height: Int, seed: Long): FloatArray {
        val layers = (0 until OCTAVES).map { Lattice(3 shl it, 2 shl it, Random(seed * 31 + it)) }
        val out = FloatArray(width * height)
        val row = DoubleArray(width)
        for (y in 0 until height) {
            val v = if (height > 1) y.toDouble() / (height - 1) else 0.5
            val window = smooth(0.0, 0.35, v) * (1 - smooth(0.65, 1.0, v))
            for (x in 0 until width) {
                val u = x.toDouble() / width
                var sum = 0.0
                var total = 0.0
                var amp = 1.0
                for (layer in layers) {
                    sum += amp * layer.at(u * layer.cols, v * layer.rows)
                    total += amp
                    amp *= PERSISTENCE
                }
                row[x] = sum / total
            }
            val sorted = row.sorted()
            val from = sorted[(CLUMP_FROM * (width - 1)).toInt()]
            val to = sorted[(CLUMP_TO * (width - 1)).toInt()]
            for (x in 0 until width) out[y * width + x] = (smooth(from, to, row[x]) * window).toFloat()
        }
        return out
    }

    /** Случайные значения в узлах сетки [cols] × ([rows] + 1); по горизонтали сетка замкнута, поэтому узор повторяется без шва. */
    private class Lattice(val cols: Int, val rows: Int, random: Random) {
        private val values = DoubleArray(cols * (rows + 1)) { random.nextDouble() }

        fun at(x: Double, y: Double): Double {
            val fx = floor(x)
            val fy = floor(y)
            val x0 = Math.floorMod(fx.toInt(), cols)
            val x1 = (x0 + 1) % cols
            val y0 = fy.toInt().coerceIn(0, rows)
            val y1 = (y0 + 1).coerceAtMost(rows)
            val tx = smooth(0.0, 1.0, x - fx)
            val ty = smooth(0.0, 1.0, y - fy)
            val top = lerp(values[y0 * cols + x0], values[y0 * cols + x1], tx)
            val bottom = lerp(values[y1 * cols + x0], values[y1 * cols + x1], tx)
            return lerp(top, bottom, ty)
        }
    }
}
