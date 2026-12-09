package io.github.dumahuch.pogodaapp.sky

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Неподвижные капли мокрого стекла: карта толщины воды [water] на сетке [cols] × [rows] ([texelsPerDp] клеток на dp,
 * 255 это [WetGlassMap.MAX_HEIGHT_DP]) и ключи жизни капель [keys] на сетке [keyCols] × [keyRows] вдвое реже
 * (0 нет капли, [WetGlassMap.PERSISTENT_KEY] капля не исчезает). Видеокарта по ключу решает, когда капля появляется
 * и когда высыхает, по толщине считает наклон поверхности, а по нему преломление неба. [order] на той же сетке, что
 * ключи: в какой момент намокания (1…255 из 255) капля появляется, чтобы стекло мокло по одной капле, а не сразу.
 */
internal class WetMap(
    val cols: Int,
    val rows: Int,
    val texelsPerDp: Double,
    val water: ByteArray,
    val keyCols: Int,
    val keyRows: Int,
    val keys: ByteArray,
    val order: ByteArray,
    val drops: Int,
) {
    /** Сколько воды в точке ([xDp], [yDp]): 0 сухо, 1 самая толстая вода; вне стекла 0. */
    fun wetAt(xDp: Double, yDp: Double): Double {
        val c = floor(xDp * texelsPerDp).toInt()
        val r = floor(yDp * texelsPerDp).toInt()
        if (c !in 0 until cols || r !in 0 until rows) return 0.0
        return (water[r * cols + c].toInt() and 0xFF) / 255.0
    }
}

/**
 * Капли по снимкам и видео мокрых окон, которые прислал Дима 01.12.2026: тысячи мелких и редкие крупные (размеры по
 * степенному закону), мелкие круглые, крупные неровные и тяжелее снизу, у части хвост вверх (капля уже сползала), около
 * трети лежит цепочками вдоль старых извилистых путей. Часть капель слита по две-три (коснувшиеся капли стягиваются в
 * одну с перемычкой), чем сильнее дождь, тем таких больше; остальные не касаются друг друга.
 */
internal object WetGlassMap {
    const val TEXELS_PER_DP = 2.5
    const val MAX_HEIGHT_DP = 2.0
    const val PERSISTENT_KEY = 255
    const val KEY_STEP = 2

    private const val MIN_RADIUS_DP = 0.45
    private const val POWER = 2.3
    private const val MAX_DROPS = 30_000
    private const val MAX_ATTEMPTS = 120_000
    private const val GAP_DP = 0.5
    private const val CHAIN_SHARE = 0.3
    private const val CHAIN_SPACING_DP = 45.0
    private const val CHAIN_JITTER_DP = 1.5
    private const val ROUND_BELOW_DP = 1.2
    private const val TAIL_FROM_DP = 1.6
    private const val TAIL_SHARE = 0.25
    private const val PERSISTENT_FROM_DP = 2.6
    private const val HEIGHT_SHARE = 0.55
    private const val MERGE_MIN_RADIUS_DP = 0.7
    private const val MERGE_FROM = 0.15
    private const val MERGE_GAIN = 0.2
    private const val MERGE_THREE_SHARE = 0.3
    private const val MERGE_SMALLEST = 0.35
    private const val MERGE_OVERLAP_MIN = 0.7
    private const val MERGE_SOFT = 0.7
    private const val MERGE_AREA_SHARE = 0.85

    /** Доля стекла под водой при силе дождя [strength] (0…1): моросью 12 %, ливнем 30 % (при сильном ветре, см. [scatter]). */
    fun coverage(strength: Double): Double = 0.12 + 0.18 * strength.coerceIn(0.0, 1.0)

