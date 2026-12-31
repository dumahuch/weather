package io.github.dumahuch.pogodaapp.ui.home

/**
 * Края и радиусы общей фигуры выбранного часа и панели ([hourBlock]). Все числа в пикселях.
 * [tabLeft] и [tabRight] края вкладки, [tabRadius] радиус её верхних углов. [leftCorner] и [rightCorner] радиусы верхних
 * углов панели по бокам от вкладки, [leftFillet] и [rightFillet] радиусы внутренних скруглений на стыке вкладки и панели.
 */
internal class HourBlockEdges(
    val tabLeft: Float,
    val tabRight: Float,
    val tabRadius: Float,
    val leftCorner: Float,
    val leftFillet: Float,
    val rightCorner: Float,
    val rightFillet: Float,
)

internal object HourBlockGeometry {

    /**
     * Фигура всегда одна: вкладка переходит в панель без шва (Дима 03.12.2026: «должно раскрываться, один большой
     * элемент, а там два плохо сросшихся»). Раньше у крайней колонки вкладка стояла на 2 dp правее края панели, а у панели
     * был скруглённый угол: между ними оставалась ступенька с вырезом.
     *
     * Правила. Боковой зазор между краем вкладки и краем панели: пока он не больше [snap], вкладка упирается в край панели
     * (стоит вровень, левый край идёт одной прямой от верхнего угла вкладки до нижнего угла панели). [snap] не меньше
     * зазора крайней колонки в покое, иначе у первого часа остаётся ступенька (Дима 30.12.2026). От [snap] до
     * [bodyRadius] + [fillet] зазор плавно растёт от нуля до обычного, дальше он обычный. Радиус верхнего
     * угла панели и внутреннего скругления с каждой стороны уменьшаются вместе с зазором, поэтому форма меняется непрерывно,
     * пока лента прокручивается. Колонка, ушедшая за край панели, ужимает вкладку; когда от неё ничего не осталось, результат
     * `null` и рисуется одна панель.
     *
     * [columnLeft] и [columnRight] границы колонки часа, [bodyLeft] и [bodyRight] границы панели, [inset] отступ вкладки
     * от границ колонки, [tabRadius] радиус верхних углов вкладки, [bodyRadius] и [fillet] радиусы панели и внутреннего
     * скругления (уже ограниченные высотой панели).
     */
    fun edges(
        columnLeft: Float,
        columnRight: Float,
        bodyLeft: Float,
        bodyRight: Float,
        inset: Float,
        tabRadius: Float,
        bodyRadius: Float,
        fillet: Float,
        snap: Float,
    ): HourBlockEdges? {
        val reach = bodyRadius + fillet
        val left = bodyLeft + snapped(columnLeft + inset - bodyLeft, snap, reach)
        val right = bodyRight - snapped(bodyRight - (columnRight - inset), snap, reach)
        if (right - left <= 0f) return null
        val leftGap = left - bodyLeft
        val rightGap = bodyRight - right
        val leftShare = if (reach > 0f) minOf(1f, leftGap / reach) else 0f
        val rightShare = if (reach > 0f) minOf(1f, rightGap / reach) else 0f
        return HourBlockEdges(
            tabLeft = left,
            tabRight = right,
            tabRadius = minOf(tabRadius, (right - left) / 2f),
            leftCorner = bodyRadius * leftShare,
            leftFillet = fillet * leftShare,
            rightCorner = bodyRadius * rightShare,
            rightFillet = fillet * rightShare,
        )
    }

    /** Зазор от края панели до края вкладки после «прилипания»; `gap` зазор с обычным отступом от колонки. */
    private fun snapped(gap: Float, snap: Float, reach: Float): Float = when {
        gap <= snap -> 0f
        gap >= reach -> gap
        else -> (gap - snap) * reach / (reach - snap)
    }
}
