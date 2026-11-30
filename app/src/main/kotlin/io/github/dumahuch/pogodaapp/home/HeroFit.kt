package io.github.dumahuch.pogodaapp.home

/**
 * Как поделить свободное место «Главной» между предупреждениями и размером верхнего блока (значок и температура).
 * Решение Димы 30.10 и 04.11: предупреждения занимают место от строк под температурой до ленты «По часам», самые
 * серьёзные сверху; видны до [MAX_SHOWN] плашек, остальные уходят под строку «Ещё N». Размер блока сначала считается без
 * предупреждений: рост берёт часть свободного места ([GROW_SHARE]) и не больше чем до [MAX_SCALE] (с step-42 это 1,3, а
 * на узком экране или при крупном шрифте ещё меньше: предел по ширине приходит в [plan] как `maxScale`). Плашки не
 * уменьшают блок, а сдвигают его вверх (решение Димы 07.11 вечером); блок отдаёт место, только когда плашки не помещаются
 * даже после сдвига до верхнего края: тогда он растёт меньше или сжимается столько, сколько нужно (нижний предел
 * только технический, [MIN_SCALE]). Остаток места после роста без предупреждений делится 40 : 60 над блоком и под ним
 * (step-42). С предупреждениями (0.8.128, решение Димы 30.11, вариант Б макета) он делится на три равных промежутка:
 * над блоком, между блоком и плашками, под плашками; плашки не прилипают ни к блоку, ни к ленте «По часам», а с каждой
 * новой плашкой промежутки уменьшаются поровну.
 *
 * Все величины в пикселях. [free] это свободная высота при прежнем размере блока и без предупреждений, вместе с двумя
 * наименьшими промежутками [edge] сверху и снизу. Масштаб касается только строки цифр ([plan], `heroBase`): место
 * над цифрами фиксированное и не растёт.
 *
 * Раскрытое предупреждение и раскрытый целиком список (0.8.109) входят в план своей настоящей высотой ([plan], `open`,
 * `all`, `expanded`; решение Димы 26.11): сначала блок сжимается до [MIN_SCALE], и только то, что не поместилось и
 * после этого, уходит вниз под ленту, а страница прокручивается.
 */
internal object HeroFit {

    /** Доля свободного места (без предупреждений), которую забирает рост блока. */
    const val GROW_SHARE = 0.6f

    /** Наибольший размер блока относительно прежнего. */
    const val MAX_SCALE = 1.3f

    /** Доля остатка места над блоком: блок чуть выше оптического центра (40 : 60, step-42). */
    const val TOP_SHARE = 0.4f

    /** Наименьший размер блока относительно прежнего: технический предел, чтобы значок и цифры не пропали совсем. */
    const val MIN_SCALE = 0.5f

    /** Сколько плашек предупреждений видно на «Главной», остальные под строкой «Ещё N». */
    const val MAX_SHOWN = 3

    /** Высоты частей списка предупреждений. [lead] промежуток над списком, [gap] между строками. */
    class Rows(val row: Float, val more: Float, val gap: Float, val lead: Float) {
        /** Высота списка из [shown] строк и, если [more], строки «Ещё N». */
        fun height(shown: Int, more: Boolean): Float {
            if (shown <= 0 && !more) return 0f
            val rows = shown * row + (shown - 1).coerceAtLeast(0) * gap
            return lead + rows + if (more) gap + this.more else 0f
        }
    }

    /**
     * [shown] сколько предупреждений видно, [more] нужна ли строка «Ещё N» (N = всего − [shown]), [scale] размер блока,
     * [alerts] высота списка, [top] промежуток над блоком, [mid] промежуток между блоком и списком (сверх отступа [Rows.lead]
     * внутри списка; 0 без предупреждений). Под списком остаётся всё остальное свободное место.
     */
    data class Plan(
        val shown: Int,
        val more: Boolean,
        val scale: Float,
        val alerts: Float,
        val top: Float,
        val mid: Float = 0f,
    )