    /**
     * Какая доля россыпи капель долетает до стекла при ветре [windKmh]: дождь за карточками падает почти отвесно и в стекло
     * лицом не бьёт, в штиль капель 15 % от полной россыпи, к 45 км/ч полная (Дима 02.12.2026: «капли будто попадают
     * перпендикулярно, их слишком много»). Вода сверху (удары о кромку) от этого не зависит.
     */
    fun scatter(windKmh: Double): Double = SCATTER_CALM + (1 - SCATTER_CALM) * smooth(SCATTER_FROM_KMH, SCATTER_FULL_KMH, windKmh)

    private const val SCATTER_CALM = 0.15
    private const val SCATTER_FROM_KMH = 10.0
    private const val SCATTER_FULL_KMH = 45.0

    /** Самая крупная капля мороси на стекле, dp (у дождя от 2,2). */
    const val DRIZZLE_MAX_RADIUS_DP = 1.2

    /** Самая крупная неподвижная капля, dp: в морось мельче. */
    fun maxRadius(strength: Double): Double = 2.2 + 2.3 * strength.coerceIn(0.0, 1.0)

    /** Высота капли радиуса [radiusDp] в середине, dp: мелкие почти полусферы, крупные растекаются. */
    fun height(radiusDp: Double): Double = min(MAX_HEIGHT_DP, HEIGHT_SHARE * radiusDp)

    /** Доля капель, которые слиты с соседями, при силе дождя [strength] (0…1). */
    fun mergeShare(strength: Double): Double = MERGE_FROM + MERGE_GAIN * strength.coerceIn(0.0, 1.0)

    /** Радиус по степенному закону между [MIN_RADIUS_DP] и [top] для равномерного [u] (0…1). */
    fun radius(u: Double, top: Double): Double {
        val e = 1 - POWER
        val a = MIN_RADIUS_DP.pow(e)
        val b = top.pow(e)
        return (a + u * (b - a)).pow(1 / e)
    }

    /**
     * [drizzle]: морось, капли 0,2–0,5 мм (AMS Glossary): на стекле мелкий бисер не крупнее [DRIZZLE_MAX_RADIUS_DP], без слитых капель.
     */
    fun generate(widthDp: Double, heightDp: Double, strength: Double, seed: Long = 5, share: Double = 1.0, drizzle: Boolean = false): WetMap {
        val cols = max(1, ceil(widthDp * TEXELS_PER_DP).toInt())
        val rows = max(1, ceil(heightDp * TEXELS_PER_DP).toInt())
        val keyCols = (cols + KEY_STEP - 1) / KEY_STEP
        val keyRows = (rows + KEY_STEP - 1) / KEY_STEP
        val canvas = Canvas(cols, rows, ByteArray(cols * rows), keyCols, keyRows, ByteArray(keyCols * keyRows), ByteArray(keyCols * keyRows))
        val random = Random(seed)
        val chains = List(max(2, (widthDp / CHAIN_SPACING_DP).toInt())) { Chain(random, widthDp) }
        val top = if (drizzle) DRIZZLE_MAX_RADIUS_DP else maxRadius(strength)
        val goal = coverage(strength) * share.coerceIn(0.0, 1.0) * widthDp * heightDp
        var area = 0.0
        var drops = 0
        var attempts = 0
        while (area < goal && drops < MAX_DROPS && attempts < MAX_ATTEMPTS) {
            attempts++
            val r = radius(random.nextDouble(), top)
            val y = random.nextDouble() * heightDp
            val x = if (random.nextDouble() < CHAIN_SHARE) {
                chains[random.nextInt(chains.size)].x(y) + (random.nextDouble() * 2 - 1) * CHAIN_JITTER_DP
            } else {
                random.nextDouble() * widthDp
            }
            val merged = !drizzle && r >= MERGE_MIN_RADIUS_DP && random.nextDouble() < mergeShare(strength)
            val drop = Drop(x, y, r, random, if (merged) lobesFor(r, random) else emptyList())
            if (!canvas.free(drop)) continue
            canvas.paint(drop)
            area += PI * (r * r + drop.lobes.sumOf { it.r * it.r } * MERGE_AREA_SHARE)
            drops++
        }
        return WetMap(cols, rows, TEXELS_PER_DP, canvas.water, keyCols, keyRows, canvas.keys, canvas.order, drops)
    }

