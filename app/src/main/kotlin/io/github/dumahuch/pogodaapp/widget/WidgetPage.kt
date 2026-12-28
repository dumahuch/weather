package io.github.dumahuch.pogodaapp.widget

import android.content.Context
import android.graphics.Paint
import android.text.TextPaint
import io.github.dumahuch.pogodaapp.home.temperatureText
import io.github.dumahuch.pogodaapp.widget.SmallPlan.CITY
import io.github.dumahuch.pogodaapp.widget.SmallPlan.MIN_TEXT
import io.github.dumahuch.pogodaapp.widget.WidgetDrawer.Companion.DIGIT_HEIGHT
import io.github.dumahuch.pogodaapp.widget.WidgetDrawer.Companion.HERO_DIGIT_HEIGHT
import kotlin.math.max
import kotlin.math.min

/**
 * Большие виджеты 4×2 и 4×4 на готовом фоне (доска 15 макета, шаг 278), по делению «Сведения» [detail]: «Минимум» город и
 * крупная температура, «Обычно» состояние, фраза про осадки, максимум и минимум и показатели, «Подробно» ещё дни. Часов нет.
 * На небе ([sky]) значка текущей погоды нет. Размеры [w] и [h] в dp; цифра и промежутки считаются от окна, текст не
 * мельче 12, что не помещается, убирается.
 */
