package io.github.dumahuch.pogodaapp.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.settings.WeatherIconStyle
import kotlin.math.roundToInt

/**
 * Рисует виджет целиком в картинку ([Bitmap]): значки, цифры Bai Jamjuree, стеклянные значки и нарисованное небо приложения
 * средствами виджета не показать, а картинка даёт ровно тот вид, что в макете. Всё рисуется в настоящих dp виджета: фон (небо,
 * стекло) этот класс, сведения малых раскладок [SmallWidgetPage], 4×2 и 4×4 [WidgetPage]. В [trace] (только в проверке)
 * складываются рамки нарисованного.
 */
internal class WidgetRenderer(private val context: Context, private val trace: MutableList<DrawnBox>? = null) {

    /** Картинка виджета [widthPx]×[heightPx], [pxPerDp] пикселей картинки на dp виджета. */
    fun render(model: WidgetModel?, layout: WidgetLayout, widthPx: Int, heightPx: Int, pxPerDp: Float, style: WidgetStyle, appIcons: WeatherIconStyle): Bitmap {
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(pxPerDp, pxPerDp)
        val w = widthPx / pxPerDp
        val h = heightPx / pxPerDp
        // Скругление углов как у системных виджетов (правило качества виджетов Android); тонкие линии одинаковы в пикселях.
        val corner = context.resources.getDimension(android.R.dimen.system_app_widget_background_radius) / pxPerDp
        val rim = RIM_PX / pxPerDp
        val sky = style.background == WidgetBackground.Sky && model != null
        if (style.background == WidgetBackground.Glass) drawGlass(canvas, w, h, style.opacity, corner, rim)
        if (sky) drawSky(canvas, w, h, pxPerDp, model, layout, style, corner, rim)
        // Без неба и без плотного стекла буквы лежат прямо на обоях: им нужна тень.
        val shadow = style.background == WidgetBackground.None || (style.background == WidgetBackground.Glass && style.opacity < SHADOW_BELOW_OPACITY)
        val d = WidgetDrawer(context, canvas, pxPerDp, shadow, style.icons ?: appIcons, trace)
        if (model == null) {
            d.text(context.getString(R.string.widget_no_data), w / 2, h / 2 + NO_DATA_SIZE / 3, d.pen(NO_DATA_SIZE, 500, 0.9f), Paint.Align.CENTER)
            return bitmap
        }
        val ageHours = WidgetLayouts.ageLabelHours(layout, model)
        val pageHeight = if (ageHours != null) h - AGE_LABEL_BAND else h
        when (layout) {
            WidgetLayout.Wide, WidgetLayout.Large -> WidgetPage(context, d, model, w, pageHeight, sky, style.detail).draw(layout)
            else -> SmallWidgetPage(context, d, model, w, pageHeight, sky, style.detail).draw(layout)
        }
        if (ageHours != null) drawAgeLabel(d, model, ageHours, w, h)
        return bitmap
    }

    /** «Данные 18 часов назад» внизу по центру: данные в памяти устарели, а виджет считает по часовому ряду. */
    private fun drawAgeLabel(d: WidgetDrawer, model: WidgetModel, hours: Int, w: Float, h: Float) {
        val pen = d.pen(AGE_LABEL_SIZE, 500, 0.75f)
        d.text(d.fit(WidgetText(context, model).age(hours), pen, w - 2 * AGE_LABEL_SIDE), w / 2, h - AGE_LABEL_BASE, pen, Paint.Align.CENTER)
    }

