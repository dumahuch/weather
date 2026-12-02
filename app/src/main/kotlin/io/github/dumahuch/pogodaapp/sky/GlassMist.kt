package io.github.dumahuch.pogodaapp.sky

import java.util.Random
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Запотевшее стекло под пальцем (решение Димы 02.12.2026 по его снимкам запотевших окон; палец стирает дочиста).
 * Стекло делится на клетки [cell] dp. След пальца чистый, с узким неровным краем; по краю следа валик крупных капель:
 * вода, сдвинутая пальцем ([rim]). Стёртое запотевает заново в два этапа, как настоящее стекло: сначала редкие капли
 * ([beads]), потом сплошная матовость ([film]). Из нижнего края следа через 1–3 с иногда срывается капля и стекает,
 * оставляя чистую дорожку, которая тоже запотевает заново; в густом тумане капли изредка срываются и сами ([startRun]).
 * Дождевые капли, стекающие по тому же стеклу, чистят такие же дорожки ([trail]).
 * Всё в dp и секундах. Рисует [io.github.dumahuch.pogodaapp.ui.components.glassFog].
 */
internal class MistWipe(val widthDp: Double, val heightDp: Double, seed: Long = 1) {
    /** Сторона клетки: не меньше [MIN_CELL_DP], у большой карточки крупнее, чтобы клеток было не больше [MAX_CELLS]. */
    val cell: Double = max(MIN_CELL_DP, sqrt(widthDp * heightDp / MAX_CELLS))
    val cols: Int = max(1, ceil(widthDp / cell).toInt())
    val rows: Int = max(1, ceil(heightDp / cell).toInt())

    /** Насколько клетка стёрта (1 дочиста), сколько секунд назад, вода валика у края следа, своя неровность клетки (−1…1). */
    private val clear = FloatArray(cols * rows)
    private val age = FloatArray(cols * rows)
    private val rimWater = FloatArray(cols * rows)
    private val grain = FloatArray(cols * rows) { noiseAt(it) }

    private val random = Random(seed)
    private val waiting = HashMap<Int, Pending>()
    private val running = ArrayList<Drip>()

    /**
     * Нынешний след из быстрых ([press]). Жребий свой, с перемешанным зерном: у `Random` с малым зерном (у карточек 1, 2, 3…)
     * первое число всегда больше 0,2, и первый след на карточке никогда не был бы быстрым.
     */
    private var fast = false
    private val strokes = Random(seed * SEED_MIX)

    /** Стекающие сейчас капли. */
    val drips: List<Drip> get() = running

    /** Есть ли что возвращать или двигать. */
    var active = false
        private set

    /** Сколько матовости в клетке [index]: 1 нетронута, 0 стёрта дочиста. */
    fun film(index: Int): Float = 1f - cleanNow(index)

    /** Редкие капли, которыми стёртое место запотевает раньше матовости (0…1). */
    fun beads(index: Int): Float {
        val c = clear[index]
        if (c <= 0f) return 0f
        return c * smooth(BEADS_FROM, BEADS_TO, age[index] + grain[index] * BEADS_SPREAD_SECONDS).toFloat()
    }

    /** Вода, сдвинутая пальцем к краю следа (0…1): там крупные капли. */
    fun rim(index: Int): Float = rimWater[index]

    private fun shifted(index: Int): Double = age[index] + grain[index] * SPREAD_SECONDS

    private fun cleanNow(index: Int): Float {
        val c = clear[index]
        if (c <= 0f) return 0f
        return c * (1f - smooth(FILM_FROM, FILM_TO, shifted(index)).toFloat())
    }

    /**
     * Палец коснулся стекла: начинается новый след. Примерно каждый пятый след ([FAST_SHARE]) даёт подтёки быстрее и чаще
     * обычного (Дима 02.12.2026: «иногда, не всегда»). Без касания (старые вызовы и тесты) все следы обычные.
     */
    fun press() {
        fast = strokes.nextDouble() < FAST_SHARE
    }

    /** Палец прошёл от ([x1], [y1]) до ([x2], [y2]): след стёрт дочиста, вода уходит в валик по краю. */
    fun wipe(x1: Double, y1: Double, x2: Double, y2: Double) {
        val reach = BRUSH_DP + RIM_DP + JAG_DP
        if (max(x1, x2) < -reach || min(x1, x2) > widthDp + reach || max(y1, y2) < -reach || min(y1, y2) > heightDp + reach) return
        sweep(x1, y1, x2, y2, BRUSH_DP, EDGE_DP, withRim = true)
        note(x1, y1)
        note(x2, y2)
    }

