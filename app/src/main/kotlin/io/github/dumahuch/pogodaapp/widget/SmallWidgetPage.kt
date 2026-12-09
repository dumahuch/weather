package io.github.dumahuch.pogodaapp.widget

import android.content.Context
import android.graphics.Paint
import android.text.TextPaint
import androidx.compose.ui.graphics.toArgb
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.home.temperatureDigits
import io.github.dumahuch.pogodaapp.home.temperatureText
import io.github.dumahuch.pogodaapp.ui.PogodaColors
import io.github.dumahuch.pogodaapp.ui.forecast.clockText
import io.github.dumahuch.pogodaapp.ui.forecast.dayName
import io.github.dumahuch.pogodaapp.ui.forecast.percentText
import io.github.dumahuch.pogodaapp.ui.home.conditionNameRes
import io.github.dumahuch.pogodaapp.widget.SmallPlan.CAP_BASE
import io.github.dumahuch.pogodaapp.widget.SmallPlan.HI_LO
import io.github.dumahuch.pogodaapp.widget.SmallPlan.LABEL
import io.github.dumahuch.pogodaapp.widget.SmallPlan.MIN_TEXT
import io.github.dumahuch.pogodaapp.widget.SmallPlan.line
import io.github.dumahuch.pogodaapp.widget.WidgetDrawer.Companion.DIGIT_HEIGHT
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Малые виджеты 1×1, 2×1, 1×2 и 2×2 в настоящих dp (решения Димы 08.12.2026, макет и правила: claude/topics/widget-small.md).
 * До 0.8.152 они рисовались квадратом в единицах макета и сжимались по ширине узкой высокой клетки Pixel: подписи выходили
 * 10–12 dp, а середина пустой. Теперь [w]×[h] это размер виджета в dp, текст не мельче 12 dp, что не помещается, убирается.
 * Цифра температуры занимает свободное место, но не крупнее двузначной. На небе ([sky]) значка погоды нет.
 */