    /** Тёмное стекло цвета интерфейса с тонкой светлой кромкой; насколько оно непрозрачно, решает человек. */
    private fun drawGlass(canvas: Canvas, w: Float, h: Float, opacity: Int, corner: Float, rim: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = RectF(rim / 2, rim / 2, w - rim / 2, h - rim / 2)
        paint.style = Paint.Style.FILL
        paint.color = Color.argb((opacity * 255 / 100f).roundToInt(), GLASS_R, GLASS_G, GLASS_B)
        canvas.drawRoundRect(rect, corner, corner, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = rim
        paint.color = Color.argb(RIM_ALPHA, 255, 255, 255)
        canvas.drawRoundRect(rect, corner, corner, paint)
    }

    /** Небо «Ди» в скруглённых углах, вуаль под текстом по [WidgetStyle.shade] и тонкая светлая кромка. */
    private fun drawSky(canvas: Canvas, w: Float, h: Float, unit: Float, model: WidgetModel, layout: WidgetLayout, style: WidgetStyle, corner: Float, rimWidth: Float) {
        val rect = RectF(0f, 0f, w, h)
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(rect, corner, corner, Path.Direction.CW) })
        WidgetSky(context).draw(canvas, w, h, unit, model)
        drawScrim(canvas, w, h, style.shade / SHADE_REFERENCE, Scrim.of(layout, style.detail))
        canvas.restore()
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = rimWidth
            color = Color.argb(SKY_RIM_ALPHA, 255, 255, 255)
        }
        canvas.drawRoundRect(RectF(rimWidth / 2, rimWidth / 2, w - rimWidth / 2, h - rimWidth / 2), corner, corner, rim)
    }

    /**
     * Вуаль под белым текстом сверху вниз по доскам 14 и 15: темнее вверху и внизу, где текст. [k] сила: 1 это макет (движок
     * «Затемнение» 40 %), меньше светлее в ту же долю, больше доводит до почти сплошной.
     */
    private fun drawScrim(canvas: Canvas, w: Float, h: Float, k: Float, scrim: Scrim) {
        val paint = Paint()
        val colors = IntArray(scrim.alphas.size) { ink(strength(scrim.alphas[it], k)) }
        paint.shader = LinearGradient(0f, 0f, 0f, h, colors, scrim.stops, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
    }

    private fun strength(alpha: Float, k: Float): Float = if (k <= 1f) alpha * k else alpha + (1f - alpha) * (k - 1f) * SHADE_BEYOND

    private fun ink(alpha: Float): Int = Color.argb((alpha.coerceIn(0f, 1f) * 255).roundToInt(), SCRIM_R, SCRIM_G, SCRIM_B)

    /** Плотности вуали и их места по высоте. */
    private class Scrim(val alphas: FloatArray, val stops: FloatArray) {
        companion object {
            private val SmallStops = floatArrayOf(0f, .4f, .58f, 1f)
            private val BigStops = floatArrayOf(0f, .34f, .58f, 1f)

            fun of(layout: WidgetLayout, detail: WidgetDetail): Scrim = when (layout) {
                WidgetLayout.Tiny -> Scrim(floatArrayOf(.40f, .34f), floatArrayOf(0f, 1f))
                WidgetLayout.Narrow, WidgetLayout.Tall, WidgetLayout.Square -> Scrim(floatArrayOf(.42f, .12f, .18f, .62f), SmallStops)
                // Полоса вся в тексте, светлой середины у неё нет: оранжевый максимум пропадал на жёлтом холме (31.12.2026).
                WidgetLayout.Strip -> Scrim(floatArrayOf(.46f, .44f, .46f, .60f), SmallStops)
                WidgetLayout.Wide -> Scrim(floatArrayOf(.60f, .50f, .56f, .74f), BigStops)
                WidgetLayout.Large ->
                    if (detail == WidgetDetail.Full) Scrim(floatArrayOf(.62f, .60f, .62f, .76f), BigStops) else Scrim(floatArrayOf(.62f, .40f, .56f, .72f), BigStops)
            }
        }
    }

    private companion object {
        const val RIM_PX = 1.7f
        const val GLASS_R = 20
        const val GLASS_G = 40
        const val GLASS_B = 70
        const val SCRIM_R = 10
        const val SCRIM_G = 20
        const val SCRIM_B = 34
        const val RIM_ALPHA = 87
        const val SKY_RIM_ALPHA = 46
        const val SHADOW_BELOW_OPACITY = 50
        const val NO_DATA_SIZE = 14f

        /** Затемнение в процентах, при котором вуаль такая же, как в макете. */
        const val SHADE_REFERENCE = 40f

        /** Доля оставшейся прозрачности, которую добирает вуаль при удвоенном затемнении. */
        const val SHADE_BEYOND = 0.6f

        /** Пометка возраста данных, dp. */
        const val AGE_LABEL_BAND = 16f
        const val AGE_LABEL_SIZE = 12f
        const val AGE_LABEL_SIDE = 12f
        const val AGE_LABEL_BASE = 5f
    }
}