    /** Соседи слитой капли: одна или две меньшие, наполовину перекрытые с большой. */
    private fun lobesFor(r: Double, random: Random): List<Lobe> {
        val count = if (random.nextDouble() < MERGE_THREE_SHARE) 2 else 1
        return List(count) {
            val small = max(MIN_RADIUS_DP, r * (MERGE_SMALLEST + (1 - MERGE_SMALLEST) * random.nextDouble()))
            val angle = random.nextDouble() * 2 * PI
            val away = (r + small) * (MERGE_OVERLAP_MIN + (1 - MERGE_OVERLAP_MIN) * random.nextDouble())
            Lobe(cos(angle) * away, sin(angle) * away, small)
        }
    }

    /** Капля, слившаяся с главной: центр на ([dx], [dy]) dp от неё, радиус [r]. */
    private class Lobe(val dx: Double, val dy: Double, val r: Double)

    /** Мягкий минимум: у двух близких краёв выходит перемычка, а не излом. */
    private fun softMin(a: Double, b: Double): Double {
        val h = max(MERGE_SOFT - abs(a - b), 0.0) / MERGE_SOFT
        return min(a, b) - h * h * MERGE_SOFT * 0.25
    }

    /** Извилистый старый путь сверху вниз: вдоль него лежат цепочки мелких капель. */
    private class Chain(random: Random, widthDp: Double) {
        private val x0 = random.nextDouble() * widthDp
        private val amp = 2 + 5 * random.nextDouble()
        private val wave = 40 + 80 * random.nextDouble()
        private val phase = random.nextDouble() * 2 * PI
        private val amp2 = 1 + 2 * random.nextDouble()
        private val wave2 = 12 + 18 * random.nextDouble()

        fun x(y: Double): Double = x0 + amp * sin(y / wave + phase) + amp2 * sin(y / wave2)
    }

    /** Одна капля: центр и радиус в dp, неровность края, «яйцо» (тяжёлый низ), хвост вверх, ключ жизни. */
    private class Drop(val x: Double, val y: Double, val r: Double, random: Random, val lobes: List<Lobe> = emptyList()) {
        val round = r < ROUND_BELOW_DP
        val a2 = if (round) 0.0 else 0.04 + 0.1 * random.nextDouble()
        val a3 = if (round) 0.0 else 0.03 + 0.08 * random.nextDouble()
        val p2 = random.nextDouble() * 2 * PI
        val p3 = random.nextDouble() * 2 * PI
        val egg = if (round) 0.0 else 0.04 + 0.1 * random.nextDouble()
        val tail = r >= TAIL_FROM_DP && random.nextDouble() < TAIL_SHARE
        val h = height(r) / MAX_HEIGHT_DP
        val key = if (r >= PERSISTENT_FROM_DP) PERSISTENT_KEY else 1 + random.nextInt(PERSISTENT_KEY - 1)
        val order = 1 + random.nextInt(PERSISTENT_KEY)

        /** Расстояние до края капли радиуса [radius] с центром в начале координат: меньше 1 внутри. */
        private fun reach(dx: Double, dy: Double, radius: Double): Double {
            val theta = atan2(dy, dx)
            val edge = radius * (1 + a2 * cos(2 * theta + p2) + a3 * cos(3 * theta + p3)) * (if (dy > 0) 1 + egg else 1 - egg)
            return hypot(dx, dy) / edge
        }

        /** Высота воды (доля от наибольшей) в точке на ([dx], [dy]) dp от центра, 0 вне капли. */
        fun at(dx: Double, dy: Double): Double {
            var d = reach(dx, dy, r)
            for (lobe in lobes) d = softMin(d, reach(dx - lobe.dx, dy - lobe.dy, lobe.r))
            var out = if (d < 1) h * sqrt(1 - d * d) else 0.0
            if (tail && dy < 0) {
                val tx = dx / (r * TAIL_WIDTH)
                val ty = (dy + r * TAIL_LIFT) / (r * TAIL_LENGTH)
                val t = tx * tx + ty * ty
                if (t < 1) out = max(out, h * TAIL_HEIGHT * sqrt(1 - t))
            }
            return out
        }