internal class SmallWidgetPage(
    private val context: Context,
    private val d: WidgetDrawer,
    private val m: WidgetModel,
    private val w: Float,
    private val h: Float,
    private val sky: Boolean,
    private val detail: WidgetDetail,
) {
    private val pad = SmallPlan.pad(w)
    private val maxW = w - 2 * pad.x
    private val minimum get() = detail == WidgetDetail.Minimum
    private val full get() = detail == WidgetDetail.Full
    private val digits = temperatureDigits(m.temperature)
    private val high = temperatureText(m.high)
    private val low = temperatureText(m.low)

    fun draw(layout: WidgetLayout) = when (layout) {
        WidgetLayout.Tiny -> tiny()
        WidgetLayout.Narrow -> narrow()
        WidgetLayout.Tall -> tall()
        WidgetLayout.Square -> square()
        else -> Unit
    }

    // ---- 1×1: цифра по центру, над ней значок (не на небе); кроме «Минимум» внизу максимум и минимум. Названия места нет.
    private fun tiny() {
        var bottom = h - pad.y
        if (!minimum) {
            d.hiLoCentered(w / 2, bottom, high, low, LABEL, maxW)
            bottom -= LABEL * DIGIT_HEIGHT + TINY_GAP
        }
        val iconSize = if (sky) 0f else TINY_ICON
        val iconGap = if (sky) 0f else ICON_GAP
        val room = bottom - pad.y - iconSize - iconGap
        val size = heroSize(maxW, room)
        val heroWidth = d.heroWidth(digits, size)
        val cap = size * DIGIT_HEIGHT
        val top = pad.y + (room - cap) / 2
        icon((w + heroWidth) / 2 - iconSize, top, iconSize)
        d.hero(digits, size, (w - heroWidth) / 2, top + iconSize + iconGap + cap)
    }

    // ---- 2×1: «Минимум» цифра и значок по центру; иначе город сверху (значок справа), цифра слева, «↑ ↓» столбиком справа.
    private fun narrow() {
        if (minimum) {
            val iconSize = if (sky) 0f else NARROW_ICON
            val gap = if (sky) 0f else NARROW_ICON_GAP
            val size = heroSize(maxW - iconSize - gap, h - 2 * pad.y - NARROW_AIR)
            val heroWidth = d.heroWidth(digits, size)
            val x0 = (w - heroWidth - gap - iconSize) / 2
            d.hero(digits, size, x0, (h + size * DIGIT_HEIGHT) / 2)
            icon(x0 + heroWidth + gap, (h - iconSize) / 2, iconSize)
            return
        }
        val iconSize = if (sky) 0f else CORNER_ICON
        val cityHeight = city(maxW - if (sky) 0f else iconSize + CITY_ICON_GAP, optional = false)
        icon(w - pad.x - iconSize, pad.y - CORNER_ICON_LIFT, iconSize)
        val highPen = d.highPen(HI_LO)
        val lowPen = d.lowPen(HI_LO)
        val column = max(d.arrowTextWidth(high, highPen), d.arrowTextWidth(low, lowPen))
        val base = h - pad.y
        val size = heroSize(maxW - column - COLUMN_GAP, base - pad.y - cityHeight - CITY_GAP)
        d.hero(digits, size, pad.x - size * OPTICAL_SHIFT, base)
        val x = w - pad.x - column
        d.arrowText(x, base - line(HI_LO) - 1f, true, high, highPen)
        d.arrowText(x, base, false, low, lowPen)
    }

    // ---- 1×2: столбик по центру: предупреждение, город (если влезает), значок или состояние, цифра, «↑», «↓», осадки сегодня,
    // восход или закат; «Подробно» ещё три дня внизу (ради них уходит восход или закат; не влезают, остаётся «Обычно»).
    private fun tall() {
        val rows = ArrayList<Pair<SmallPlan.Row, (Float) -> Unit>>()
        m.alertLevel?.let { level ->
            val color = PogodaColors.AlertLevels[(level - 1).coerceIn(0, PogodaColors.AlertLevels.size - 1)].toArgb()
            rows += SmallPlan.Row(ALERT, 0) to { y: Float -> d.alertSign((w - ALERT) / 2, y, ALERT, color) }
        }
        if (!minimum) cityRow()?.let { rows += it }
        if (!sky) {
            val side = if (minimum) TALL_ICON_MIN else if (full) TALL_ICON_FULL else TALL_ICON
            rows += SmallPlan.Row(side, 0) to { y: Float -> icon((w - side) / 2, y, side) }
        } else if (!minimum) {
            val pen = d.pen(LABEL, 400, 0.85f)
            val condition = condition()
            if (d.width(condition, pen) <= maxW) rows += SmallPlan.Row(line(LABEL), 0) to { y: Float -> d.text(condition, w / 2, y + LABEL * CAP_BASE, pen, Paint.Align.CENTER) }
        }
        val size = heroSize(maxW, h)
        val cap = size * DIGIT_HEIGHT
        rows += SmallPlan.Row(cap, 0) to { y: Float -> d.hero(digits, size, (w - d.heroWidth(digits, size)) / 2, y + cap) }
        if (!minimum) {
            val highPen = d.highPen(HI_LO)
            val lowPen = d.lowPen(HI_LO)
            val x = (w - max(d.arrowTextWidth(high, highPen), d.arrowTextWidth(low, lowPen))) / 2
            rows += SmallPlan.Row(line(HI_LO) + HI_LO * DIGIT_HEIGHT, 0) to { y: Float ->
                d.arrowText(x, y + HI_LO * DIGIT_HEIGHT, true, high, highPen)
                d.arrowText(x, y + HI_LO * DIGIT_HEIGHT + line(HI_LO), false, low, lowPen)
            }
            m.precipitationChance?.let { rows += infoRow(InfoGlyph.Umbrella, percentText(it), drop = 1) }
            m.sunEvent?.let { rows += infoRow(if (it.rise) InfoGlyph.Sunrise else InfoGlyph.Sunset, clockText(it.at, m.zone), drop = 2) }
        }
        val dayCount = min(TALL_DAYS, m.days.size)
        val daysHeight = if (full && dayCount > 0) dayCount * DAY_ROW + DAYS_RULE_GAP else null
        val column = SmallPlan.column(rows.map { it.first }, h - 2 * pad.y, daysHeight)
        var y = pad.y + column.top
        for (i in column.keep) {
            rows[i].second(y)
            y += rows[i].first.height + column.gap
        }
        if (column.days) days(dayCount)
    }

    /** Город строкой столбика 1×2: только если помещается целиком (в узких виджетах он необязателен, решение Димы 08.12). */
    private fun cityRow(): Pair<SmallPlan.Row, (Float) -> Unit>? {
        val name = m.placeName.orEmpty()
        if (name.isEmpty()) return null
        val size = SmallPlan.citySize(optional = true) { d.width(name, d.pen(it, 600)) <= maxW } ?: return null
        val pen = d.pen(size, 600)
        return SmallPlan.Row(line(size), CITY_DROP) to { y: Float -> d.text(name, w / 2, y + size * CAP_BASE, pen, Paint.Align.CENTER) }
    }

    /** Строка сведений: мелкий значок и короткое значение по центру. */
    private fun infoRow(glyph: InfoGlyph, text: String, drop: Int): Pair<SmallPlan.Row, (Float) -> Unit> {
        val pen = d.pen(MIN_TEXT, 500, 0.9f)
        val x = (w - MIN_TEXT - INFO_GAP - d.width(text, pen)) / 2
        return SmallPlan.Row(line(MIN_TEXT), drop) to { y: Float ->
            d.infoGlyph(glyph, x, y + MIN_TEXT * CAP_BASE - MIN_TEXT * GLYPH_RISE, MIN_TEXT, 0.9f)
            d.text(text, x + MIN_TEXT + INFO_GAP, y + MIN_TEXT * CAP_BASE, pen)
        }
    }

    /** Три дня внизу 1×2 под тонкой чертой: день, значок (если помещается между ними) и максимум. */
    private fun days(count: Int) {
        val names = context.resources.getStringArray(R.array.days_short).toList()
        val top = h - pad.y - count * DAY_ROW
        d.rule(pad.x, top - DAYS_RULE_GAP / 2, w - pad.x)
        val namePen = d.pen(MIN_TEXT, 400, 0.8f)
        val maxPen = d.highPen(MIN_TEXT)
        for (i in 0 until count) {
            val day = m.days[i]
            val base = top + i * DAY_ROW + DAY_ROW * DAY_BASE
            val name = dayName(day.date, names)
            val value = temperatureText(day.max)
            val left = pad.x - DAY_SPREAD
            d.text(name, left, base, namePen)
            d.text(value, w - pad.x + DAY_SPREAD, base, maxPen, Paint.Align.RIGHT)
            val nameWidth = d.width(name, namePen)
            val free = maxW + 2 * DAY_SPREAD - nameWidth - d.width(value, maxPen)
            if (free >= DAY_ICON + 2 * DAY_ICON_GAP) d.smallGlyph(day.condition, true, left + nameWidth + (free - DAY_ICON) / 2, base - DAY_ICON + 2f, DAY_ICON, day.isDrizzle)
        }
    }

    // ---- 2×2: город и значок сверху, цифра по центру, внизу состояние, строка «зонтик % · восход или закат» и «↑ ↓»;
    // «Подробно» ещё строка «ощущается · ветер»; фраз нет (решение Димы 09.12); «Минимум» только город, значок и цифра.
    private fun square() {
        val iconSize = if (sky) 0f else if (minimum) SQUARE_ICON_MIN else CORNER_ICON
        val cityHeight = city(maxW - if (sky) 0f else iconSize + CITY_ICON_GAP, optional = false)
        icon(w - pad.x - iconSize, pad.y - CORNER_ICON_LIFT, iconSize)
        val top = pad.y + cityHeight + CITY_GAP
        if (minimum) {
            val size = heroSize(maxW, h - pad.y - top)
            d.hero(digits, size, pad.x - size * OPTICAL_SHIFT, top + (h - pad.y - top + size * DIGIT_HEIGHT) / 2)
            return
        }
        var base = h - pad.y
        d.hiLo(pad.x, base, high, low, HI_LO)
        base -= line(HI_LO)
        val rows = squareInfo()
        val pen = d.pen(MIN_TEXT, 500, 0.9f)
        val columns = SmallPlan.infoColumns(rows.map { row -> row.map { infoWidth(it, pen) } }, maxW)
        for (i in rows.indices.reversed()) {
            rows[i].forEachIndexed { index, item ->
                if (index == 0 || columns.showSecond[i]) infoItem(item, if (index == 0) pad.x else pad.x + columns.secondX, base, pen)
            }
            base -= line(MIN_TEXT)
        }
        val condition = condition()
        val conditionSize = if (d.width(condition, d.pen(LABEL, 600)) <= maxW) LABEL else MIN_TEXT
        val conditionPen = d.pen(conditionSize, 600)
        d.text(d.fit(condition, conditionPen, maxW), pad.x, base, conditionPen)
        base -= line(LABEL) + 2f
        val size = heroSize(maxW, base - top)
        d.hero(digits, size, pad.x - size * OPTICAL_SHIFT, top + (base - top + size * DIGIT_HEIGHT) / 2)
    }

    /** Значок и число строки сведений 2×2. */
    private class Info(val glyph: InfoGlyph, val text: String)

    /** Строки сведений 2×2 сверху вниз: зонтик и восход или закат; в «Подробно» ещё ощущается и ветер. Чего нет в данных, того нет. */
    private fun squareInfo(): List<List<Info>> {
        val sun = m.sunEvent?.let { Info(if (it.rise) InfoGlyph.Sunrise else InfoGlyph.Sunset, clockText(it.at, m.zone)) }
        val rain = m.precipitationChance?.let { Info(InfoGlyph.Umbrella, percentText(it)) }
        val wind = m.windKmh?.let { Info(InfoGlyph.Wind, "${it.roundToInt()} ${context.getString(R.string.kmh_unit)}") }
        val feels = Info(InfoGlyph.Feels, temperatureText(m.feelsLike))
        return listOf(listOfNotNull(rain, sun), if (full) listOfNotNull(feels, wind) else emptyList()).filter { it.isNotEmpty() }
    }

    private fun infoWidth(item: Info, pen: TextPaint): Float = MIN_TEXT + INFO_GAP + d.width(item.text, pen)

    private fun infoItem(item: Info, x: Float, baseline: Float, pen: TextPaint) {
        d.infoGlyph(item.glyph, x, baseline - MIN_TEXT * GLYPH_RISE, MIN_TEXT, 0.9f)
        d.text(item.text, x + MIN_TEXT + INFO_GAP, baseline, pen)
    }

    // ---- общие части

    /** Название места сверху слева в ширину [room]; возвращает высоту строки (0, если названия нет). */
    private fun city(room: Float, optional: Boolean): Float {
        val name = m.placeName.orEmpty()
        if (name.isEmpty()) return 0f
        val size = SmallPlan.citySize(optional) { d.width(name, d.pen(it, 600)) <= room } ?: return 0f
        val pen = d.pen(size, 600)
        d.text(d.fit(name, pen, room), pad.x, pad.y + size * CAP_BASE, pen)
        return line(size)
    }

    /** Размер цифры в ширину [maxWidth] и высоту [maxCap], не крупнее двузначной ([SmallPlan.heroSize]). */
    private fun heroSize(maxWidth: Float, maxCap: Float): Float = SmallPlan.heroSize(
        d.heroWidth(digits, MEASURE) / MEASURE, d.heroWidth(TWO_DIGITS, MEASURE) / MEASURE, maxWidth, maxCap, DIGIT_HEIGHT,
    )

    /** Значок погоды в квадрате [size] с левым верхним углом ([x], [y]); на небе его нет. */
    private fun icon(x: Float, y: Float, size: Float) {
        if (!sky && size > 0f) d.glyph(m.condition, m.isDay, m.windy, x, y, size, m.drizzle)
    }

    private fun condition(): String = context.getString(if (m.drizzle) R.string.wx_drizzle else conditionNameRes(m.condition))

    private companion object {
        const val MEASURE = 100f
        const val TWO_DIGITS = "88"
        const val OPTICAL_SHIFT = 0.04f
        const val ICON_GAP = 4f
        const val TINY_ICON = 22f
        const val TINY_GAP = 8f
        const val NARROW_ICON = 34f
        const val NARROW_ICON_GAP = 8f
        const val NARROW_AIR = 6f
        const val CORNER_ICON = 20f
        const val SQUARE_ICON_MIN = 30f
        const val CORNER_ICON_LIFT = 3f
        const val CITY_ICON_GAP = 6f
        const val CITY_GAP = 4f
        const val COLUMN_GAP = 10f
        const val ALERT = 16f
        const val TALL_ICON = 30f
        const val TALL_ICON_MIN = 40f
        const val TALL_ICON_FULL = 24f
        const val CITY_DROP = 3
        const val INFO_GAP = 4f
        const val GLYPH_RISE = 0.9f
        const val TALL_DAYS = 3
        const val DAY_ROW = 16f
        const val DAY_BASE = 0.72f
        const val DAYS_RULE_GAP = 12f
        const val DAY_SPREAD = 2f
        const val DAY_ICON = 13f
        const val DAY_ICON_GAP = 1.5f
    }
}
