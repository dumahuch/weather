package io.github.dumahuch.pogodaapp.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.TemperatureTone
import io.github.dumahuch.pogodaapp.settings.WeatherIconStyle
import io.github.dumahuch.pogodaapp.ui.home.weatherGlyphBitmap
import io.github.dumahuch.pogodaapp.weather.Condition
import kotlin.math.roundToInt

/** Цвета максимума и минимума: у малых виджетов (доска 14) и у больших на более тёмном небе (доска 15). */
internal enum class TempTone(val high: Int, val low: Int, val highArrow: IntArray, val lowArrow: IntArray) {
    Small(0xFFFFB070.toInt(), 0xFF8EC8FF.toInt(), intArrayOf(0xFFFFC58F.toInt(), 0xFFFF9A55.toInt()), intArrayOf(0xFFB5DCFF.toInt(), 0xFF6FB2FF.toInt())),
    Big(0xFFFFCB9E.toInt(), 0xFFB9DBFF.toInt(), intArrayOf(0xFFFFAE74.toInt(), 0xFFFFAE74.toInt()), intArrayOf(0xFF86BEFF.toInt(), 0xFF86BEFF.toInt())),
}

/** Что и где нарисовано (dp): проверка вёрстки ищет наезды и выход за край ([WidgetDrawer.trace]). */
internal data class DrawnBox(val what: String, val box: RectF)

/**
 * Кисти и примитивы рисования виджета. Координаты в настоящих dp виджета; [scale] сколько пикселей картинки в одном dp:
 * по нему значки погоды рисуются картинкой нужной резкости, а тень букв и тонкие линии получают одинаковую толщину в пикселях.
 * Текст белый (виджет лежит на тёмном стекле или на обоях); [shadow] даёт тень букв, когда фона нет или он прозрачный.
 * Цифры крупной температуры Bai Jamjuree, остальное Manrope. В [trace] (только в проверке) складываются рамки нарисованного.
 */
