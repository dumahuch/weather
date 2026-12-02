package io.github.dumahuch.pogodaapp.sky

import java.util.Random
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Одна стекающая капля мокрого стекла: голова ([x], [y] dp, радиус [radius]) и мокрый след за ней (до
 * [WetRunners.MAX_TRAIL] точек от старой к новой, у каждой полуширина, которая высыхает).
 */
internal class WetRunner(val fast: Boolean) {
    var x = 0.0
    var y = 0.0
    var radius = 0.0
    var speed = 0.0
    internal var state = SWELL
    internal var timer = 0.0
    internal var size = 0.0
    internal var swell = 0.0
    internal var cruise = 0.0
    internal var baseX = 0.0
    internal var travel = 0.0
    internal var amp = 0.0
    internal var wave = 1.0
    internal var phase = 0.0
    internal var trailWidth = 0.0
    internal var dryTime = 1.0
    internal var spacing = 1.0
    internal var loss = 0.0
    internal var rest = 0.0
    val trailX = DoubleArray(WetRunners.MAX_TRAIL)
    val trailY = DoubleArray(WetRunners.MAX_TRAIL)
    val trailW = DoubleArray(WetRunners.MAX_TRAIL)
    var trail = 0

    val finished: Boolean get() = state == DONE && radius <= 0.0 && trail == 0

    internal companion object {
        const val SWELL = 0
        const val SLIDE = 1
        const val STALL = 2
        const val DONE = 3
    }
}

/**
 * Стекающие капли по видео, которые прислал Дима 01.12.2026 (замер по кадрам): одновременно движется немного; обычная
 * капля сперва набухает на месте, потом ползёт рывками (едет 0,25…1 с, стоит 0,1…0,5 с) со скоростью 30…160 dp/с,
 * виляет, худеет и оставляет тонкий след, который высыхает за секунды (в ливень дольше). Изредка (в сильный дождь)
 * тонкая струйка проносится через весь экран за доли секунд. Шаг по часам дождя: стоят часы, стоят и капли.
 *
 * Обычная капля подбирает воду неподвижных капель на пути ([wet], если дана): растёт, становится тяжелее, едет быстрее и
 * оставляет более широкий след; чем гуще вокруг капли, тем быстрее набирает. Рост ограничен [MAX_GROWTH].
 */