    /**
     * [heroBase] высота той части блока, которая растёт с масштабом (строка цифр при обычном размере), [maxScale]
     * наибольший масштаб (не больше [MAX_SCALE]: узкий экран и крупный шрифт ограничивают его по ширине).
     */
    fun plan(
        free: Float,
        count: Int,
        rows: Rows,
        edge: Float,
        heroBase: Float,
        maxScale: Float = MAX_SCALE,
        open: Float = 0f,
        all: Boolean = false,
        expanded: Int = -1,
    ): Plan {
        val room = free - 2 * edge
        // Сколько блок может отдать, сжимаясь до MIN_SCALE: плашки помещаются, если хватает места вместе с этим запасом.
        val shrinkable = if (heroBase <= 0f) 0f else (1f - MIN_SCALE) * heroBase
        // Сколько строк видно в свёрнутом списке, считается без раскрытия: иначе строки пропадали бы при нажатии.
        val (shown, more) = fit(count, rows, room + shrinkable)
        val alerts = listHeight(count, shown, more, rows, all || expanded >= shown) + open.coerceAtLeast(0f)
        val spare = room - alerts
        // Рост, который блок взял бы без предупреждений; плашки его не отнимают, пока всё помещается.
        val wantedGrowth = (room * GROW_SHARE).coerceAtMost((maxScale.coerceAtMost(MAX_SCALE) - 1f) * heroBase).coerceAtLeast(0f)
        val growth = when {
            heroBase <= 0f -> 0f
            spare >= 0f -> wantedGrowth.coerceAtMost(spare)
            else -> spare.coerceAtLeast(-shrinkable)
        }
        // Без предупреждений остаток после роста делится 40 : 60 над блоком и под ним. С предупреждениями он делится на три
        // равных промежутка: над блоком, между блоком и плашками (с отступом списка [Rows.lead]), под плашками (с
        // наименьшим промежутком [edge]). Считается по свёрнутому списку: раскрытие плашки в долю не входит, оно сначала
        // съедает место под плашками, потом между блоком и плашками, потом над блоком (решение 26.11).
        val collapsed = rows.height(shown, more)
        val rest = free - collapsed - growth
        val wantedTop: Float
        val wantedMid: Float
        if (collapsed <= 0f) {
            wantedTop = rest * TOP_SHARE
            wantedMid = 0f
        } else {
            val gap = (rest + rows.lead) / 3f
            wantedTop = gap
            wantedMid = (gap - rows.lead).coerceAtLeast(0f)
        }
        val available = free - alerts - growth - edge
        val mid = (available - wantedTop).coerceIn(0f, wantedMid)
        val top = (available - mid).coerceAtMost(wantedTop).coerceAtLeast(edge)
        val scale = if (heroBase <= 0f) 1f else 1f + growth / heroBase
        return Plan(shown, more, scale, alerts, top, mid)
    }

    /**
     * Высота списка: свёрнутого ([shown] строк и «Ещё N») или раскрытого целиком ([everything]: все строки и «Свернуть»,
     * если строк больше, чем видно в свёрнутом). Так же решает [io.github.dumahuch.pogodaapp.ui.home.AlertsList].
     */
    private fun listHeight(count: Int, shown: Int, more: Boolean, rows: Rows, everything: Boolean): Float =
        if (everything && count > 0) rows.height(count, more = count > shown) else rows.height(shown, more)

    /**
     * Не больше [MAX_SHOWN] предупреждений; если вместе со строкой «Ещё N» не влезают, меньше, но не меньше одного.
     * [room] включает всё, что можно получить, сжав блок до [MIN_SCALE].
     */
    private fun fit(count: Int, rows: Rows, room: Float): Pair<Int, Boolean> {
        if (count <= 0) return 0 to false
        var shown = minOf(count, MAX_SHOWN)
        while (shown > 1 && rows.height(shown, more = count > shown) > room) shown--
        return shown to (count > shown)
    }
}