    /**
     * Дождевая капля проползла по стеклу от ([x1], [y1]) до ([x2], [y2]) (полуширина её мокрого следа [half] dp): за ней
     * чистая дорожка, как от стекающей капли тумана; воды в валик она не сдвигает. `true`, если что-то стёрлось.
     */
    fun trail(x1: Double, y1: Double, x2: Double, y2: Double, half: Double): Boolean {
        val width = max(half * RAIN_TRAIL_SHARE, RAIN_TRAIL_MIN_DP)
        val reach = width + cell * 0.5 + JAG_DP
        if (max(x1, x2) < -reach || min(x1, x2) > widthDp + reach || max(y1, y2) < -reach || min(y1, y2) > heightDp + reach) return false
        return sweep(x1, y1, x2, y2, width, cell * 0.5, withRim = false)
    }

    /**
     * Стирает клетки вдоль отрезка: чисто ближе [half] dp, мягкий край шириной 2 × [edge]. С [withRim] у края следа
     * собирается валик воды.
     */
    private fun sweep(x1: Double, y1: Double, x2: Double, y2: Double, half: Double, edge: Double, withRim: Boolean): Boolean {
        var changed = false
        val reach = half + edge + JAG_DP + (if (withRim) RIM_DP else 0.0)
        val left = ((min(x1, x2) - reach) / cell).toInt().coerceIn(0, cols - 1)
        val right = ((max(x1, x2) + reach) / cell).toInt().coerceIn(0, cols - 1)
        val top = ((min(y1, y2) - reach) / cell).toInt().coerceIn(0, rows - 1)
        val bottom = ((max(y1, y2) + reach) / cell).toInt().coerceIn(0, rows - 1)
        for (row in top..bottom) {
            for (col in left..right) {
                val i = row * cols + col
                val d = distanceToSegment((col + 0.5) * cell, (row + 0.5) * cell, x1, y1, x2, y2) + grain[i] * JAG_DP
                if (d >= reach) continue
                val value = (1 - smooth(half - edge, half + edge, d)).toFloat()
                if (value > cleanNow(i) + CHANGE) {
                    clear[i] = value
                    age[i] = 0f
                    rimWater[i] *= 1f - value
                    active = true
                    changed = true
                }
                if (withRim && value < HALF) {
                    val bump = rimBump(d - (half - edge), RIM_DP + 2 * edge) * (1f - value)
                    if (bump > rimWater[i]) {
                        rimWater[i] = bump
                        active = true
                    }
                }
            }
        }
        return changed
    }

    /** Холм валика на расстоянии [e] от начала края следа, шириной [width]: 0 на краях, 1 в середине. */
    private fun rimBump(e: Double, width: Double): Float = if (e <= 0 || e >= width) 0f else sin(PI * e / width).toFloat()

    /** Запоминает самую нижнюю точку следа в полосе шириной [BUCKET_DP]: отсюда может сорваться капля. */
    private fun note(x: Double, y: Double) {
        if (x < 0 || x > widthDp || y < -BRUSH_DP || y > heightDp) return
        val bucket = floor(x / BUCKET_DP).toInt()
        val low = min(y + BRUSH_DP, heightDp - DRIP_RADIUS_MIN)
        val spot = waiting.getOrPut(bucket) {
            if (fast) Pending(low, x, between(FAST_DELAY_MIN, FAST_DELAY_MAX), FAST_CHANCE) else Pending(low, x, between(DRIP_DELAY_MIN, DRIP_DELAY_MAX), DRIP_CHANCE)
        }
        if (low > spot.y) {
            spot.y = low
            spot.x = x
        }
        spot.quiet = 0.0
        active = true
    }

    /**
     * Время идёт на [dt] секунд при густоте тумана [level] (0…1); [animate] выключено системой: капли не срываются.
     * `true`, если ещё есть что возвращать или двигать. Большие перерывы режутся.
     */
    fun step(dt: Double, level: Double, animate: Boolean): Boolean {
        val d = dt.coerceIn(0.0, MAX_DT)
        val df = d.toFloat()
        var any = false
        for (i in clear.indices) {
            if (clear[i] > 0f) {
                age[i] += df
                if (shifted(i) >= FILM_TO) clear[i] = 0f else any = true
            }
            if (rimWater[i] > 0f) {
                rimWater[i] = max(0f, rimWater[i] - df / RIM_SECONDS)
                if (rimWater[i] > 0f) any = true
            }
        }
        val each = waiting.entries.iterator()
        while (each.hasNext()) {
            val spot = each.next().value
            spot.quiet += d
            if (spot.quiet < spot.delay) continue
            each.remove()
            if (animate && level >= DRIP_LEVEL && random.nextDouble() < spot.chance * level) launch(spot.x, spot.y)
        }
        if (waiting.isNotEmpty()) any = true
        val moving = running.iterator()
        while (moving.hasNext()) {
            val drip = moving.next()
            val fromX = drip.x
            val fromY = drip.y
            drip.advance(d, level)
            if (drip.y > fromY) sweep(fromX, fromY, drip.x, drip.y, drip.radius * TRAIL_SHARE, cell * 0.5, withRim = false)
            if (drip.y >= drip.stopY || drip.y + drip.radius >= heightDp) moving.remove()
        }
        if (running.isNotEmpty()) any = true
        active = any
        return any
    }

