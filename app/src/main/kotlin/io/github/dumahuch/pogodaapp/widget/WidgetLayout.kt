package io.github.dumahuch.pogodaapp.widget

import io.github.dumahuch.pogodaapp.weather.ForecastAge
import kotlin.math.floor

/**
 * Раскладка единого растягиваемого виджета (0.8.8; решение Димы 12.11.2026: один виджет, чем больше размер, тем больше
 * сведений). Раскладку выбирает размер в клетках рабочего стола ([WidgetLayouts.pick]). [cols] и [rows] номинальный размер
 * в клетках, по нему считается размер рисунка в «единицах макета» ([designWidth], [designHeight]): рисунок макета Димы
 * (клетка 230, зазор 16), всё рисуется в этих единицах и масштабируется под настоящий размер.
 */
enum class WidgetLayout(val cols: Int, val rows: Int) {
    /** 1×1: крупная температура по центру (значок над ней), максимум и минимум. */
    Tiny(1, 1),

    /** 2×1: город, температура, максимум и минимум столбиком. */
    Narrow(2, 1),

    /** 1×2: узкий и высокий: столбик из предупреждения, значка, температуры, максимума и минимума, осадков, восхода или заката. */
    Tall(1, 2),

    /** 4×1: слева город и температура, справа сведения. */
    Strip(4, 1),

    /** 2×2: город, температура, состояние, фраза про осадки, максимум и минимум (в «Подробно» ещё ощущается и ветер). */
    Square(2, 2),

    /** 4×2: слева текущая погода, справа три дня. */
    Wide(4, 2),

    /** 4×4: всё сразу: шапка, температура, ветер, влажность, осадки и пять дней. */
    Large(4, 4);

    /** Малые раскладки (1×1, 2×1, 1×2, 2×2) рисуются в настоящих dp виджета ([SmallWidgetPage]), большие в единицах макета. */
    val small: Boolean get() = cols <= 2 && rows <= 2

    val designWidth: Float get() = WidgetLayouts.CELL * cols - WidgetLayouts.GAP
    val designHeight: Float get() = WidgetLayouts.CELL * rows - WidgetLayouts.GAP
}

object WidgetLayouts {
    /** Место под пометку «данные N ч назад» внизу (единицы макета): содержимое страницы поднимается на столько. */
    const val AGE_LABEL_BAND = 32f

    /**
     * Сколько полных часов данным, если внизу виджета нужна пометка «данные N ч назад» (решение Димы 18.11.2026: внизу по
     * центру), иначе null. Пометка только в 2×2, 4×2 и 4×4 и только когда данным больше часа: в узких раскладках ей нет места.
     */
    fun ageLabelHours(layout: WidgetLayout, model: WidgetModel): Int? {
        if (layout != WidgetLayout.Square && layout != WidgetLayout.Wide && layout != WidgetLayout.Large) return null
        if (model.dataAge <= ForecastAge.FRESH_LIMIT) return null
        return model.dataAge.toHours().toInt().coerceAtLeast(1)
    }

    /** Клетка и зазор в единицах макета. */
    const val CELL = 230f
    const val GAP = 16f

    /** Ширина виджета в dp при n клетках: 70·n − 30 (правило Android для рабочего стола); высота у Pixel другая, см. [rowCells]. */
    private const val CELL_DP = 70.0
    private const val OFFSET_DP = 30.0

    /** Допуск: лаунчеры округляют размеры по-своему, 0,3 клетки не меняют число клеток. */
    private const val TOLERANCE = 0.3

    /** Сколько клеток занимает ширина [sizeDp] (не меньше одной). */
    fun cells(sizeDp: Int): Int = floor((sizeDp + OFFSET_DP) / CELL_DP + TOLERANCE).toInt().coerceAtLeast(1)

    /**
     * Клетка рабочего стола Pixel выше, чем шире: по снимку Димы (14.11) клетка 1×1 лежит около 62×94 dp, две клетки в высоту
     * около 196. По правилу 70·n − 30 такая клетка считалась бы двумя в высоту (одна клетка попадала в 1×2 вместо 1×1). Высота
     * в клетках: шаг [ROW_STEP_DP] с запасом [ROW_GAP_DP] на зазор, допуск [ROW_TOLERANCE].
     */
    fun rowCells(heightDp: Int): Int = floor((heightDp + ROW_GAP_DP) / ROW_STEP_DP + ROW_TOLERANCE).toInt().coerceAtLeast(1)

    private const val ROW_STEP_DP = 102.0
    private const val ROW_GAP_DP = 8.0
    private const val ROW_TOLERANCE = 0.25

    /**
     * Раскладка по размеру в dp. Узкий виджет (одна клетка в ширину): [WidgetLayout.Tiny] при одной клетке в высоту, иначе
     * [WidgetLayout.Tall]; одна клетка в высоту:
     * до трёх клеток в ширину [WidgetLayout.Narrow], от четырёх [WidgetLayout.Strip]; от двух клеток в высоту: до трёх
     * в ширину [WidgetLayout.Square], от четырёх в ширину и до трёх в высоту [WidgetLayout.Wide], иначе [WidgetLayout.Large].
     */
    fun pick(widthDp: Int, heightDp: Int): WidgetLayout {
        val cols = cells(widthDp)
        val rows = rowCells(heightDp)
        return when {
            cols <= 1 -> if (rows <= 1) WidgetLayout.Tiny else WidgetLayout.Tall
            rows <= 1 -> if (cols <= 3) WidgetLayout.Narrow else WidgetLayout.Strip
            cols <= 3 -> WidgetLayout.Square
            rows <= 3 -> WidgetLayout.Wide
            else -> WidgetLayout.Large
        }
    }

    /** Виджет на внешнем экране раскладушки почти квадратный: ниже этого отношения ширины к высоте «Wide» (4×2) заменяется на «Large». */
    private const val COVER_SQUARE_BELOW = 1.5f

    /**
     * Раскладка виджета на внешнем экране раскладушки (шаг 250). Окно там около 352×339 dp: по клеткам рабочего стола это «Wide»,
     * но он рассчитан на вдвое более широкую картинку, поэтому для почти квадратного окна берётся «Large», чьё полотно тоже квадратное.
     * Остальные размеры решает обычное правило [pick].
     */
    fun pickForCover(widthDp: Int, heightDp: Int): WidgetLayout {
        val layout = pick(widthDp, heightDp)
        val squarish = widthDp.toFloat() / heightDp.coerceAtLeast(1) < COVER_SQUARE_BELOW
        return if (layout == WidgetLayout.Wide && squarish) WidgetLayout.Large else layout
    }
}