internal class WidgetPage(
    context: Context,
    private val d: WidgetDrawer,
    private val m: WidgetModel,
    private val w: Float,
    private val h: Float,
    private val sky: Boolean,
    private val detail: WidgetDetail,
) {
    private val t = WidgetText(context, m)
    private val px = if (w < NARROW_BELOW) 14f else 18f
    private val py = if (h < SHORT_BELOW) 13f else 16f
    private val content = w - 2 * px

    /** Низ строки с названием места. */
    private val contentTop = py + HEADER

    fun draw(layout: WidgetLayout) = when (layout) {
        WidgetLayout.Wide -> wide()
        WidgetLayout.Large -> large()
        // Остальные: SmallWidgetPage.
        WidgetLayout.Tiny, WidgetLayout.Narrow, WidgetLayout.Tall, WidgetLayout.Strip, WidgetLayout.Square -> Unit
    }

    // ---- 4×2
    private fun wide() {
        header(WIDE_ICON)
        when (detail) {
            WidgetDetail.Minimum -> wideMinimum()
            WidgetDetail.Normal -> wideNormal()
            WidgetDetail.Full -> wideFull()
        }
    }

    private fun wideMinimum() {
        val room = h - py - contentTop
        val iconSize = if (sky) 0f else min(MINIMUM_ICON, room)
        val size = heroSize(content - iconSize - WIDE_GAP, room - MINIMUM_AIR, WIDE_HERO)
        heroCentred(size, contentTop, h - py)
        icon(w - px - iconSize, contentTop + (room - iconSize) / 2, iconSize)
    }

    /** Цифра слева, справа столбик: состояние и фраза, черта, максимум и минимум, черта, зонтик и восход или закат. */
    private fun wideNormal() {
        val gap = if (w < NARROW_BELOW) 16f else WIDE_GAP
        val infoPen = d.pen(MIN_TEXT, 500, 0.95f)
        val infos = listOfNotNull(t.rain(), t.sun())
        val columnMin = max(max(COLUMN_MIN, pairWidth(HI_LO_BIG, PAIR_GAP)), infos.sumOf { d.infoWidth(it, infoPen).toDouble() }.toFloat() + INFO_GAP_MIN)
        val size = heroSize(content - gap - columnMin, h - py - contentTop - MINIMUM_AIR, WIDE_HERO)
        heroCentred(size, contentTop, h - py)
        val x = px - size * OPTICAL_SHIFT + d.heroWidth(t.digits, size) + gap
        val width = w - px - x

        val statePen = d.pen(STATE, 600)
        val phrasePen = d.pen(PHRASE, 500)
        val state = d.wrap(t.condition(), statePen, width, 2)
        // На стекле первая строка, дотянувшаяся до значка справа сверху, начинается под ним.
        val underIcon = !sky && x + d.width(state.first(), statePen) > w - px - WIDE_ICON
        val top = if (underIcon) max(contentTop, py - HEADER_ICON_LIFT + WIDE_ICON - (STATE_LINE - STATE * DIGIT_HEIGHT) / 2) else contentTop
        val room = h - py - top
        var phrase = d.wrap(t.phrase(), phrasePen, width, 2)
        var showInfo = infos.isNotEmpty()
        fun height() = state.size * STATE_LINE + phrase.size * PHRASE_LINE + RULE_BLOCK + PAIR_LINE + if (showInfo) RULE_BLOCK + INFO_LINE else 0f
        // Фраза в одну строку, только если целиком; иначе сначала уходит строка сведений.
        if (height() > room && d.width(t.phrase(), phrasePen) <= width) phrase = listOf(t.phrase())
        if (height() > room) showInfo = false
        if (height() > room) phrase = d.wrap(t.phrase(), phrasePen, width, 1)
        var y = top + (room - height()) / 2
        for (line in state) {
            d.text(line, x, y + baseline(STATE, STATE_LINE), statePen)
            y += STATE_LINE
        }
        for (line in phrase) {
            d.text(line, x, y + baseline(PHRASE, PHRASE_LINE), phrasePen)
            y += PHRASE_LINE
        }
        d.rule(x, y + RULE_BLOCK / 2, w - px)
        y += RULE_BLOCK
        pair(x, y + baseline(HI_LO_BIG, PAIR_LINE), HI_LO_BIG, PAIR_GAP)
        y += PAIR_LINE
        if (!showInfo) return
        d.rule(x, y + RULE_BLOCK / 2, w - px)
        y += RULE_BLOCK
        var at = x
        val spread = if (infos.sumOf { d.infoWidth(it, infoPen).toDouble() }.toFloat() + INFO_GAP_MAX <= width) INFO_GAP_MAX else INFO_GAP_MIN
        for (item in infos) at += d.info(item, at, y + baseline(MIN_TEXT, INFO_LINE), infoPen) + spread
    }

    /** Сверху цифра, состояние с максимумом и минимумом и сведения двумя столбцами, под чертой четыре дня во всю ширину. */
    private fun wideFull() {
        val daysTop = h - py - DAYS_HEIGHT
        val ruleY = daysTop - DAYS_RULE_GAP
        d.rule(px, ruleY, w - px)
        wideDays(daysTop)

        wideTop(ruleY)
    }

    /** Как разложена верхняя строка 4×2 «Подробно»; [stacked]: максимум и минимум друг под другом. */
    private class Top(val size: Float, val gap: Float, val stateWidth: Float, val items: List<WidgetInfo>, val columns: Int, val stacked: Boolean)

    /**
     * Верхняя строка: цифра, состояние с максимумом и минимумом, сведения столбцами. Берётся первая раскладка, которая
     * входит по ширине: уже промежутки и мельче цифра, потом перенос состояния по словам, один столбец сведений, без них.
     * Слово состояния при этом не режется.
     */
    private fun wideTop(ruleY: Float) {
        val pen = d.pen(MIN_TEXT, 500, 0.95f)
        val statePen = d.pen(PHRASE_STATE, 600)
        val all = listOfNotNull(t.rain(), t.sun(), t.feelsInfo(), t.windInfo())
        val short = listOfNotNull(t.rain(), t.sun())
        val pair = pairWidth(CITY, PAIR_GAP_SMALL)
        val single = max(d.tempWidth(t.high, CITY, true, TempTone.Big), d.tempWidth(t.low, CITY, false, TempTone.Big))
        val word = d.longestWord(t.condition(), statePen)
        val full = heroSize(content, ruleY - contentTop - 2 * TOP_AIR, TOP_HERO)
        val whole = max(pair, d.width(t.condition(), statePen))
        val wrapped = max(pair, word)

        fun columnWidths(items: List<WidgetInfo>, columns: Int) =
            (0 until columns).map { c -> items.filterIndexed { i, _ -> i % columns == c }.maxOfOrNull { d.infoWidth(it, pen) } ?: 0f }
        fun gridWidth(items: List<WidgetInfo>, columns: Int) =
            if (items.isEmpty()) 0f else columnWidths(items, columns).sum() + GRID_GAP * (columns - 1)

        fun attempt(items: List<WidgetInfo>, columns: Int, gap: Float, stateWidth: Float, stacked: Boolean, minSize: Float): Top? {
            val grid = gridWidth(items, columns)
            val rest = gap + stateWidth + if (items.isEmpty()) 0f else gap + grid
            val size = min(full, (content - rest) * MEASURE / d.heroWidth(t.digits, MEASURE))
            return if (size >= min(minSize, full)) Top(size, gap, stateWidth, items, columns, stacked) else null
        }

        val top = attempt(all, 2, TOP_GAP, whole, false, full)
            ?: attempt(all, 2, TOP_GAP_NARROW, whole, false, full)
            ?: attempt(all, 2, TOP_GAP_NARROW, wrapped, false, TOP_HERO_MIN)
            ?: attempt(short, 1, TOP_GAP_NARROW, wrapped, false, TOP_HERO_MIN)
            ?: attempt(short, 1, TOP_GAP_NARROW, max(single, word), true, TOP_HERO_MIN)
            ?: attempt(emptyList(), 1, TOP_GAP_NARROW, wrapped, false, TOP_HERO_MIN)
            ?: Top(heroSize(content - TOP_GAP_NARROW - max(single, word), ruleY - contentTop - 2 * TOP_AIR, TOP_HERO), TOP_GAP_NARROW, max(single, word), emptyList(), 1, true)

        val middle = (contentTop + ruleY) / 2
        d.hero(t.digits, top.size, px - top.size * OPTICAL_SHIFT, middle + top.size * HERO_DIGIT_HEIGHT / 2)
        val x = px - top.size * OPTICAL_SHIFT + d.heroWidth(t.digits, top.size) + top.gap
        val state = d.wrap(t.condition(), statePen, top.stateWidth + 1f, 2)
        var y = middle - (state.size * TOP_STATE_LINE + TOP_PAIR_LINE * if (top.stacked) 2 else 1) / 2
        for (line in state) {
            d.text(line, x, y + baseline(PHRASE_STATE, TOP_STATE_LINE), statePen)
            y += TOP_STATE_LINE
        }
        if (top.stacked) {
            d.temp(x, y + baseline(CITY, TOP_PAIR_LINE), true, t.high, CITY, TempTone.Big)
            d.temp(x, y + TOP_PAIR_LINE + baseline(CITY, TOP_PAIR_LINE), false, t.low, CITY, TempTone.Big)
        } else {
            pair(x, y + baseline(CITY, TOP_PAIR_LINE), CITY, PAIR_GAP_SMALL)
        }

        if (top.items.isEmpty()) return
        val gridX = w - px - gridWidth(top.items, top.columns)
        val rows = (top.items.size + top.columns - 1) / top.columns
        val first = middle - (rows * INFO_LINE + (rows - 1) * GRID_ROW_GAP) / 2
        val widths = columnWidths(top.items, top.columns)
        top.items.forEachIndexed { i, item ->
            val column = i % top.columns
            val left = gridX + widths.take(column).sum() + GRID_GAP * column
            d.info(item, left, first + (i / top.columns) * (INFO_LINE + GRID_ROW_GAP) + baseline(MIN_TEXT, INFO_LINE), pen)
        }
    }

    /** Четыре дня в ряд: название и дата, рядом значок, ниже максимум и минимум. */
    private fun wideDays(top: Float) {
        val namePen = d.pen(CITY, 600)
        val datePen = d.pen(MIN_TEXT, 500, rgb = PALE)
        // Максимум и минимум в столбце рядом, до соседнего столбца остаётся заметный промежуток; отрицательные двузначные в
        // узком окне чуть мельче, а если и так тесно, дней три.
        fun pairs(size: Float) = m.days.take(WIDE_DAYS).maxOfOrNull {
            d.width(temperatureText(it.max), d.tempPen(size, true, TempTone.Big)) + d.width(temperatureText(it.min), d.tempPen(size, false, TempTone.Big))
        } ?: 0f
        fun fits(size: Float) = pairs(size) + PAIR_GAP_TIGHT + DAY_PAIR_AIR <= content / WIDE_DAYS
        val count = if (fits(MIN_TEXT)) WIDE_DAYS else WIDE_DAYS - 1
        val tempSize = if (count < WIDE_DAYS || fits(CITY)) CITY else MIN_TEXT
        val column = content / count
        val shown = m.days.take(count)
        val tempGap = if (pairs(tempSize) + PAIR_GAP_SMALL + DAY_PAIR_AIR <= column) PAIR_GAP_SMALL else PAIR_GAP_TIGHT
        shown.forEachIndexed { i, day ->
            val x = px + column * i
            val name = t.day(day.date)
            val date = d.fit(t.date(day.date), datePen, column - DAY_COLUMN_AIR)
            d.text(name, x, top + NAME_BASE, namePen)
            d.text(date, x, top + DATE_BASE, datePen)
            val text = max(d.width(name, namePen), d.width(date, datePen))
            val free = column - text - DAY_COLUMN_AIR
            val glyph = min(DAY_GLYPH, free)
            if (glyph >= DAY_GLYPH_MIN) d.smallGlyph(day.condition, true, x + text + min(DAY_GLYPH_GAP, free - glyph + DAY_COLUMN_AIR / 2), top + (DATE_BASE - glyph) / 2, glyph, day.isDrizzle)
            val high = temperatureText(day.max)
            val highPen = d.tempPen(tempSize, true, TempTone.Big)
            d.text(high, x, top + TEMPS_BASE, highPen)
            d.text(temperatureText(day.min), x + d.width(high, highPen) + tempGap, top + TEMPS_BASE, d.tempPen(tempSize, false, TempTone.Big))
        }
    }

    // ---- 4×4
    private fun large() {
        header(LARGE_ICON)
        when (detail) {
            WidgetDetail.Minimum -> largeMinimum()
            WidgetDetail.Normal -> largeNormal()
            WidgetDetail.Full -> largeFull()
        }
    }

    private fun largeMinimum() {
        val statePen = d.pen(STATE, 600)
        d.text(d.fit(t.condition(), statePen, content - if (sky) 0f else LARGE_ICON), px, contentTop + baseline(STATE, STATE_LINE), statePen)
        val top = contentTop + STATE_LINE
        val size = heroSize(content, (h - py - top) * MINIMUM_HERO_SHARE, LARGE_HERO)
        d.hero(t.digits, size, px - size * OPTICAL_SHIFT, h - py)
        val room = h - py - size * HERO_DIGIT_HEIGHT - top - 2 * TOP_AIR
        val side = min(LARGE_MINIMUM_ICON, room)
        if (side >= LARGE_ICON) icon(w - px - side, top + TOP_AIR, side)
    }

    /** Цифра посередине, под ней состояние с максимумом и минимумом, фраза и ветер, влажность, осадки. */
    private fun largeNormal() {
        val factsTop = h - py - FACTS_HEIGHT
        facts(factsTop)
        val ruleY = factsTop - LARGE_RULE_GAP
        d.rule(px, ruleY, w - px)
        val phrasePen = d.pen(PHRASE, 500)
        val phrase = d.wrap(t.phraseWithFeels(), phrasePen, content, 2)
        var y = ruleY - LARGE_RULE_GAP - phrase.size * PHRASE_LINE
        phrase.forEachIndexed { i, line -> d.text(line, px, y + i * PHRASE_LINE + baseline(PHRASE, PHRASE_LINE), phrasePen) }
        // Максимум и минимум справа от состояния; длинному состоянию вся строка, а они строкой ниже.
        val pairWidth = pairWidth(HI_LO_BIG, PAIR_GAP)
        val statePen = d.pen(STATE, 600)
        val beside = d.width(t.condition(), statePen) <= content - pairWidth - PAIR_GAP
        val state = d.wrap(t.condition(), statePen, content, 2)
        y -= state.size * STATE_LINE + STATE_PHRASE_GAP + if (beside) 0f else PAIR_LINE
        state.forEachIndexed { i, line -> d.text(line, px, y + i * STATE_LINE + baseline(STATE, STATE_LINE), statePen) }
        if (beside) {
            pair(w - px - pairWidth, y + baseline(STATE, STATE_LINE), HI_LO_BIG, PAIR_GAP)
        } else {
            pair(px, y + state.size * STATE_LINE + baseline(HI_LO_BIG, PAIR_LINE), HI_LO_BIG, PAIR_GAP)
        }
        val iconBottom = if (sky) 0f else py - HEADER_ICON_LIFT + LARGE_ICON
        val top = max(contentTop, iconBottom)
        val size = heroSize(content, y - top - 2 * TOP_AIR, LARGE_HERO)
        heroCentred(size, top, y)
    }

    /** Цифра со столбиком рядом, ветер, влажность и осадки между чертами, ниже пять дней строками. */
    private fun largeFull() {
        val statePen = d.pen(STATE, 600)
        val feelsPen = d.pen(PHRASE, 500)
        val iconRoom = if (sky) 0f else LARGE_ICON
        val columnMin = maxOf(pairWidth(HI_LO_BIG, PAIR_GAP), d.width(t.feels(), feelsPen), d.longestWord(t.condition(), statePen) + iconRoom)
        val size = heroSize(content - TOP_GAP - columnMin, LARGE_TOP_HERO * HERO_DIGIT_HEIGHT, LARGE_TOP_HERO)
        val x = px - size * OPTICAL_SHIFT + d.heroWidth(t.digits, size) + TOP_GAP
        val width = w - px - x
        // Длинное состояние переносится на вторую строку.
        val state = d.wrap(t.condition(), statePen, width - iconRoom, 2)
        val columnHeight = state.size * STATE_LINE + PAIR_LINE + PHRASE_LINE
        val rowHeight = max(size * HERO_DIGIT_HEIGHT, columnHeight)

        // Высокому окну лишняя высота раздаётся промежуткам, чтобы дни не кончались задолго до низа.
        val days = min(WidgetModels.DAYS, m.days.size)
        val used = contentTop + TOP_AIR + rowHeight + 3 * FULL_RULE_GAP + FACTS_HEIGHT + LARGE_DAYS_BOTTOM
        val air = FULL_RULE_GAP + ((h - used - days * ROW_EVEN) / GAPS).coerceIn(0f, FULL_RULE_GAP)
        val rowTop = contentTop + TOP_AIR + (air - FULL_RULE_GAP)

        d.hero(t.digits, size, px - size * OPTICAL_SHIFT, rowTop + (rowHeight + size * HERO_DIGIT_HEIGHT) / 2)
        var y = rowTop + (rowHeight - columnHeight) / 2
        for (line in state) {
            d.text(line, x, y + baseline(STATE, STATE_LINE), statePen)
            y += STATE_LINE
        }
        pair(x, y + baseline(HI_LO_BIG, PAIR_LINE), HI_LO_BIG, PAIR_GAP)
        y += PAIR_LINE
        d.text(d.fit(t.feels(), feelsPen, width), x, y + baseline(PHRASE, PHRASE_LINE), feelsPen)

        val firstRule = rowTop + rowHeight + air
        d.rule(px, firstRule, w - px)
        facts(firstRule + air)
        largeDays(firstRule + 2 * air + FACTS_HEIGHT)
    }

    /** Ветер, влажность и осадки столбцами от [top]: бледная подпись и значение. Столбцы равные; длинной подписи шире. */
    private fun facts(top: Float) {
        val labelPen = d.pen(MIN_TEXT, 600, rgb = PALE)
        val valuePen = d.pen(FACT_VALUE, 600)
        val facts = t.facts()
        val needs = facts.map { (label, value) -> max(d.width(label, labelPen), d.width(value, valuePen)) + FACT_AIR }
        val spare = (content - needs.sum()) / facts.size
        val columns = if (needs.all { it <= content / facts.size }) needs.map { content / facts.size } else needs.map { it + spare }
        var x = px
        facts.forEachIndexed { i, (label, value) ->
            d.text(d.fit(label, labelPen, columns[i]), x, top + FACT_LABEL_BASE, labelPen)
            d.text(d.fit(value, valuePen, columns[i]), x, top + FACT_VALUE_BASE, valuePen)
            x += columns[i]
        }
    }

    /** Дни строками через черту: название и дата, значок, минимум, полоска температур и максимум. Сколько влезает, до пяти. */
    private fun largeDays(top: Float) {
        val room = h - top - LARGE_DAYS_BOTTOM
        val count = min(min(WidgetModels.DAYS, m.days.size), (room / ROW_MIN).toInt())
        if (count <= 0) return
        val row = min(ROW_MAX, room / count)
        val namePen = d.pen(CITY, 600)
        val datePen = d.pen(MIN_TEXT, 500, rgb = PALE)
        val lowPen = d.tempPen(CITY, false, TempTone.Big)
        val highPen = d.tempPen(CITY, true, TempTone.Big)
        val dates = m.days.take(count).map { t.date(it.date) }
        val nameWidth = max(NAME_COLUMN, dates.maxOf { d.width(it, datePen) })
        val gap = if (w < NARROW_BELOW) 6f else ROW_GAP
        val lowRight = px + nameWidth + gap + DAY_GLYPH + gap + TEMP_COLUMN
        val barFrom = lowRight + gap + BAR_AIR
        val barTo = w - px - TEMP_COLUMN - gap - BAR_AIR
        for (i in 0 until count) {
            val day = m.days[i]
            val y0 = top + i * row
            val cy = y0 + row / 2
            d.rule(px, y0, w - px)
            d.text(t.day(day.date), px, cy - 2f, namePen)
            d.text(dates[i], px, cy + MIN_TEXT + 1f, datePen)
            d.smallGlyph(day.condition, true, px + nameWidth + gap, cy - DAY_GLYPH / 2, DAY_GLYPH, day.isDrizzle)
            val base = cy + CITY * DIGIT_HEIGHT / 2
            d.text(temperatureText(day.min), lowRight, base, lowPen, Paint.Align.RIGHT)
            d.rangeBar(barFrom, barTo, cy, m.ranges[i].start, m.ranges[i].width, day.min, day.max)
            d.text(temperatureText(day.max), w - px, base, highPen, Paint.Align.RIGHT)
        }
    }

    // ---- общие части

    /** Название места слева сверху, на стекле и без фона значок погоды стороной [iconSize] справа сверху. */
    private fun header(iconSize: Float) {
        val pen = d.pen(CITY, 600)
        d.text(d.fit(t.city, pen, content - if (sky) 0f else iconSize + PAIR_GAP_SMALL), px, py + baseline(CITY, HEADER), pen)
        if (detail != WidgetDetail.Minimum) icon(w - px - iconSize, py - HEADER_ICON_LIFT, iconSize)
    }

    private fun icon(x: Float, y: Float, size: Float) {
        if (!sky && size > 0f) d.glyph(m.condition, m.isDay, m.windy, x, y, size, m.drizzle)
    }

    /** Нижняя линия букв размера [size] в строке высоты [line]. */
    private fun baseline(size: Float, line: Float): Float = (line + size * DIGIT_HEIGHT) / 2

    /** Максимум и минимум со стрелками в одну строку. */
    private fun pair(x: Float, baseline: Float, size: Float, gap: Float) {
        val first = d.temp(x, baseline, true, t.high, size, TempTone.Big)
        d.temp(x + first + gap, baseline, false, t.low, size, TempTone.Big)
    }

    private fun pairWidth(size: Float, gap: Float): Float =
        d.tempWidth(t.high, size, true, TempTone.Big) + gap + d.tempWidth(t.low, size, false, TempTone.Big)

    /** Размер цифры: в ширину [maxWidth] и высоту [maxCap], не крупнее двузначной и не крупнее [maxSize]. */
    private fun heroSize(maxWidth: Float, maxCap: Float, maxSize: Float): Float = min(
        maxSize,
        SmallPlan.heroSize(
            d.heroWidth(t.digits, MEASURE) / MEASURE, d.heroWidth(TWO_DIGITS, MEASURE) / MEASURE, maxWidth, maxCap, HERO_DIGIT_HEIGHT,
        ),
    )

    /** Цифра у левого поля по середине высоты от [top] до [bottom]. */
    private fun heroCentred(size: Float, top: Float, bottom: Float) {
        d.hero(t.digits, size, px - size * OPTICAL_SHIFT, (top + bottom + size * HERO_DIGIT_HEIGHT) / 2)
    }

    private companion object {
        const val MEASURE = 100f
        const val TWO_DIGITS = "88"
        const val OPTICAL_SHIFT = 0.04f
        const val PALE = 0xE3EAF3
        const val NARROW_BELOW = 330f
        const val SHORT_BELOW = 230f
        const val HEADER = 18f
        const val HEADER_ICON_LIFT = 6f
        const val TOP_AIR = 4f

        const val STATE = 18f
        const val STATE_LINE = 23f
        const val PHRASE = 14f
        const val PHRASE_LINE = 19f
        const val HI_LO_BIG = 16f
        const val PAIR_LINE = 20f
        const val PAIR_GAP = 14f
        const val PAIR_GAP_SMALL = 8f
        const val PAIR_GAP_TIGHT = 3f
        const val INFO_LINE = 16f
        const val INFO_GAP_MIN = 10f
        const val INFO_GAP_MAX = 20f

        const val WIDE_ICON = 34f
        const val WIDE_HERO = 148f
        const val WIDE_GAP = 28f
        const val MINIMUM_ICON = 120f
        const val MINIMUM_AIR = 8f
        const val COLUMN_MIN = 100f
        const val RULE_BLOCK = 17f

        const val TOP_HERO = 84f
        const val TOP_HERO_MIN = 56f
        const val TOP_GAP = 20f
        const val TOP_GAP_NARROW = 12f
        const val PHRASE_STATE = 16f
        const val TOP_STATE_LINE = 20f
        const val TOP_PAIR_LINE = 22f
        const val GRID_GAP = 16f
        const val GRID_ROW_GAP = 8f

        const val WIDE_DAYS = 4
        const val DAYS_HEIGHT = 54f
        const val DAYS_RULE_GAP = 9f
        const val NAME_BASE = 12f
        const val DATE_BASE = 28f
        const val TEMPS_BASE = 52f
        const val DAY_PAIR_AIR = 10f
        const val DAY_COLUMN_AIR = 6f
        const val DAY_GLYPH = 24f
        const val DAY_GLYPH_MIN = 16f
        const val DAY_GLYPH_GAP = 8f

        const val LARGE_ICON = 40f
        const val LARGE_HERO = 210f
        const val LARGE_TOP_HERO = 104f
        const val LARGE_MINIMUM_ICON = 150f
        const val MINIMUM_HERO_SHARE = 0.6f
        const val LARGE_RULE_GAP = 12f
        const val FULL_RULE_GAP = 8f
        const val STATE_PHRASE_GAP = 2f
        const val FACTS_HEIGHT = 36f
        const val FACT_VALUE = 16f
        const val FACT_LABEL_BASE = 12f
        const val FACT_VALUE_BASE = 33f
        const val FACT_AIR = 8f
        const val ROW_MIN = 34f
        const val ROW_EVEN = 52f
        const val ROW_MAX = 62f
        const val GAPS = 4f
        const val ROW_GAP = 10f
        const val NAME_COLUMN = 42f
        const val TEMP_COLUMN = 30f
        const val BAR_AIR = 4f
        const val LARGE_DAYS_BOTTOM = 6f
    }
}
