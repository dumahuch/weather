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
import io.github.dumahuch.pogodaapp.forecast.sentenceCase
import io.github.dumahuch.pogodaapp.settings.WeatherIconStyle
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Рисует виджет целиком в картинку ([Bitmap]) (значок слева, цифра справа в макете Димы от 12.11.2026, с 14.11.2026 небо «Ди»,
 * слайдер «Минимум / Обычно / Подробно» и размер 1×2). Картинкой, а не набором элементов Glance: тонкие цифры Manrope, стеклянные значки
 * и нарисованное небо приложения средствами виджета не показать, а картинка даёт ровно тот вид, что в макете. Всё рисуется в «единицах
 * макета» ([WidgetLayout.designWidth]) и масштабируется под настоящий размер; ширина и высота холста в этих единицах
 * могут быть больше номинальных. Фон (небо, стекло) рисует этот класс, разметку сведений [WidgetPage].
 */
internal class WidgetRenderer(private val context: Context) {

    /**
     * Картинка виджета [widthPx]×[heightPx]. Фон (небо, стекло) всегда в единицах макета; сведения малых раскладок
     * ([WidgetLayout.small]) в настоящих dp ([pxPerDp] пикселей на dp), больших в единицах макета.
     */
    fun render(model: WidgetModel?, layout: WidgetLayout, widthPx: Int, heightPx: Int, pxPerDp: Float, style: WidgetStyle, appIcons: WeatherIconStyle): Bitmap {
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val scale = min(widthPx / layout.designWidth, heightPx / layout.designHeight)
        canvas.save()
        canvas.scale(scale, scale)
        val w = widthPx / scale
        val h = heightPx / scale
        // Скругление углов как у системных виджетов (правило качества виджетов Android); тонкие линии одинаковы в пикселях.
        val corner = context.resources.getDimension(android.R.dimen.system_app_widget_background_radius) / scale
        val rim = RIM_PX / scale
        val sky = style.background == WidgetBackground.Sky && model != null
        if (style.background == WidgetBackground.Glass) drawGlass(canvas, w, h, style.opacity, corner, rim)
        if (sky) drawSky(canvas, w, h, scale, model, layout, style, corner, rim)
        // Без неба и без плотного стекла буквы лежат прямо на обоях: им нужна тень.
        val shadow = style.background == WidgetBackground.None || (style.background == WidgetBackground.Glass && style.opacity < SHADOW_BELOW_OPACITY)
        val icons = style.icons ?: appIcons
        if (model == null) {
            val d = WidgetDrawer(context, canvas, scale, shadow, icons)
            d.text(context.getString(R.string.widget_no_data), w / 2, h / 2 + 9f, d.pen(26f, 400, 0.9f), Paint.Align.CENTER)
            return bitmap
        }
        val ageHours = WidgetLayouts.ageLabelHours(layout, model)
        if (layout.small) {
            canvas.restore()
            canvas.scale(pxPerDp, pxPerDp)
            val d = WidgetDrawer(context, canvas, pxPerDp, shadow, icons)
            val wDp = widthPx / pxPerDp
            val hDp = heightPx / pxPerDp
            SmallWidgetPage(context, d, model, wDp, if (ageHours != null) hDp - SMALL_AGE_BAND else hDp, sky, style.detail).draw(layout)
            if (ageHours != null) drawAgeLabel(d, ageHours, wDp, hDp, SMALL_AGE_SIZE, SMALL_AGE_SIDE, SMALL_AGE_BASE)
            return bitmap
        }
        val d = WidgetDrawer(context, canvas, scale, shadow, icons)
        val pageHeight = if (ageHours != null) h - WidgetLayouts.AGE_LABEL_BAND else h
        WidgetPage(context, d, model, w, pageHeight, sky, style.detail).draw(layout)
        if (ageHours != null) drawAgeLabel(d, ageHours, w, h, AGE_LABEL_SIZE, AGE_LABEL_SIDE, AGE_LABEL_BASE)
        return bitmap
    }