internal class WidgetDrawer(
    context: Context,
    val canvas: Canvas,
    private val scale: Float,
    private val shadow: Boolean,
    private val iconStyle: WeatherIconStyle,
    private val trace: MutableList<DrawnBox>? = null,
) {
    private val face: Typeface = context.resources.getFont(R.font.manrope)
    private val heroFace: Typeface = context.resources.getFont(R.font.bai_jamjuree_light)
    private val pens = HashMap<PenKey, TextPaint>()
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private data class PenKey(val size: Float, val weight: Int, val alpha: Int, val rgb: Int, val hero: Boolean)

    /** Кисть текста: размер в dp, вес 200…700, прозрачность 0…1, цвет (по умолчанию белый). Кисти запоминаются. */
    fun pen(size: Float, weight: Int = 500, alpha: Float = 1f, rgb: Int = Color.WHITE): TextPaint = pen(size, weight, alpha, rgb, false)

    private fun pen(size: Float, weight: Int, alpha: Float, rgb: Int, hero: Boolean): TextPaint =
        pens.getOrPut(PenKey(size, weight, (alpha * 100).roundToInt(), rgb and 0xFFFFFF, hero)) {
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                if (hero) {
                    typeface = heroFace
                } else {
                    typeface = face
                    setFontVariationSettings("'wght' $weight")
                    fontFeatureSettings = "tnum"
                }
                textSize = size
                color = Color.argb((alpha * 255).roundToInt(), Color.red(rgb), Color.green(rgb), Color.blue(rgb))
                if (shadow) setShadowLayer(SHADOW_RADIUS_PX / scale, 0f, SHADOW_DY_PX / scale, SHADOW_COLOR)
            }
        }

    fun text(value: String, x: Float, baseline: Float, pen: TextPaint, align: Paint.Align = Paint.Align.LEFT) {
        pen.textAlign = align
        canvas.drawText(value, x, baseline, pen)
        if (trace == null || value.isEmpty()) return
        val width = pen.measureText(value)
        val left = when (align) {
            Paint.Align.LEFT -> x
            Paint.Align.CENTER -> x - width / 2
            Paint.Align.RIGHT -> x - width
        }
        mark(value, left, baseline - pen.textSize * if (pen.typeface == heroFace) HERO_DIGIT_HEIGHT else DIGIT_HEIGHT, left + width, baseline)
    }

    private fun mark(what: String, left: Float, top: Float, right: Float, bottom: Float) {
        trace?.add(DrawnBox(what, RectF(left, top, right, bottom)))
    }

    fun width(value: String, pen: TextPaint): Float = pen.measureText(value)

    /** Строка, обрезанная многоточием до ширины [maxWidth]. */
    fun fit(value: String, pen: TextPaint, maxWidth: Float): String =
        TextUtils.ellipsize(value, pen, maxWidth, TextUtils.TruncateAt.END).toString()

    /** Ширина самого длинного слова: уже этого перенос по словам режет слова. */
    fun longestWord(value: String, pen: TextPaint): Float = value.split(' ').maxOf { width(it, pen) }

    /** Строки по словам в ширину [maxWidth], не больше [maxLines]: всё, что не поместилось, уходит в последнюю с многоточием. */
    fun wrap(value: String, pen: TextPaint, maxWidth: Float, maxLines: Int): List<String> {
        val words = value.split(' ')
        val lines = ArrayList<String>()
        var line = ""
        var i = 0
        while (i < words.size && lines.size < maxLines - 1) {
            val longer = if (line.isEmpty()) words[i] else "$line ${words[i]}"
            if (line.isNotEmpty() && width(longer, pen) > maxWidth) {
                lines += fit(line, pen, maxWidth)
                line = ""
            } else {
                line = longer
                i++
            }
        }
        val rest = (listOf(line) + words.drop(i)).filter { it.isNotEmpty() }.joinToString(" ")
        if (rest.isNotEmpty()) lines += fit(rest, pen, maxWidth)
        return lines
    }

    /** Крупный значок погоды в выбранном наборе (стеклянный или контурный). */
    fun glyph(condition: Condition, isDay: Boolean, windy: Boolean, x: Float, y: Float, size: Float, drizzle: Boolean = false) {
        draw(weatherGlyphBitmap(condition, isDay, windy, iconStyle, false, pixels(size), drizzle), x, y, size)
    }

    /** Мелкий значок дней: всегда контурный, как в ленте приложения. */
    fun smallGlyph(condition: Condition, isDay: Boolean, x: Float, y: Float, size: Float, drizzle: Boolean = false) {
        draw(weatherGlyphBitmap(condition, isDay, false, WeatherIconStyle.Outline, false, pixels(size), drizzle), x, y, size)
    }

    private fun pixels(size: Float): Int = (size * scale).roundToInt().coerceAtLeast(1)

    private fun draw(bitmap: Bitmap, x: Float, y: Float, size: Float) {
        canvas.drawBitmap(bitmap, null, RectF(x, y, x + size, y + size), bitmapPaint)
        bitmap.recycle()
        mark("icon", x, y, x + size, y + size)
    }

    /** Стрелка вверх или вниз рядом с текстом размера [textSize], левый край [x]; цветной переход сверху вниз. Возвращает ширину. */
    private fun arrow(x: Float, baseline: Float, up: Boolean, textSize: Float, tone: TempTone): Float {
        val box = textSize * ARROW_BOX
        val top = baseline - textSize * DIGIT_HEIGHT / 2 - box / 2
        val colors = if (up) tone.highArrow else tone.lowArrow
        val k = box / ARROW_GRID
        linePaint.color = Color.WHITE
        linePaint.shader = LinearGradient(x, top, x, top + box, colors[0], colors[1], Shader.TileMode.CLAMP)
        linePaint.strokeWidth = ARROW_STROKE * k
        if (shadow) linePaint.setShadowLayer(SHADOW_RADIUS_PX / scale, 0f, SHADOW_DY_PX / scale, SHADOW_COLOR)
        val cx = x + box / 2
        val tip = if (up) top + ARROW_TOP * k else top + (ARROW_GRID - ARROW_TOP) * k
        val tail = if (up) top + (ARROW_GRID - ARROW_TOP) * k else top + ARROW_TOP * k
        val back = if (up) ARROW_HEAD * k else -ARROW_HEAD * k
        val path = Path().apply {
            moveTo(cx, tail)
            lineTo(cx, tip)
            moveTo(cx - ARROW_HEAD * k, tip + back)
            lineTo(cx, tip)
            lineTo(cx + ARROW_HEAD * k, tip + back)
        }
        canvas.drawPath(path, linePaint)
        linePaint.shader = null
        linePaint.clearShadowLayer()
        mark("arrow", x, top, x + box, top + box)
        return box
    }

    /** Кисть максимума или минимума (вес 600, правило доски 14). */
    fun tempPen(size: Float, high: Boolean, tone: TempTone): TextPaint = pen(size, TEMP_WEIGHT, 1f, if (high) tone.high else tone.low)

    /** Стрелка и температура; возвращает ширину. */
    fun temp(x: Float, baseline: Float, high: Boolean, value: String, size: Float, tone: TempTone): Float {
        val pen = tempPen(size, high, tone)
        val box = arrow(x, baseline, high, size, tone)
        text(value, x + box + ARROW_GAP, baseline, pen)
        return box + ARROW_GAP + width(value, pen)
    }

    fun tempWidth(value: String, size: Float, high: Boolean, tone: TempTone): Float =
        size * ARROW_BOX + ARROW_GAP + width(value, tempPen(size, high, tone))

    /** Колечко (значок градуса) с центром в ([cx], [cy]), радиус по оси линии [radius], толщина [strokeWidth], прозрачность [alpha]. */
    private fun ring(cx: Float, cy: Float, radius: Float, strokeWidth: Float, alpha: Float) {
        linePaint.color = Color.argb((alpha * 255).roundToInt(), 255, 255, 255)
        linePaint.strokeWidth = strokeWidth
        canvas.drawCircle(cx, cy, radius, linePaint)
        val outer = radius + strokeWidth / 2
        mark("degree", cx - outer, cy - outer, cx + outer, cy + outer)
    }

    /** Тонкая линия-разделитель. */
    fun rule(x0: Float, y: Float, x1: Float) {
        linePaint.color = Color.argb(RULE_ALPHA, 255, 255, 255)
        linePaint.strokeWidth = RULE_WIDTH_PX / scale
        canvas.drawLine(x0, y, x1, y, linePaint)
        mark("rule", x0, y - RULE_WIDTH_PX / scale / 2, x1, y + RULE_WIDTH_PX / scale / 2)
    }

    /** Ширина крупной температуры: цифры, зазор и колечко градуса. */
    fun heroWidth(digits: String, size: Float): Float = width(digits, pen(size, HERO_WEIGHT, 1f, Color.WHITE, true)) + size * (DEGREE_GAP + DEGREE_DIAMETER)

    /**
     * Крупная температура: цифры Bai Jamjuree Light и своё колечко градуса вместо знака шрифта (решение Димы 14.11.2026:
     * диаметр 0,15, линия 0,03, прозрачность 80 %). Колечко вровень с верхом цифр, [x] слева, [baseline] нижняя линия цифр.
     */
    fun hero(digits: String, size: Float, x: Float, baseline: Float) {
        val pen = pen(size, HERO_WEIGHT, 1f, Color.WHITE, true)
        text(digits, x, baseline, pen)
        val radius = size * DEGREE_DIAMETER / 2
        val stroke = size * DEGREE_STROKE
        ring(x + width(digits, pen) + size * DEGREE_GAP + radius, baseline - size * HERO_DIGIT_HEIGHT + radius, radius - stroke / 2, stroke, DEGREE_ALPHA)
    }

    /** Мелкий белый значок строки сведений в квадрате [size] с левым верхним углом ([x], [y]). */
    fun infoGlyph(kind: InfoGlyph, x: Float, y: Float, size: Float, alpha: Float) {
        val k = size / GLYPH_GRID
        val white = Color.argb((alpha * 255).roundToInt(), 255, 255, 255)
        fillPaint.shader = null
        fillPaint.color = white
        linePaint.color = white
        if (shadow) linePaint.setShadowLayer(SHADOW_RADIUS_PX / scale, 0f, SHADOW_DY_PX / scale, SHADOW_COLOR)
        if (shadow) fillPaint.setShadowLayer(SHADOW_RADIUS_PX / scale, 0f, SHADOW_DY_PX / scale, SHADOW_COLOR)
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(k, k)
        linePaint.strokeWidth = GLYPH_STROKE
        when (kind) {
            InfoGlyph.Umbrella -> {
                canvas.drawArc(RectF(1f, 1f, 11f, 11f), 180f, 180f, true, fillPaint)
                canvas.drawPath(Path().apply { moveTo(6f, 6f); lineTo(6f, 10.5f); arcTo(RectF(6f, 9.1f, 8.8f, 11.9f), 180f, -180f) }, linePaint)
            }
            InfoGlyph.Sunrise, InfoGlyph.Sunset -> {
                // Половина солнца над чертой горизонта, над ней стрелка: вверх у восхода, вниз у заката.
                canvas.drawArc(RectF(2.6f, 6.4f, 9.4f, 13.2f), 180f, 180f, true, fillPaint)
                canvas.drawLine(0.8f, 10.6f, 11.2f, 10.6f, linePaint)
                val tip = if (kind == InfoGlyph.Sunrise) 0.8f else 4.4f
                val tail = if (kind == InfoGlyph.Sunrise) 4.4f else 0.8f
                val back = if (kind == InfoGlyph.Sunrise) 1.4f else -1.4f
                canvas.drawLine(6f, tail, 6f, tip, linePaint)
                canvas.drawPath(Path().apply { moveTo(4.6f, tip + back); lineTo(6f, tip); lineTo(7.4f, tip + back) }, linePaint)
            }
            InfoGlyph.Feels -> {
                // Градусник: тонкая трубка и шарик.
                canvas.drawRoundRect(RectF(4.9f, 0.6f, 7.1f, 8.2f), 1.1f, 1.1f, fillPaint)
                canvas.drawCircle(6f, 9.3f, 2.3f, fillPaint)
            }
            InfoGlyph.Wind -> {
                // Три струи: верхняя с завитком, средняя длинная, нижняя короткая.
                canvas.drawPath(Path().apply { moveTo(0.8f, 4.2f); lineTo(8.3f, 4.2f); arcTo(RectF(6.9f, 1.4f, 9.7f, 4.2f), 90f, -270f) }, linePaint)
                canvas.drawLine(0.8f, 7f, 10.4f, 7f, linePaint)
                canvas.drawLine(0.8f, 9.8f, 6.2f, 9.8f, linePaint)
            }
        }
        canvas.restore()
        linePaint.clearShadowLayer()
        fillPaint.clearShadowLayer()
        mark("glyph ${kind.name}", x, y, x + size, y + size)
    }

    /** Значок и число строки сведений на нижней линии [baseline] кистью [pen]; возвращает ширину. */
    fun info(item: WidgetInfo, x: Float, baseline: Float, pen: TextPaint): Float {
        infoGlyph(item.glyph, x, baseline - pen.textSize * GLYPH_RISE, pen.textSize, INFO_ALPHA)
        text(item.text, x + pen.textSize + INFO_GAP, baseline, pen)
        return infoWidth(item, pen)
    }

    fun infoWidth(item: WidgetInfo, pen: TextPaint): Float = pen.textSize + INFO_GAP + width(item.text, pen)

    /** Треугольник предупреждения цвета уровня [color] со знаком «!», сторона [size], левый верхний угол ([x], [y]). */
    fun alertSign(x: Float, y: Float, size: Float, color: Int) {
        fillPaint.shader = null
        fillPaint.color = color
        val h = size * TRIANGLE_HEIGHT
        canvas.drawPath(Path().apply { moveTo(x + size / 2, y); lineTo(x + size, y + h); lineTo(x, y + h); close() }, fillPaint)
        fillPaint.color = Color.WHITE
        val bar = size * MARK_WIDTH
        canvas.drawRoundRect(RectF(x + size / 2 - bar / 2, y + h * 0.34f, x + size / 2 + bar / 2, y + h * 0.7f), bar / 2, bar / 2, fillPaint)
        canvas.drawCircle(x + size / 2, y + h * 0.83f, bar * 0.6f, fillPaint)
        mark("alert", x, y, x + size, y + h)
    }

    /**
     * Полоска температур дня от [min] до [max]: дорожка от [x0] до [x1], цветная часть от доли [start] шириной [span] по шкале
     * «Карты» ([TemperatureTone], как на странице прогноза) с мягким светом того же цвета.
     */
    fun rangeBar(x0: Float, x1: Float, cy: Float, start: Float, span: Float, min: Double, max: Double) {
        val half = BAR_HEIGHT / 2
        fillPaint.shader = null
        fillPaint.color = Color.argb(TRACK_ALPHA, 255, 255, 255)
        canvas.drawRoundRect(RectF(x0, cy - half, x1, cy + half), half, half, fillPaint)
        val width = maxOf(span * (x1 - x0), BAR_HEIGHT)
        val from = (x0 + (x1 - x0) * start).coerceAtMost(x1 - width)
        val colors = IntArray(BAR_SAMPLES) { TemperatureTone.of(min + (max - min) * it / (BAR_SAMPLES - 1), false) or OPAQUE }
        val part = RectF(from, cy - half, from + width, cy + half)
        fillPaint.color = colors[BAR_SAMPLES / 2]
        fillPaint.alpha = GLOW_ALPHA
        fillPaint.maskFilter = BlurMaskFilter(GLOW_RADIUS, BlurMaskFilter.Blur.NORMAL)
        canvas.drawRoundRect(part, half, half, fillPaint)
        fillPaint.maskFilter = null
        fillPaint.color = Color.WHITE
        fillPaint.shader = LinearGradient(from, cy, from + width, cy, colors, null, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(part, half, half, fillPaint)
        fillPaint.shader = null
        mark("range", x0, cy - half, x1, cy + half)
    }

    companion object {
        /** Высота цифр в долях размера шрифта: Manrope (текст) и Bai Jamjuree (крупная температура). */
        const val DIGIT_HEIGHT = 0.72f
        const val HERO_DIGIT_HEIGHT = 0.708f

        const val INFO_GAP = 4f
        private const val INFO_ALPHA = 0.9f
        private const val GLYPH_RISE = 0.9f
        private const val TEMP_WEIGHT = 600
        private const val HERO_WEIGHT = 300
        private const val DEGREE_GAP = 0.045f
        private const val DEGREE_DIAMETER = 0.15f
        private const val DEGREE_STROKE = 0.03f
        private const val DEGREE_ALPHA = 0.8f

        /** Тень букв и толщина разделителей в пикселях картинки. */
        private const val SHADOW_RADIUS_PX = 4.5f
        private const val SHADOW_DY_PX = 1.1f
        private const val RULE_WIDTH_PX = 2.6f
        private const val SHADOW_COLOR = 0x99000000.toInt()
        private const val GLYPH_GRID = 12f
        private const val GLYPH_STROKE = 1.2f
        private const val TRIANGLE_HEIGHT = 0.88f
        private const val MARK_WIDTH = 0.11f

        /** Стрелка доски 15: квадрат 0,94 размера текста, сетка 24, линия 2,2. */
        private const val ARROW_BOX = 0.9f
        private const val ARROW_GRID = 24f
        private const val ARROW_TOP = 5f
        private const val ARROW_HEAD = 7f
        private const val ARROW_STROKE = 2.2f
        private const val ARROW_GAP = 2f
        private const val RULE_ALPHA = 72
        private const val BAR_HEIGHT = 8f
        private const val BAR_SAMPLES = 5
        private const val TRACK_ALPHA = 51
        private const val GLOW_ALPHA = 115
        private const val GLOW_RADIUS = 3.5f
        private const val OPAQUE = 0xFF000000.toInt()
    }
}

/** Мелкие значки строк сведений виджета. */
internal enum class InfoGlyph { Umbrella, Sunrise, Sunset, Feels, Wind }
