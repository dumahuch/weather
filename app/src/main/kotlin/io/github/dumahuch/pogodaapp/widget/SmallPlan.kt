package io.github.dumahuch.pogodaapp.widget

import kotlin.math.max
import kotlin.math.min

/**
 * Расчёты малых виджетов (1×1, 2×1, 1×2, 2×2; решения Димы 08.12.2026, claude/topics/widget-small.md; доска 14). Всё в dp
 * виджета: текст не мельче [MIN_TEXT], что не помещается, убирается, а не уменьшается. Ширину текста меряет рисовальщик
 * и передаёт сюда функцией, поэтому логика без Android: [SmallPlanTest].
 */
internal object SmallPlan {
    const val CITY = 14f
    const val LABEL = 13f
    const val HI_LO = 14f
    const val MIN_TEXT = 12f

    /** Шаг строк в долях размера шрифта и подъём нижней линии от верха строки. */
    const val LINE = 1.32f
    const val CAP_BASE = 0.74f

    /** Поля: в одну клетку шириной (до [NARROW_WIDTH] dp) поуже, иначе 12 dp со всех сторон. */
    const val NARROW_WIDTH = 100f

    /** Промежутки столбика 1×2: не меньше и не больше. */
    const val MIN_GAP = 7f
    const val MAX_GAP = 14f

    /** Промежуток между двумя значениями строки сведений 2×2: обычный и, если не влезает, узкий. */
    const val INFO_GAP_WIDE = 14f
    const val INFO_GAP_NARROW = 8f

    /** Цифра не мельче этого, даже если места совсем мало. */
    private const val MIN_HERO = 10f

    data class Pad(val x: Float, val y: Float)

    fun pad(width: Float): Pad = if (width < NARROW_WIDTH) Pad(8f, 10f) else Pad(12f, 12f)

    fun line(size: Float): Float = size * LINE

    /**
     * Размер цифры температуры: занимает ширину [maxWidth] и высоту [maxCap] (по высоте цифр [digitHeight]), но не крупнее,
     * чем была бы двузначная (решение Димы 08.12: «8°» размером как «24°», иначе «как для слепых»). [widthPerSize] ширина
     * самой температуры на единицу размера шрифта, [twoDigitsPerSize] ширина «88°».
     */
    fun heroSize(widthPerSize: Float, twoDigitsPerSize: Float, maxWidth: Float, maxCap: Float, digitHeight: Float): Float =
        max(MIN_HERO, min(maxWidth / max(widthPerSize, twoDigitsPerSize), maxCap / digitHeight))

    /**
     * Размер названия места: 14, при нехватке 13 и 12. Не влезает и в 12: в узких виджетах ([optional]) названия нет (решение
     * Димы 08.12), в остальных 12 с многоточием. [fits] отвечает, помещается ли название при данном размере.
     */
    fun citySize(optional: Boolean, fits: (Float) -> Boolean): Float? =
        listOf(CITY, 13f, MIN_TEXT).firstOrNull(fits) ?: if (optional) null else MIN_TEXT

    /** Столбцы строк сведений 2×2: где начинается второй столбец и у каких строк второе значение помещается. */
    data class InfoColumns(val secondX: Float, val showSecond: List<Boolean>)

    /**
     * Строки по два значения ([rows]: ширины значка с числом, второго может не быть) в двух ровных столбцах шириной [maxWidth]:
     * вторые значения встают друг под другом. Промежуток [INFO_GAP_WIDE], а если вторые значения так не влезают, [INFO_GAP_NARROW];
     * не влезшее и там не рисуется.
     */
    fun infoColumns(rows: List<List<Float>>, maxWidth: Float): InfoColumns {
        val first = rows.maxOfOrNull { it.firstOrNull() ?: 0f } ?: 0f
        fun fits(gap: Float) = rows.all { it.size < 2 || first + gap + it[1] <= maxWidth }
        val gap = if (fits(INFO_GAP_WIDE)) INFO_GAP_WIDE else INFO_GAP_NARROW
        return InfoColumns(first + gap, rows.map { it.size >= 2 && first + gap + it[1] <= maxWidth })
    }

    /** Строка столбика 1×2: высота и очередь на выход, когда места мало (0 не уходит никогда, больше уходит раньше). */
    data class Row(val height: Float, val drop: Int)

    /** Что поместилось в столбик: номера строк по порядку, есть ли дни внизу и верх каждой оставшейся строки. */
    data class Column(val keep: List<Int>, val days: Boolean, val tops: List<Float>)

    /**
     * Столбик 1×2 высоты [room]. Первые [split] строк прижаты к верху, остальные к низу (доска 14); если всё прижато к верху
     * ([split] = числу строк), столбик стоит по центру с равными промежутками [MIN_GAP]…[MAX_GAP], так же, когда внизу дни
     * ([daysHeight], «Подробно»): им уступают строки с очередью [DROP_FOR_DAYS] и выше (город, восход или закат); если и так
     * не помещаются, дней нет и эти строки возвращаются. Дальше, пока не помещается, уходят строки с самой большой очередью.
     */
    fun column(rows: List<Row>, room: Float, daysHeight: Float?, split: Int = rows.size): Column {
        fun need(keep: List<Int>): Float = keep.sumOf { rows[it].height.toDouble() }.toFloat() + MIN_GAP * (keep.size - 1).coerceAtLeast(0)
        val all = rows.indices.toList()
        if (daysHeight != null) {
            val roomAbove = room - daysHeight
            var keep = all
            while (need(keep) > roomAbove) {
                val worst = keep.maxByOrNull { rows[it].drop } ?: break
                if (rows[worst].drop < DROP_FOR_DAYS) break
                keep = keep - worst
            }
            if (need(keep) <= roomAbove) return Column(keep, true, centred(rows, keep, roomAbove))
        }
        var keep = all
        while (need(keep) > room) {
            val worst = keep.maxByOrNull { rows[it].drop } ?: break
            if (rows[worst].drop == 0) break
            keep = keep - worst
        }
        return Column(keep, false, if (split >= rows.size) centred(rows, keep, room) else pinned(rows, keep, room, split))
    }

    private fun centred(rows: List<Row>, keep: List<Int>, room: Float): List<Float> {
        val content = keep.sumOf { rows[it].height.toDouble() }.toFloat()
        val gap = ((room - content) / (keep.size + 1)).coerceIn(MIN_GAP, MAX_GAP)
        var y = (room - content - gap * (keep.size - 1)) / 2
        return keep.map { i -> y.also { y += rows[i].height + gap } }
    }

    private fun pinned(rows: List<Row>, keep: List<Int>, room: Float, split: Int): List<Float> {
        val bottom = keep.filter { it >= split }
        var top = 0f
        var low = room - bottom.sumOf { rows[it].height.toDouble() }.toFloat() - MIN_GAP * (bottom.size - 1).coerceAtLeast(0)
        return keep.map { i ->
            if (i < split) {
                top.also { top += rows[i].height + MIN_GAP }
            } else {
                low.also { low += rows[i].height + MIN_GAP }
            }
        }
    }

    /** Строки с этой очередью и выше уходят ради дней в «Подробно». */
    const val DROP_FOR_DAYS = 2

}