    /** «Данные 18 часов назад» внизу по центру: данные в памяти устарели, а виджет считает по часовому ряду. */
    private fun drawAgeLabel(d: WidgetDrawer, hours: Int, w: Float, h: Float, size: Float, side: Float, base: Float) {
        val locale = context.resources.configuration.locales[0]
        val text = sentenceCase(context.resources.getQuantityString(R.plurals.data_age_hours, hours, hours), locale)
        val pen = d.pen(size, 400, 0.7f)
        d.text(d.fit(text, pen, w - 2 * side), w / 2, h - base, pen, Paint.Align.CENTER)
    }

    /** Тёмное стекло цвета интерфейса с тонкой светлой кромкой; насколько оно непрозрачно, решает человек. */
    private fun drawGlass(canvas: Canvas, w: Float, h: Float, opacity: Int, corner: Float, rim: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = RectF(1f, 1f, w - 1f, h - 1f)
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
        drawScrim(canvas, w, h, style.shade / SHADE_REFERENCE, layout, style.detail)
        canvas.restore()
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = rimWidth
            color = Color.argb(SKY_RIM_ALPHA, 255, 255, 255)
        }
        canvas.drawRoundRect(RectF(1f, 1f, w - 1f, h - 1f), corner, corner, rim)
    }

    /**
     * Вуаль под белым текстом, чтобы цифры читались на любом небе: темнее вверху и внизу, где текст, и у левого края. [k] сила
     * (1 это эталон макета). В «Подробно» 4×2 справа ещё колонка дней, в 4×4 внизу пять дней: там вуаль плотнее.
     */
    private fun drawScrim(canvas: Canvas, w: Float, h: Float, k: Float, layout: WidgetLayout, detail: WidgetDetail) {
        val paint = Paint()
        paint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(ink(.40f * k), ink(.04f * k), ink(.08f * k), ink(.52f * k)),
            floatArrayOf(0f, .38f, .62f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = LinearGradient(0f, 0f, w, 0f, intArrayOf(ink(.30f * k), ink(.06f * k), ink(0f)), floatArrayOf(0f, .6f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        if (detail != WidgetDetail.Full) return
        when (layout) {
            WidgetLayout.Wide -> {
                val x = w - WidgetPage.WIDE_DAYS_WIDTH - DAYS_VEIL_REACH
                paint.shader = LinearGradient(x, 0f, w, 0f, ink(0f), ink(.55f * k), Shader.TileMode.CLAMP)
                canvas.drawRect(x, 0f, w, h, paint)
            }
            WidgetLayout.Large -> {
                val y = h - WidgetPage.LARGE_DAYS_HEIGHT - DAYS_VEIL_REACH
                paint.shader = LinearGradient(0f, y, 0f, h, intArrayOf(ink(0f), ink(.45f * k), ink(.6f * k)), floatArrayOf(0f, .25f, 1f), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, y, w, h, paint)
            }
            else -> Unit
        }
    }

    private fun ink(alpha: Float): Int = Color.argb((alpha.coerceIn(0f, 1f) * 255).roundToInt(), SCRIM_R, SCRIM_G, SCRIM_B)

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

        /** Затемнение в процентах, при котором вуаль такая же, как в макете. */
        const val SHADE_REFERENCE = 40f
        const val DAYS_VEIL_REACH = 160f
        const val AGE_LABEL_SIZE = 36f
        const val AGE_LABEL_SIDE = 40f
        const val AGE_LABEL_BASE = 16f

        /** Пометка возраста данных в 2×2, в dp. */
        const val SMALL_AGE_BAND = 16f
        const val SMALL_AGE_SIZE = 12f
        const val SMALL_AGE_SIDE = 12f
        const val SMALL_AGE_BASE = 5f
    }
}
