package io.github.dumahuch.pogodaapp.widget

import android.content.Context
import android.graphics.Paint
import android.text.TextPaint
import androidx.compose.ui.graphics.toArgb
import io.github.dumahuch.pogodaapp.home.temperatureText
import io.github.dumahuch.pogodaapp.ui.PogodaColors
import io.github.dumahuch.pogodaapp.widget.SmallPlan.CAP_BASE
import io.github.dumahuch.pogodaapp.widget.SmallPlan.CITY
import io.github.dumahuch.pogodaapp.widget.SmallPlan.HI_LO
import io.github.dumahuch.pogodaapp.widget.SmallPlan.LABEL
import io.github.dumahuch.pogodaapp.widget.SmallPlan.MIN_TEXT
import io.github.dumahuch.pogodaapp.widget.SmallPlan.line
import io.github.dumahuch.pogodaapp.widget.WidgetDrawer.Companion.DIGIT_HEIGHT
import io.github.dumahuch.pogodaapp.widget.WidgetDrawer.Companion.HERO_DIGIT_HEIGHT
import kotlin.math.max
import kotlin.math.min

/**
 * Малые виджеты 1×1, 2×1, 1×2, 4×1 и 2×2 (доска 14 макета, решения Димы 08.12.2026: claude/topics/widget-small.md). [w]×[h]
 * это размер виджета в dp, текст не мельче 12 dp, что не помещается, убирается. Цифра температуры занимает свободное место,
 * но не крупнее двузначной. На небе ([sky]) значка погоды нет.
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
    private val t = WidgetText(context, m)
    private val pad = SmallPlan.pad(w)
    private val maxW = w - 2 * pad.x
    private val minimum get() = detail == WidgetDetail.Minimum
    private val full get() = detail == WidgetDetail.Full

    fun draw(layout: WidgetLayout) = when (layout) {
        WidgetLayout.Tiny -> tiny()
        WidgetLayout.Narrow -> narrow()
        WidgetLayout.Tall -> tall()
        WidgetLayout.Strip -> strip()
        WidgetLayout.Square -> square()
        // 4×2 и 4×4: WidgetPage.
        WidgetLayout.Wide, WidgetLayout.Large -> Unit
    }

    // ---- 1×1: цифра по центру, над ней значок (не на небе); кроме «Минимум» внизу максимум и минимум. Названия места нет.
    private fun tiny() {
        var bottom = h - pad.y
        if (!minimum) {
            val base = h - TINY_BASE
            val size = if (pairWidth(HI_LO, TINY_TEMP_GAP) <= w - TINY_AIR) HI_LO else MIN_TEXT
            val gap = if (pairWidth(size, TINY_TEMP_GAP) <= w - TINY_AIR) TINY_TEMP_GAP else TINY_TEMP_GAP / 2
            temperaturePair(w / 2, base, size, gap)
            bottom = base - size * DIGIT_HEIGHT
        }
        val iconSize = if (sky) 0f else TINY_ICON
        val iconGap = if (sky) 0f else ICON_GAP
        val size = heroSize(w - TINY_AIR, bottom - 2 * TINY_AIR - iconSize - iconGap)
        val heroWidth = d.heroWidth(t.digits, size)
        val cap = size * HERO_DIGIT_HEIGHT
        val top = (bottom - iconSize - iconGap - cap) / 2
        icon((w + heroWidth) / 2 - iconSize, top, iconSize)
        d.hero(t.digits, size, (w - heroWidth) / 2, top + iconSize + iconGap + cap)
    }

    /** Ширина пары «8° 3°» без стрелок. */
    private fun pairWidth(size: Float, gap: Float): Float =
        d.width(t.high, d.tempPen(size, true, TempTone.Small)) + gap + d.width(t.low, d.tempPen(size, false, TempTone.Small))

    /** Максимум и минимум рядом по центру [cx] без стрелок: цвет и так различает их. */
    private fun temperaturePair(cx: Float, baseline: Float, size: Float, gap: Float) {
        val x = cx - pairWidth(size, gap) / 2
        val high = d.tempPen(size, true, TempTone.Small)
        d.text(t.high, x, baseline, high)
        d.text(t.low, x + d.width(t.high, high) + gap, baseline, d.tempPen(size, false, TempTone.Small))
    }

    // ---- 2×1: «Минимум» цифра и значок по центру; иначе город сверху (значок справа), цифра слева, «↑ ↓» столбиком справа.
    private fun narrow() {
        if (minimum) {
            val iconSize = if (sky) 0f else NARROW_ICON
            val gap = if (sky) 0f else NARROW_ICON_GAP
            val size = heroSize(maxW - iconSize - gap, h - 2 * pad.y - NARROW_AIR)
            val heroWidth = d.heroWidth(t.digits, size)
            val x0 = (w - heroWidth - gap - iconSize) / 2
            d.hero(t.digits, size, x0, (h + size * HERO_DIGIT_HEIGHT) / 2)
            icon(x0 + heroWidth + gap, (h - iconSize) / 2, iconSize)
            return
        }
        val iconSize = if (sky) 0f else CORNER_ICON
        val cityHeight = city(maxW - if (sky) 0f else iconSize + CITY_ICON_GAP)
        icon(w - pad.x - iconSize, pad.y - CORNER_ICON_LIFT, iconSize)
        val column = max(d.tempWidth(t.high, HI_LO, true, TempTone.Small), d.tempWidth(t.low, HI_LO, false, TempTone.Small))
        val base = h - NARROW_BASE
        val size = heroSize(maxW - column - COLUMN_GAP, base - pad.y - cityHeight - CITY_GAP)
        d.hero(t.digits, size, pad.x - size * OPTICAL_SHIFT, base)
        val x = w - pad.x - column
        d.temp(x, base - NARROW_PITCH, true, t.high, HI_LO, TempTone.Small)
        d.temp(x, base, false, t.low, HI_LO, TempTone.Small)
    }

    // ---- 1×2: сверху предупреждение, город (если влезает), значок, цифра и состояние; внизу максимум и минимум, осадки,
    // восход или закат. «Подробно» ещё три дня (ради них уходит восход или закат; не влезают, остаётся «Обычно»).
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
        }
        val size = heroSize(w - TINY_AIR, h)
        val cap = size * HERO_DIGIT_HEIGHT
        rows += SmallPlan.Row(cap, 0) to { y: Float -> d.hero(t.digits, size, (w - d.heroWidth(t.digits, size)) / 2, y + cap) }
        var split = rows.size
        if (!minimum) {
            if (sky) {
                val pen = d.pen(MIN_TEXT, 600)
                val condition = t.condition()
                if (d.width(condition, pen) <= w - TINY_AIR) {
                    rows += SmallPlan.Row(line(MIN_TEXT), 0) to { y: Float -> d.text(condition, w / 2, y + MIN_TEXT * CAP_BASE, pen, Paint.Align.CENTER) }
                }
            }
            split = rows.size
            if (pairWidth(HI_LO, TALL_TEMP_GAP) <= w - TINY_AIR) {
                rows += SmallPlan.Row(line(HI_LO), 0) to { y: Float -> temperaturePair(w / 2, y + HI_LO * CAP_BASE, HI_LO, TALL_TEMP_GAP) }
            } else {
                rows += SmallPlan.Row(line(HI_LO) * 2, 0) to { y: Float ->
                    d.text(t.high, w / 2, y + HI_LO * CAP_BASE, d.tempPen(HI_LO, true, TempTone.Small), Paint.Align.CENTER)
                    d.text(t.low, w / 2, y + HI_LO * CAP_BASE + line(HI_LO), d.tempPen(HI_LO, false, TempTone.Small), Paint.Align.CENTER)
                }
            }
            t.rain()?.let { rows += infoRow(it, drop = 1) }
            t.sun()?.let { rows += infoRow(it, drop = 2) }
        }
        val dayCount = min(TALL_DAYS, m.days.size)
        val daysHeight = if (full && dayCount > 0) dayCount * DAY_ROW + DAYS_RULE_GAP else null
        val column = SmallPlan.column(rows.map { it.first }, h - 2 * pad.y, daysHeight, split)
        column.keep.forEachIndexed { n, i -> rows[i].second(pad.y + column.tops[n]) }
        if (column.days) days(dayCount)
    }

    /** Город строкой столбика 1×2: только если помещается целиком (в узких виджетах он необязателен, решение Димы 08.12). */
    private fun cityRow(): Pair<SmallPlan.Row, (Float) -> Unit>? {
        if (t.city.isEmpty()) return null
        val size = SmallPlan.citySize(optional = true) { d.width(t.city, d.pen(it, 600)) <= maxW } ?: return null
        val pen = d.pen(size, 600)
        return SmallPlan.Row(line(size), CITY_DROP) to { y: Float -> d.text(t.city, w / 2, y + size * CAP_BASE, pen, Paint.Align.CENTER) }
    }

    /** Строка сведений: мелкий значок и короткое значение по центру. */
    private fun infoRow(item: WidgetInfo, drop: Int): Pair<SmallPlan.Row, (Float) -> Unit> {
        val pen = d.pen(MIN_TEXT, 500, 0.9f)
        return SmallPlan.Row(line(MIN_TEXT), drop) to { y: Float -> d.info(item, (w - d.infoWidth(item, pen)) / 2, y + MIN_TEXT * CAP_BASE, pen) }
    }

    /** Три дня внизу 1×2 под тонкой чертой: день, значок (если помещается между ними) и максимум. */
    private fun days(count: Int) {
        val top = h - pad.y - count * DAY_ROW
        d.rule(pad.x, top - DAYS_RULE_GAP / 2, w - pad.x)
        val namePen = d.pen(MIN_TEXT, 500, 0.85f)
        val maxPen = d.tempPen(MIN_TEXT, true, TempTone.Small)
        val left = pad.x - DAY_SPREAD
        fun free(i: Int) = maxW + 2 * DAY_SPREAD - d.width(t.day(m.days[i].date), namePen) - d.width(temperatureText(m.days[i].max), maxPen)
        // Значки у всех дней или ни у одного.
        val icons = (0 until count).all { free(it) >= DAY_ICON + 2 * DAY_ICON_GAP }
        for (i in 0 until count) {
            val day = m.days[i]
            val base = top + i * DAY_ROW + DAY_ROW * DAY_BASE
            val name = t.day(day.date)
            val value = temperatureText(day.max)
            d.text(name, left, base, namePen)
            d.text(value, w - pad.x + DAY_SPREAD, base, maxPen, Paint.Align.RIGHT)
            if (icons) d.smallGlyph(day.condition, true, left + d.width(name, namePen) + (free(i) - DAY_ICON) / 2, base - DAY_ICON + 2f, DAY_ICON, day.isDrizzle)
        }
    }

    // ---- 2×2: город и значок сверху, цифра по центру, под ней состояние и два столбца: максимум и минимум, зонтик и восход
    // или закат, в «Подробно» ещё ощущается и ветер. Фраз нет (решение Димы 09.12); «Минимум» только город, значок и цифра.
    private fun square() {
        val iconSize = if (sky) 0f else SQUARE_ICON
        val cityHeight = city(maxW - if (sky) 0f else iconSize + CITY_ICON_GAP)
        icon(w - pad.x - iconSize + CORNER_ICON_LIFT, SQUARE_ICON_TOP, iconSize)
        val top = pad.y + cityHeight
        if (minimum) {
            val size = heroSize(maxW + SQUARE_HERO_AIR, h - pad.y - top - SQUARE_HERO_GAP)
            d.hero(t.digits, size, pad.x - size * OPTICAL_SHIFT, (top + h - pad.y + size * HERO_DIGIT_HEIGHT) / 2)
            return
        }
        val pen = d.pen(MIN_TEXT, 500, 0.92f)
        // Состояние одной строкой, чуть мельче обычного; не входит и так: переносится по словам.
        val condition = t.condition()
        val one = listOf(SQUARE_STATE, CITY, LABEL).firstOrNull { d.width(condition, d.pen(it, 600)) <= maxW }
        val size = one ?: if (d.longestWord(condition, d.pen(CITY, 600)) <= maxW) CITY else MIN_TEXT
        val conditionPen = d.pen(size, 600)
        val state = d.wrap(condition, conditionPen, maxW, 2)
        val stateHeight = 1f + (state.size - 1) * line(size) + size * DIGIT_HEIGHT
        var rows = infoGrid(pen)
        // Цифра первой: в низком окне «ощущается» и ветер уступают ей место.
        val heroRoom = h - SQUARE_BASE - rows.size * SQUARE_PITCH - stateHeight - max(top, SQUARE_ICON_TOP + iconSize)
        if (heroRoom < SQUARE_HERO_MIN) rows = rows.take(2)
        val columns = SmallPlan.infoColumns(rows.map { row -> row.map { it.width } }, maxW)
        val secondX = max(columns.secondX, maxW * SECOND_COLUMN).takeIf { x -> rows.all { it.size < 2 || x + it[1].width <= maxW } } ?: columns.secondX
        var base = h - SQUARE_BASE
        for (i in rows.indices.reversed()) {
            rows[i].forEachIndexed { index, cell ->
                if (index == 0 || columns.showSecond[i]) cell.draw(if (index == 0) pad.x else pad.x + secondX, base)
            }
            base -= SQUARE_PITCH
        }
        base -= 1f
        state.forEachIndexed { i, text -> d.text(text, pad.x, base - (state.size - 1 - i) * line(size), conditionPen) }
        squareHero(top, base + 1f - stateHeight, iconSize)
    }

    /** Цифра 2×2 посередине между [top] и [bottom]; если дотягивается до значка в углу, встаёт ниже него. */
    private fun squareHero(top: Float, bottom: Float, iconSize: Float) {
        var from = top
        var size = heroSize(maxW + SQUARE_HERO_AIR, bottom - from - SQUARE_HERO_GAP)
        val iconLeft = w - pad.x - iconSize + CORNER_ICON_LIFT
        val reaches = pad.x + d.heroWidth(t.digits, size) > iconLeft && (from + bottom - size * HERO_DIGIT_HEIGHT) / 2 < SQUARE_ICON_TOP + iconSize
        if (iconSize > 0f && reaches) {
            from = SQUARE_ICON_TOP + iconSize
            size = heroSize(maxW + SQUARE_HERO_AIR, bottom - from - SQUARE_HERO_GAP / 2)
        }
        d.hero(t.digits, size, pad.x - size * OPTICAL_SHIFT, (from + bottom + size * HERO_DIGIT_HEIGHT) / 2)
    }

    /** Ячейка строки сведений: ширина и как нарисовать от левого края на нижней линии. */
    private class Cell(val width: Float, val draw: (Float, Float) -> Unit)

    /** Строки сведений 2×2 и 4×1 сверху вниз: максимум и минимум, зонтик и восход или закат; в «Подробно» ощущается и ветер. */
    private fun infoGrid(pen: TextPaint): List<List<Cell>> {
        fun temp(high: Boolean, value: String) = Cell(d.tempWidth(value, HI_LO, high, TempTone.Small)) { x, y -> d.temp(x, y, high, value, HI_LO, TempTone.Small) }
        fun info(item: WidgetInfo) = Cell(d.infoWidth(item, pen)) { x, y -> d.info(item, x, y, pen) }
        return listOf(
            listOf(temp(true, t.high), temp(false, t.low)),
            listOfNotNull(t.rain(), t.sun()).map(::info),
            if (full) listOfNotNull(t.feelsInfo(), t.windInfo()).map(::info) else emptyList(),
        ).filter { it.isNotEmpty() }
    }

    // ---- 4×1: цифра слева, посередине город, состояние и фраза, справа максимум и минимум над осадками и восходом или
    // закатом; в «Подробно» третьей строкой ощущается и ветер. «Минимум»: цифра и город.
    private fun strip() {
        val size = heroSize(d.heroWidth(TWO_DIGITS, STRIP_HERO), min(h - 2 * STRIP_AIR, STRIP_HERO * HERO_DIGIT_HEIGHT))
        val heroX = STRIP_PAD - size * OPTICAL_SHIFT
        d.hero(t.digits, size, heroX, (h + size * HERO_DIGIT_HEIGHT) / 2)
        var x = heroX + d.heroWidth(t.digits, size) + STRIP_GAP
        val right = if (minimum) w - STRIP_PAD else stripColumns(x)
        if (!sky && right - x - STRIP_ICON - STRIP_GAP >= STRIP_MIN_MIDDLE) {
            icon(x - STRIP_GAP / 2, (h - STRIP_ICON) / 2, STRIP_ICON)
            x += STRIP_ICON
        }
        val room = right - x
        val cityPen = d.pen(CITY, 600)
        if (minimum) {
            d.text(d.fit(t.city, cityPen, room), x, h / 2 + CITY * DIGIT_HEIGHT / 2, cityPen)
            if (!sky && x < heroX + d.heroWidth(t.digits, size) + STRIP_ICON) icon(w - STRIP_PAD - STRIP_ICON, (h - STRIP_ICON) / 2, STRIP_ICON)
            return
        }
        d.text(d.fit(t.city, cityPen, room), x, h * STRIP_CITY, cityPen)
        val statePen = d.pen(CITY, 500)
        val iconInLine = if (!sky && x < heroX + d.heroWidth(t.digits, size) + STRIP_ICON) STRIP_SMALL_ICON + ICON_GAP else 0f
        if (iconInLine > 0f) icon(x, h * STRIP_STATE - STRIP_SMALL_ICON + 3f, STRIP_SMALL_ICON)
        val state = d.wrap(t.condition(), statePen, room - iconInLine, 2)
        d.text(state.first(), x + iconInLine, h * STRIP_STATE, statePen)
        // Длинное состояние занимает и строку фразы; фраза, которая не входит целиком, не показывается.
        if (state.size > 1) {
            d.text(state[1], x, h * STRIP_PHRASE, statePen)
            return
        }
        val phrasePen = d.pen(MIN_TEXT, 500, 0.9f)
        val phrase = listOf(t.phrase(), t.shortPhrase()).firstOrNull { d.width(it, phrasePen) <= room } ?: return
        d.text(phrase, x, h * STRIP_PHRASE, phrasePen)
    }

    /** Правые столбцы 4×1; второй убирается, если середине не остаётся места после [midX]. Возвращает, где кончается середина. */
    private fun stripColumns(midX: Float): Float {
        val pen = d.pen(MIN_TEXT, 500, 0.92f)
        var rows = infoGrid(pen)
        var first = rows.maxOf { it[0].width }
        var second = rows.maxOf { it.getOrNull(1)?.width ?: 0f }
        // Середине нужно хотя бы самое длинное слово состояния.
        val need = max(STRIP_MIN_MIDDLE, d.longestWord(t.condition(), d.pen(CITY, 500)) + if (sky) 0f else STRIP_SMALL_ICON + ICON_GAP)
        if (w - STRIP_PAD - first - STRIP_COLUMN_GAP - second - STRIP_GAP - midX < need) {
            rows = rows.take(2).let { kept -> kept[0].map { listOf(it) } }
            first = rows.maxOf { it[0].width }
            second = 0f
        }
        val x1 = w - STRIP_PAD - first - if (second > 0f) STRIP_COLUMN_GAP + second else 0f
        val lines = if (rows.size > 2) STRIP_THREE else STRIP_TWO
        rows.forEachIndexed { i, row ->
            row.forEachIndexed { index, cell -> cell.draw(if (index == 0) x1 else x1 + first + STRIP_COLUMN_GAP, h * lines[i]) }
        }
        return x1 - STRIP_GAP
    }

    // ---- общие части

    /** Название места сверху слева в ширину [room]; возвращает высоту строки (0, если названия нет). */
    private fun city(room: Float): Float {
        if (t.city.isEmpty()) return 0f
        val size = SmallPlan.citySize(optional = false) { d.width(t.city, d.pen(it, 600)) <= room } ?: return 0f
        val pen = d.pen(size, 600)
        d.text(d.fit(t.city, pen, room), pad.x, pad.y + size * CAP_BASE, pen)
        return line(size)
    }

    /** Размер цифры в ширину [maxWidth] и высоту [maxCap], не крупнее двузначной ([SmallPlan.heroSize]). */
    private fun heroSize(maxWidth: Float, maxCap: Float): Float = SmallPlan.heroSize(
        d.heroWidth(t.digits, MEASURE) / MEASURE, d.heroWidth(TWO_DIGITS, MEASURE) / MEASURE, maxWidth, maxCap, HERO_DIGIT_HEIGHT,
    )

    /** Значок погоды в квадрате [size] с левым верхним углом ([x], [y]); на небе его нет. */
    private fun icon(x: Float, y: Float, size: Float) {
        if (!sky && size > 0f) d.glyph(m.condition, m.isDay, m.windy, x, y, size, m.drizzle)
    }

    private companion object {
        const val MEASURE = 100f
        const val TWO_DIGITS = "88"
        const val OPTICAL_SHIFT = 0.04f
        const val ICON_GAP = 4f
        const val TINY_ICON = 22f
        const val TINY_AIR = 8f
        const val TINY_BASE = 12f
        const val TINY_TEMP_GAP = 8f
        const val NARROW_ICON = 34f
        const val NARROW_ICON_GAP = 8f
        const val NARROW_AIR = 6f
        const val NARROW_BASE = 13f
        const val NARROW_PITCH = 24f
        const val CORNER_ICON = 20f
        const val CORNER_ICON_LIFT = 3f
        const val CITY_ICON_GAP = 6f
        const val CITY_GAP = 4f
        const val COLUMN_GAP = 6f
        const val ALERT = 16f
        const val TALL_ICON = 30f
        const val TALL_ICON_MIN = 40f
        const val TALL_ICON_FULL = 24f
        const val TALL_TEMP_GAP = 8f
        const val CITY_DROP = 3
        const val TALL_DAYS = 3
        const val DAY_ROW = 16f
        const val DAY_BASE = 0.72f
        const val DAYS_RULE_GAP = 12f
        const val DAY_SPREAD = 2f
        const val DAY_ICON = 13f
        const val DAY_ICON_GAP = 1.5f
        const val SQUARE_ICON = 34f
        const val SQUARE_ICON_TOP = 8f
        const val SQUARE_HERO_AIR = 3f
        const val SQUARE_HERO_GAP = 8f
        const val SQUARE_HERO_MIN = 44f
        const val SQUARE_BASE = 14f
        const val SQUARE_PITCH = 22f
        const val SQUARE_STATE = 16f
        const val SECOND_COLUMN = 0.53f
        const val STRIP_HERO = 66f
        const val STRIP_AIR = 14f
        const val STRIP_PAD = 11f
        const val STRIP_GAP = 12f
        const val STRIP_ICON = 30f
        const val STRIP_SMALL_ICON = 16f
        const val STRIP_MIN_MIDDLE = 84f
        const val STRIP_COLUMN_GAP = 10f
        const val STRIP_CITY = 0.385f
        const val STRIP_STATE = 0.61f
        const val STRIP_PHRASE = 0.81f
        val STRIP_TWO = floatArrayOf(0.405f, 0.725f)
        val STRIP_THREE = floatArrayOf(0.32f, 0.585f, 0.85f)
    }
}