    /** Капля срывается сама где-то в верхней половине стекла (густой туман); `false`, если стекающих уже много. */
    fun startRun(): Boolean {
        if (running.size >= MAX_DRIPS || widthDp < 2 * RUN_MARGIN_DP) return false
        launch(between(RUN_MARGIN_DP, widthDp - RUN_MARGIN_DP), heightDp * between(RUN_TOP_MIN, RUN_TOP_MAX))
        active = true
        return true
    }

    private fun launch(x: Double, y: Double) {
        if (running.size >= MAX_DRIPS) return
        val radius = between(DRIP_RADIUS_MIN, DRIP_RADIUS_MAX)
        running.add(Drip(x, y, radius, between(SPEED_MIN, SPEED_MAX), y + between(TRAVEL_MIN, TRAVEL_MAX), random))
    }

    private fun between(a: Double, b: Double): Double = a + (b - a) * random.nextDouble()

    /** Клетки для видеокарты: красный матовость, зелёный редкие капли, синий валик. */
    fun pack(into: IntArray) {
        for (i in 0 until min(into.size, clear.size)) {
            val r = (film(i) * BYTE).roundToInt()
            val g = (beads(i) * BYTE).roundToInt()
            val b = (rimWater[i] * BYTE).roundToInt()
            into[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    /** Капли для видеокарты по четыре числа в пикселях: центр, радиус, вытянутость (пустые места с радиусом 0). */
    fun packDrips(px: Float, into: FloatArray) {
        into.fill(0f)
        for ((n, drip) in running.withIndex()) {
            if (n * 4 + 3 >= into.size) break
            into[n * 4] = (drip.x * px).toFloat()
            into[n * 4 + 1] = (drip.y * px).toFloat()
            into[n * 4 + 2] = (drip.radius * px).toFloat()
            into[n * 4 + 3] = if (drip.resting) STRETCH_REST else STRETCH_MOVING
        }
    }

    private fun distanceToSegment(px: Double, py: Double, x1: Double, y1: Double, x2: Double, y2: Double): Double {
        val dx = x2 - x1
        val dy = y2 - y1
        val length = dx * dx + dy * dy
        val t = if (length == 0.0) 0.0 else ((px - x1) * dx + (py - y1) * dy) / length
        val k = t.coerceIn(0.0, 1.0)
        return hypot(px - (x1 + k * dx), py - (y1 + k * dy))
    }

    /** Одно и то же число для одной клетки при каждом запуске, от −1 до 1: стекло не мерцает при пересоздании. */
    private fun noiseAt(index: Int): Float {
        var h = index * -1640531535
        h = h xor (h ushr 15)
        h *= -2048144789
        h = h xor (h ushr 13)
        return ((h ushr 8) and 0xFFFF) / 32767.5f - 1f
    }

    /** Нижняя точка следа в полосе: где и когда может сорваться капля. */
    private class Pending(var y: Double, var x: Double, val delay: Double, val chance: Double) {
        var quiet = 0.0
    }

    /**
     * Стекающая капля: ползёт рывками (короткий бросок, заминка), чуть виляет, по пути собирает воду и толстеет,
     * останавливается у [stopY] или уходит за нижнюю кромку.
     */
    class Drip internal constructor(x: Double, y: Double, radius: Double, private val speed: Double, val stopY: Double, private val random: Random) {
        var x = x
            private set
        var y = y
            private set
        var radius = radius
            private set
        private var pause = 0.0
        private var runLeft = next(RUN_MIN, RUN_MAX)
        private var drift = next(-DRIFT, DRIFT)

        /** Стоит ли капля сейчас (заминка между бросками). */
        val resting: Boolean get() = pause > 0

        private fun next(a: Double, b: Double): Double = a + (b - a) * random.nextDouble()

        /** Шаг на [dt] секунд при густоте [level]. */
        internal fun advance(dt: Double, level: Double) {
            if (pause > 0) {
                pause -= dt
                return
            }
            val move = min(speed * dt, runLeft)
            y += move
            x += drift * move
            runLeft -= move
            radius = min(DRIP_RADIUS_TOP, radius + GROW * move * level)
            if (runLeft <= 0) {
                pause = next(PAUSE_MIN, PAUSE_MAX)
                runLeft = next(RUN_MIN, RUN_MAX)
                drift = next(-DRIFT, DRIFT)
            }
        }
    }

    companion object {
        /** Клетка не мельче 2 dp: при растяжке со сглаживанием край следа мягкий, без лесенки. */
        private const val MIN_CELL_DP = 2.0
        private const val MAX_CELLS = 40_000.0

        /** Полуширина чистого следа пальца (dp), мягкость края, неровность края и ширина валика. */
        const val BRUSH_DP = 11.0
        private const val EDGE_DP = 1.5
        private const val JAG_DP = 0.6
        private const val RIM_DP = 3.0
        private const val HALF = 0.5f
        private const val CHANGE = 0.01f

        /**
         * Стёртое: первую минуту чисто, потом редкие капли проступают крошечными и растут до 240-й секунды, матовость возвращается
         * со 150-й по 420-ю (клетки ±20 и ±40 с). Настоящий след пальца на запотевшем стекле держится минуты. Было: чисто 8 с
         * (до 0.8.145), и капли проступали сразу после пальца (Дима 02.12.2026, второе видео).
         */
        private const val BEADS_FROM = 60.0
        private const val BEADS_TO = 240.0
        private const val FILM_FROM = 150.0
        private const val FILM_TO = 420.0
        private const val SPREAD_SECONDS = 40.0
        private const val BEADS_SPREAD_SECONDS = 20.0

        /** Валик высыхает за столько секунд. */
        private const val RIM_SECONDS = 45f

        /** Капля со следа: полоса 9 dp, через 1–3 с после того, как палец ушёл, с вероятностью 0,45 × густота (от 0,3). */
        private const val BUCKET_DP = 9.0
        private const val DRIP_DELAY_MIN = 1.0
        private const val DRIP_DELAY_MAX = 3.0
        private const val DRIP_CHANCE = 0.45
        private const val DRIP_LEVEL = 0.3

        /** Быстрый след (около каждого пятого): капли через 0,3–0,8 с с вероятностью 0,72 × густота (Дима 02.12.2026, «Да»). */
        const val FAST_SHARE = 0.2
        private const val FAST_DELAY_MIN = 0.3
        private const val FAST_DELAY_MAX = 0.8
        private const val FAST_CHANCE = 0.72
        private const val SEED_MIX = -0x61c8864680b583ebL
        const val MAX_DRIPS = 6

        /** Капля: радиус 1,3–1,9 dp, растёт до 2,4; бросок 3–12 dp со скоростью 22–40 dp/с, заминка 0,08–0,5 с; путь 30–150 dp. */
        private const val DRIP_RADIUS_MIN = 1.3
        private const val DRIP_RADIUS_MAX = 1.9
        private const val DRIP_RADIUS_TOP = 2.4
        private const val GROW = 0.004
        private const val SPEED_MIN = 22.0
        private const val SPEED_MAX = 40.0
        private const val RUN_MIN = 3.0
        private const val RUN_MAX = 12.0
        private const val PAUSE_MIN = 0.08
        private const val PAUSE_MAX = 0.5
        private const val DRIFT = 0.08
        private const val TRAVEL_MIN = 30.0
        private const val TRAVEL_MAX = 150.0

        /** Дорожка за каплей: полуширина от радиуса капли. */
        private const val TRAIL_SHARE = 0.8

        /** Дорожка за дождевой каплей: доля полуширины её мокрого следа, не уже 1,5 dp (тонкие струйки тоже оставляют след). */
        private const val RAIN_TRAIL_SHARE = 1.0
        private const val RAIN_TRAIL_MIN_DP = 1.5

        /** Сама капля срывается в густом тумане (от 0,7) раз в 18–45 с на карточку выше 80 dp, в верхней половине. */
        const val RUN_LEVEL = 0.7
        const val RUN_EVERY_MIN_S = 18.0
        const val RUN_EVERY_MAX_S = 45.0
        const val RUN_MIN_HEIGHT_DP = 80.0
        private const val RUN_MARGIN_DP = 6.0
        private const val RUN_TOP_MIN = 0.05
        private const val RUN_TOP_MAX = 0.5

        private const val STRETCH_REST = 0.1f
        private const val STRETCH_MOVING = 0.45f
        private const val MAX_DT = 0.1
        private const val BYTE = 255f
    }
}