        private val wobble = 1 + a2 + a3

        /** Сколько места капля занимает вверх (хвост, слитые соседи), dp. */
        val up: Double = max(
            if (tail) r * (TAIL_LIFT + TAIL_LENGTH) else r * wobble,
            lobes.maxOfOrNull { it.r * wobble - it.dy } ?: 0.0,
        )

        /** Сколько места капля занимает в стороны и вниз, dp. */
        val side: Double = max(r * wobble, lobes.maxOfOrNull { hypot(it.dx, it.dy) + it.r * wobble } ?: 0.0) * (1 + egg)
    }

    private const val TAIL_WIDTH = 0.42
    private const val TAIL_LIFT = 0.95
    private const val TAIL_LENGTH = 0.95
    private const val TAIL_HEIGHT = 0.55

    private class Canvas(
        val cols: Int,
        val rows: Int,
        val water: ByteArray,
        val keyCols: Int,
        val keyRows: Int,
        val keys: ByteArray,
        val order: ByteArray,
    ) {

        /** Капля [drop] не касается уже нарисованных (с зазором [GAP_DP]): проверяются середина и края. */
        fun free(drop: Drop): Boolean {
            val reach = drop.side + GAP_DP
            if (wet(drop.x, drop.y)) return false
            for (lobe in drop.lobes) if (wet(drop.x + lobe.dx, drop.y + lobe.dy)) return false
            if (drop.lobes.isNotEmpty()) {
                for (i in 0 until PROBES) {
                    val a = 2 * PI * i / PROBES
                    if (wet(drop.x + cos(a) * reach * INNER_PROBE, drop.y + sin(a) * reach * INNER_PROBE)) return false
                }
            }
            for (i in 0 until PROBES) {
                val a = 2 * PI * i / PROBES
                val dy = sin(a) * (if (sin(a) < 0) drop.up + GAP_DP else reach)
                if (wet(drop.x + cos(a) * reach, drop.y + dy)) return false
            }
            return true
        }

        private fun wet(xDp: Double, yDp: Double): Boolean {
            val c = floor(xDp * TEXELS_PER_DP).toInt()
            val r = floor(yDp * TEXELS_PER_DP).toInt()
            if (c !in 0 until cols || r !in 0 until rows) return false
            return water[r * cols + c].toInt() != 0
        }

        fun paint(drop: Drop) {
            val t = TEXELS_PER_DP
            val c0 = max(0, floor((drop.x - drop.side) * t).toInt())
            val c1 = min(cols - 1, ceil((drop.x + drop.side) * t).toInt())
            val r0 = max(0, floor((drop.y - drop.up) * t).toInt())
            val r1 = min(rows - 1, ceil((drop.y + drop.side) * t).toInt())
            for (row in r0..r1) for (col in c0..c1) {
                val h = drop.at((col + 0.5) / t - drop.x, (row + 0.5) / t - drop.y)
                if (h <= 0) continue
                val v = min(MAX_BYTE, max(1, Math.round(h * MAX_BYTE).toInt()))
                val i = row * cols + col
                if (v > (water[i].toInt() and MAX_BYTE)) water[i] = v.toByte()
                // Ключ на редкой сетке: клетка, куда попала вода капли, живёт вместе с ней.
                val k = (row / KEY_STEP) * keyCols + col / KEY_STEP
                if (keys[k].toInt() == 0) {
                    keys[k] = drop.key.toByte()
                    order[k] = drop.order.toByte()
                }
            }
        }
    }

    private const val PROBES = 8
    private const val INNER_PROBE = 0.55
    private const val MAX_BYTE = 255
}