internal class WetRunners(
    private val widthDp: Double,
    private val heightDp: Double,
    strength: Double,
    seed: Long = 9,
    compact: Boolean = false,
    private val wet: WetMap? = null,
) {
    private val power = strength.coerceIn(0.0, 1.0)
    private val random = Random(seed)
    private var last = Double.NaN
    val runners = ArrayList<WetRunner>(MAX_RUNNERS)

    /**
     * Сколько капель держать в движении: на стекле размером с экран в морось 2, в ливень 10, на меньшем меньше (не меньше
     * одной); на малом стекле (кнопки, плашки) капли не стекают, только сидят.
     */
    val target: Int = if (compact) 0 else ((MIN_COUNT + (MAX_RUNNERS - MIN_COUNT) * power) *
        (widthDp * heightDp / REF_AREA).coerceIn(MIN_AREA_SHARE, 1.0)).roundToInt().coerceAtLeast(1)

    private val still = compact

    /** Где капли ушли за нижнюю кромку: пары (x dp, радиус dp); забирает тот, кто ловит воду под карточкой. */
    val exits = ArrayList<Double>()

    /**
     * Куда капли проползли вниз с прошлого забора: пятёрки (x1, y1, x2, y2 dp, полуширина следа dp). Пишется, только пока
     * [tracing] включено (стекло запотело, и туман стирается за каплей); забирает тот, кто рисует туман.
     */
    val path = ArrayList<Double>()
    var tracing = false

    /** Сдвигает капли к моменту [t] часов дождя (секунды). Первый вызов прокручивает несколько секунд, чтобы следы уже были. */
    fun advance(t: Double) {
        if (last.isNaN()) {
            last = t
            var warm = 0.0
            while (warm < WARM_UP) {
                step(MAX_STEP)
                warm += MAX_STEP
            }
            path.clear()
            return
        }
        var dt = t - last
        last = t
        if (dt <= 0.0) return
        while (dt > 0.0) {
            val part = min(dt, MAX_STEP)
            step(part)
            dt -= part
            if (dt > MAX_CATCH_UP) dt = MAX_CATCH_UP
        }
    }

    private fun step(dt: Double) {
        val alive = runners.count { it.state != WetRunner.DONE }
        if (alive < target && runners.size < MAX_RUNNERS && random.nextDouble() < SPAWN_RATE * (1 + 2.5 * power) * dt) spawn()
        for (runner in runners) {
            val fromX = runner.x
            val fromY = runner.y
            move(runner, dt)
            if (tracing && runner.radius > 0.0 && runner.y > fromY && path.size < MAX_PATH) {
                path += fromX
                path += fromY
                path += runner.x
                path += runner.y
                path += runner.trailWidth
            }
        }
        runners.removeAll { it.finished }
    }

    /**
     * В верхнюю кромку в точке [x] (dp) ударила капля дождя: иногда вода собирается у кромки в каплю, и та стекает
     * (чем сильнее дождь, тем чаще). Сверх обычного числа, но не больше [MAX_RUNNERS].
     */
    fun hit(x: Double) {
        if (still || runners.size >= MAX_RUNNERS || random.nextDouble() > HIT_SHARE) return
        val r = WetRunner(fast = false)
        slow(r)
        r.baseX = x.coerceIn(SIDE_MARGIN, (widthDp - SIDE_MARGIN).coerceAtLeast(SIDE_MARGIN))
        r.y = HIT_Y
        r.swell = 0.15 + 0.2 * random.nextDouble()
        r.x = r.baseX + r.amp * sin(r.phase)
        runners += r
    }

    /**
     * На верхнюю кромку в точке [x] (dp) упала капля с карточки выше: она всегда остаётся на стекле (и на малом), сидит у
     * кромки несколько секунд и сползает вниз, а ушедшая за нижнюю кромку вода снова висит под стеклом.
     */
    fun land(x: Double) {
        if (runners.size >= MAX_RUNNERS) return
        val r = WetRunner(fast = false)
        slow(r)
        r.size = LAND_SIZE_MIN + (LAND_SIZE_MAX - LAND_SIZE_MIN) * random.nextDouble()
        r.trailWidth = TRAIL_SHARE * r.size
        r.swell = LAND_SWELL
        r.rest = (if (still) LAND_REST_COMPACT else LAND_REST) * (0.5 + random.nextDouble())
        r.baseX = x.coerceIn(SIDE_MARGIN, (widthDp - SIDE_MARGIN).coerceAtLeast(SIDE_MARGIN))
        r.amp = min(r.amp, LAND_AMP)
        r.y = r.size * LAND_DEPTH
        r.x = r.baseX + r.amp * sin(r.phase)
        runners += r
    }

    private fun spawn() {
        val fast = power > FAST_FROM && random.nextDouble() < FAST_SHARE * power
        val r = WetRunner(fast)
        r.baseX = SIDE_MARGIN + random.nextDouble() * (widthDp - 2 * SIDE_MARGIN).coerceAtLeast(0.0)
        r.phase = random.nextDouble() * 2 * Math.PI
        if (fast) {
            r.y = -random.nextDouble() * 20
            r.size = 1.2 + 0.7 * random.nextDouble()
            r.swell = 0.05
            r.cruise = 700 + 900 * random.nextDouble()
            r.amp = 0.5 + 1.5 * random.nextDouble()
            r.wave = 30 + 40 * random.nextDouble()
            r.trailWidth = 0.45 + 0.15 * random.nextDouble()
            r.dryTime = 0.5 + 0.5 * random.nextDouble()
            r.spacing = FAST_SPACING
            r.loss = FAST_LOSS
        } else {
            slow(r)
            r.y = heightDp * (random.nextDouble() * 0.75 - 0.05)
        }
        r.x = r.baseX + r.amp * sin(r.phase)
        runners += r
    }

    /** Свойства обычной (медленной) капли: размер, набухание, скорость, виляние, след. */
    private fun slow(r: WetRunner) {
        r.phase = random.nextDouble() * 2 * Math.PI
        r.size = 2.4 + 1.2 * random.nextDouble() + 0.6 * power
        r.swell = 0.5 + 0.9 * random.nextDouble()
        r.cruise = 30 + 130 * random.nextDouble()
        r.amp = 1.5 + 4.5 * random.nextDouble()
        r.wave = 25 + 45 * random.nextDouble()
        r.trailWidth = 0.38 * r.size
        r.dryTime = (1.2 + 1.8 * random.nextDouble()) * (1 + 1.5 * power)
        r.spacing = SLOW_SPACING
        r.loss = SLOW_LOSS
    }

    private fun move(r: WetRunner, dt: Double) {
        when (r.state) {
            WetRunner.SWELL -> {
                r.timer += dt
                val p = (r.timer / r.swell).coerceIn(0.0, 1.0)
                r.radius = r.size * p * p * (3 - 2 * p)
                if (p >= 1.0) {
                    if (r.rest > 0.0) {
                        // Упавшая сверху капля сперва сидит у кромки, потом сползает.
                        r.state = WetRunner.STALL
                        r.timer = r.rest
                        r.rest = 0.0
                    } else {
                        r.state = WetRunner.SLIDE
                        r.timer = slideTime(r)
                    }
                    pushTrail(r)
                }
            }
            WetRunner.SLIDE -> {
                val weight = (r.radius / r.size).coerceIn(MIN_WEIGHT, MAX_WEIGHT).pow(1.5)
                r.speed += (r.cruise * weight - r.speed) * min(1.0, dt * ACCELERATION)
                slide(r, r.speed * dt)
                r.timer -= dt
                if (r.timer <= 0.0) {
                    if (!r.fast && random.nextDouble() < STALL_CHANCE) {
                        r.state = WetRunner.STALL
                        r.timer = 0.08 + 0.42 * random.nextDouble()
                        r.speed = 0.0
                    } else {
                        r.timer = slideTime(r)
                    }
                }
            }
            WetRunner.STALL -> {
                r.timer -= dt
                if (r.timer <= 0.0) {
                    r.state = WetRunner.SLIDE
                    r.timer = slideTime(r)
                    r.baseX += (random.nextDouble() * 2 - 1) * KINK_DP
                }
            }
            else -> r.radius = max(0.0, r.radius - dt * SHRINK_DP_PER_S)
        }
        dry(r, dt)
        if (r.state != WetRunner.DONE && r.y > heightDp && r.radius > 0.0) {
            // Ушла за нижнюю кромку: вода под карточкой.
            exits += r.x
            exits += r.radius
            r.radius = 0.0
        }
        if (r.state != WetRunner.DONE && (r.radius < END_RADIUS && r.state != WetRunner.SWELL || r.y > heightDp + 2 * r.size)) {
            r.state = WetRunner.DONE
            r.speed = 0.0
            if (r.y > heightDp + 2 * r.size) r.radius = 0.0
        }
    }

    private fun slideTime(r: WetRunner): Double = if (r.fast) LONG_TIME else 0.25 + 0.75 * random.nextDouble()

    private fun slide(r: WetRunner, dy: Double) {
        r.y += dy
        r.travel += dy
        r.x = (r.baseX + r.amp * sin(r.travel / r.wave + r.phase)).coerceIn(0.0, widthDp)
        r.radius = max(0.0, r.radius - r.loss * dy)
        pickUp(r, dy)
        val n = r.trail
        if (n == 0 || hypot(r.x - r.trailX[n - 1], r.y - r.trailY[n - 1]) >= r.spacing) pushTrail(r)
    }

    /** Капля, проехав [dy], подбирает воду капель в полосе своей ширины: радиус растёт, след расширяется. */
    private fun pickUp(r: WetRunner, dy: Double) {
        val map = wet ?: return
        if (r.fast || r.radius <= 0.0) return
        var sum = 0.0
        for (i in 0 until SAMPLES) sum += map.wetAt(r.x + (i * 2.0 / (SAMPLES - 1) - 1) * r.radius, r.y)
        r.radius = min(r.size * MAX_GROWTH, r.radius + PICKUP * (sum / SAMPLES) * dy / max(r.radius, END_RADIUS))
        r.trailWidth = max(r.trailWidth, TRAIL_SHARE * r.radius)
    }

    private fun pushTrail(r: WetRunner) {
        if (r.trail >= MAX_TRAIL) return
        r.trailX[r.trail] = r.x
        r.trailY[r.trail] = r.y
        r.trailW[r.trail] = r.trailWidth
        r.trail++
    }

    /** След сохнет; если точек больше нет места, старые сохнут быстрее, а голова тянет последний отрезок за собой. */
    private fun dry(r: WetRunner, dt: Double) {
        val rate = r.trailWidth / r.dryTime * dt
        for (i in 0 until r.trail) {
            val faster = if (r.trail >= MAX_TRAIL - 1 && i < 2) FULL_DRY_FACTOR else 1.0
            r.trailW[i] -= rate * faster
        }
        var gone = 0
        while (gone < r.trail && r.trailW[gone] <= 0.0) gone++
        if (gone > 0) {
            for (i in gone until r.trail) {
                r.trailX[i - gone] = r.trailX[i]
                r.trailY[i - gone] = r.trailY[i]
                r.trailW[i - gone] = r.trailW[i]
            }
            r.trail -= gone
        }
    }

    /**
     * Данные для видеокарты в пикселях ([px] на dp). На каждую каплю: [heads] (x, y, радиус, вытянутость хвоста вверх),
     * [points] [MAX_POINTS] точек ломаной следа от старой к голове (x, y, полуширина, 1 если точка есть) и [boxes]
     * (левая, правая, верхняя, нижняя границы с запасом), чтобы видеокарта не считала далёкие капли.
     */
    fun pack(px: Float, heads: FloatArray, points: FloatArray, boxes: FloatArray) {
        heads.fill(0f)
        points.fill(0f)
        for (i in 0 until MAX_RUNNERS) {
            boxes[i * 4] = -1f
            boxes[i * 4 + 1] = -2f
            boxes[i * 4 + 2] = -1f
            boxes[i * 4 + 3] = -2f
        }
        for ((i, r) in runners.withIndex()) {
            if (i >= MAX_RUNNERS) break
            val stretch = if (r.fast) FAST_STRETCH else BASE_STRETCH + min(MAX_STRETCH, r.speed / STRETCH_SPEED)
            heads[i * 4] = (r.x * px).toFloat()
            heads[i * 4 + 1] = (r.y * px).toFloat()
            heads[i * 4 + 2] = (r.radius * px).toFloat()
            heads[i * 4 + 3] = stretch.toFloat()
            var minX = r.x
            var maxX = r.x
            var minY = r.y - r.radius * (1 + stretch)
            var maxY = r.y + r.radius
            var widest = 0.0
            val base = i * MAX_POINTS * 4
            var n = 0
            for (k in 0 until r.trail) {
                put(points, base + n * 4, r.trailX[k], r.trailY[k], r.trailW[k], px)
                minX = min(minX, r.trailX[k]); maxX = max(maxX, r.trailX[k])
                minY = min(minY, r.trailY[k]); maxY = max(maxY, r.trailY[k])
                widest = max(widest, r.trailW[k])
                n++
            }
            // Последняя точка ломаной это голова: след тянется до неё.
            if (n > 0 && r.radius > 0.0) put(points, base + n * 4, r.x, r.y, r.trailW[r.trail - 1].coerceAtLeast(0.0), px)
            val margin = max(r.radius * (1 + stretch), widest) + BOX_MARGIN_DP
            boxes[i * 4] = ((minX - margin) * px).toFloat()
            boxes[i * 4 + 1] = ((maxX + margin) * px).toFloat()
            boxes[i * 4 + 2] = ((minY - margin) * px).toFloat()
            boxes[i * 4 + 3] = ((maxY + margin) * px).toFloat()
        }
    }

    private fun put(out: FloatArray, at: Int, x: Double, y: Double, w: Double, px: Float) {
        out[at] = (x * px).toFloat()
        out[at + 1] = (y * px).toFloat()
        out[at + 2] = (w * px).toFloat()
        out[at + 3] = 1f
    }

    companion object {
        const val MAX_RUNNERS = 10
        const val MAX_TRAIL = 11
        const val MAX_POINTS = MAX_TRAIL + 1
        const val MAX_STEP = 0.05

        /** Не больше стольки чисел пути между забором (120 отрезков). */
        private const val MAX_PATH = 600

        private const val MIN_COUNT = 2
        private const val REF_AREA = 410.0 * 890.0
        private const val MIN_AREA_SHARE = 0.3
        private const val HIT_SHARE = 0.4

        /** Упавшая сверху капля: размер, мгновенное набухание, сколько сидит у кромки (на малом стекле дольше), виляние, глубина. */
        private const val LAND_SIZE_MIN = 2.2
        private const val LAND_SIZE_MAX = 3.0
        private const val LAND_SWELL = 0.06
        private const val LAND_REST = 0.8
        private const val LAND_REST_COMPACT = 5.0
        private const val LAND_AMP = 1.5
        private const val LAND_DEPTH = 0.9
        private const val HIT_Y = 1.5
        private const val WARM_UP = 4.0
        private const val MAX_CATCH_UP = 0.5
        private const val SPAWN_RATE = 0.8
        private const val FAST_FROM = 0.3
        private const val FAST_SHARE = 0.25
        private const val SIDE_MARGIN = 8.0
        private const val SLOW_SPACING = 16.0
        private const val FAST_SPACING = 50.0
        private const val SLOW_LOSS = 0.0035
        private const val FAST_LOSS = 0.0006
        private const val MIN_WEIGHT = 0.35
        private const val MAX_WEIGHT = 1.5
        private const val MAX_GROWTH = 1.7
        private const val PICKUP = 0.7
        private const val SAMPLES = 5
        private const val TRAIL_SHARE = 0.38
        private const val ACCELERATION = 8.0
        private const val STALL_CHANCE = 0.55
        private const val KINK_DP = 2.5
        private const val LONG_TIME = 60.0
        private const val SHRINK_DP_PER_S = 2.0
        private const val END_RADIUS = 1.0
        private const val FULL_DRY_FACTOR = 5.0
        private const val BASE_STRETCH = 0.3
        private const val MAX_STRETCH = 1.0
        private const val STRETCH_SPEED = 150.0
        private const val FAST_STRETCH = 1.5
        private const val BOX_MARGIN_DP = 2.0
    }
}
