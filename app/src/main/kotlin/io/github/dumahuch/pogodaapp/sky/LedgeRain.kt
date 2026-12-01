package io.github.dumahuch.pogodaapp.sky

import java.util.Random
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Карточка, о которую бьётся дождь: прямоугольник в dp слоя дождя со скруглёнными углами [corner]. [id] постоянен,
 * пока карточка на экране: по нему у неё свои висящие капли.
 */
internal class Ledge(val id: Long, val left: Double, val top: Double, val right: Double, val bottom: Double, val corner: Double) {
    val width: Double get() = right - left

    /** Верхняя граница карточки над точкой [x] (у скруглённых углов ниже) или `null`, если точка вне карточки. */
    fun topAt(x: Double): Double? {
        if (x < left || x > right) return null
        val r = min(corner, min(width, bottom - top) / 2)
        val d = when {
            x < left + r -> left + r - x
            x > right - r -> x - (right - r)
            else -> return top
        }
        return top + r - sqrt(max(0.0, r * r - d * d))
    }
}

/**
 * Дождь и карточки (решение Димы 01.12.2026): ближние капли разбиваются о верхнюю кромку первой карточки на своём пути
 * (под ней их не видно), вода стекает по стеклу и копится каплями под нижней кромкой; капля набухает, у неё появляется
 * перешеек, она отрывается и падает с ускорением, а на карточке ниже снова разбивается. Брызги по наблюдениям за
 * ударом капли о тонкую плёнку воды: короткий веер из нескольких капелек по дугам, всё за доли секунды. Шаг по часам
 * дождя; координаты в dp слоя дождя.
 */
internal class LedgeRain(seed: Long = 21) {

    /**
     * Удар капли о карточку [ledge]: место, время, капельки (скорости, радиусы) и короткая вспышка-«корона» шириной
     * [crown]; [fromDrip] капля упала с карточки выше (брызги слабее).
     */
    class Splash(
        val x: Double,
        val y: Double,
        val born: Double,
        val vx: DoubleArray,
        val vy: DoubleArray,
        val r: DoubleArray,
        val crown: Double,
        val fromDrip: Boolean,
        val ledge: Long,
    ) {
        /** Капелька [i] через [age] секунд: смещение по x и высота над кромкой (больше нуля, пока летит вверх и обратно). */
        fun dx(i: Int, age: Double): Double = vx[i] * age

        fun rise(i: Int, age: Double): Double = -vy[i] * age - GRAVITY * age * age / 2

        val life: Double = vy.maxOf { -2 * it / GRAVITY }.coerceAtMost(MAX_SPLASH_LIFE)
    }

    /** Висящая под нижней кромкой капля: место от левого края карточки, объём (радиус в кубе), предел, перешеек. */
    class Pendant(val x: Double, var volume: Double, val critical: Double) {
        /** Время с начала перешейка или −1, пока капля просто висит. */
        var neck = -1.0
        val radius: Double get() = cbrt(volume)
    }

    /** Оторвавшаяся капля: место, скорость вниз, радиус. */
    class Drip(var x: Double, var y: Double, var v: Double, val r: Double)

    private val random = Random(seed)
    private val sites = HashMap<Long, List<Pendant>>()
    private val sitesWidth = HashMap<Long, Double>()
    val splashes = ArrayList<Splash>()

    /** Удары, случившиеся за последний шаг: по ним стекло карточки собирает воду у верхней кромки. */
    val fresh = ArrayList<Splash>()
    val drips = ArrayList<Drip>()
    private val from = Pose()
    private val to = Pose()

    /** Висящие капли карточки [ledge] (создаются при первом взгляде на неё, сразу немного мокрые). */
    fun pendants(ledge: Ledge): List<Pendant> {
        val known = sites[ledge.id]
        if (known != null && abs((sitesWidth[ledge.id] ?: 0.0) - ledge.width) < 1) return known
        val corner = min(ledge.corner, ledge.width / 2)
        val flat = (ledge.width - 2 * corner).coerceAtLeast(0.0)
        val count = max(1, (flat / SITE_SPACING).toInt())
        val made = List(count) {
            val c = MIN_CRITICAL + (MAX_CRITICAL - MIN_CRITICAL) * random.nextDouble()
            val x = corner + (it + 0.2 + 0.6 * random.nextDouble()) * flat / count
            Pendant(if (flat > 0) x else ledge.width / 2, c * c * c * (0.1 + 0.6 * random.nextDouble()), c)
        }
        sites[ledge.id] = made
        sitesWidth[ledge.id] = ledge.width
        return made
    }

    /** Верх первой карточки над точкой [x] (ближняя капля дальше вниз не летит) или бесконечность. */
    fun firstTop(x: Double, ledges: List<Ledge>): Double {
        var best = Double.POSITIVE_INFINITY
        for (l in ledges) {
            val y = l.topAt(x) ?: continue
            if (y < best) best = y
        }
        return best
    }

    /**
     * Шаг от [before] к [now] (секунды часов дождя): удары ближних капель поля [field] (наклон [tilt]) о карточки
     * [ledges], набухание и отрыв висящих капель, падение оторвавшихся. [strength] сила дождя 0…1.
     */
    fun step(field: RainField, tilt: Double, before: Double, now: Double, ledges: List<Ledge>, strength: Double) {
        val dt = now - before
        fresh.clear()
        if (dt <= 0.0 || dt > MAX_STEP) return
        sites.keys.retainAll(ledges.map { it.id }.toSet())
        sitesWidth.keys.retainAll(sites.keys)
        if (ledges.isNotEmpty()) hits(field, tilt, before, now, ledges, strength)
        for (ledge in ledges) hang(ledge, dt, strength)
        fall(dt, now, ledges, strength, field.heightDp)
        splashes.removeAll { now - it.born > it.life }
        while (splashes.size > MAX_SPLASHES) splashes.removeAt(0)
    }

    private fun hits(field: RainField, tilt: Double, before: Double, now: Double, ledges: List<Ledge>, strength: Double) {
        for (drop in field.drops) {
            if (drop.depth < COLLIDE_DEPTH) continue
            field.head(drop, before, tilt, from)
            field.head(drop, now, tilt, to)
            if (to.y <= from.y) continue
            val top = firstTop(to.x, ledges)
            if (top.isInfinite() || from.y >= top || to.y < top) continue
            val ledge = ledges.first { it.topAt(to.x) == top }
            val at = now - (to.y - top) / drop.speed
            splash(ledge.id, to.x, top, at, drop.width, strength, small = false)
            feed(ledge, to.x, IMPACT_WATER)
        }
    }

    private fun splash(ledge: Long, x: Double, y: Double, at: Double, width: Double, strength: Double, small: Boolean) {
        val n = (if (small) 2 else 3) + random.nextInt(if (small) 2 else 3 + (3 * strength).toInt())
        val power = if (small) SMALL_POWER else 0.7 + 0.3 * min(width, 2.0) / 2.0
        val vx = DoubleArray(n)
        val vy = DoubleArray(n)
        val r = DoubleArray(n)
        for (i in 0 until n) {
            val side = if (i % 2 == 0) 1 else -1
            val angle = Math.toRadians(MIN_ANGLE + (MAX_ANGLE - MIN_ANGLE) * random.nextDouble()) * side
            val speed = (MIN_SPEED + (MAX_SPEED - MIN_SPEED) * random.nextDouble()) * power
            vx[i] = speed * sin(angle)
            vy[i] = -speed * cos(angle)
            r[i] = MIN_BIT + (MAX_BIT - MIN_BIT) * random.nextDouble()
        }
        val made = Splash(x, y, at, vx, vy, r, CROWN_SHARE * width * (if (small) 0.6 else 1.0), small, ledge)
        splashes += made
        fresh += made
    }

    /** Капля радиуса [radius] (dp) стекла по карточке [ledge] до нижней кромки в точке [x]: вода уходит в висящую каплю. */
    fun drain(ledge: Ledge, x: Double, radius: Double) {
        val site = pendants(ledge).minByOrNull { abs(it.x - (x - ledge.left)) } ?: return
        site.volume += radius * radius * radius * DRAIN_SHARE
    }

    /** Вода на стекле карточки [ledge] стекает к ближайшей висящей капле под точкой [x]. */
    private fun feed(ledge: Ledge, x: Double, share: Double) {
        val local = x - ledge.left
        val site = pendants(ledge).minByOrNull { abs(it.x - local) } ?: return
        site.volume += share * site.critical * site.critical * site.critical
    }

    private fun hang(ledge: Ledge, dt: Double, strength: Double) {
        for (p in pendants(ledge)) {
            if (p.neck < 0) {
                p.volume += SEEP * strength * p.critical * p.critical * p.critical * dt
                if (p.radius >= p.critical) p.neck = 0.0
                continue
            }
            p.neck += dt
            if (p.neck < NECK_TIME) continue
            val r = p.radius
            drips += Drip(ledge.left + p.x, ledge.bottom + r * DROP_BELOW, DETACH_SPEED, r * DRIP_SHARE)
            val rest = p.critical * REST_SHARE
            p.volume = rest * rest * rest
            p.neck = -1.0
        }
    }

    private fun fall(dt: Double, now: Double, ledges: List<Ledge>, strength: Double, bottom: Double) {
        val it = drips.iterator()
        while (it.hasNext()) {
            val d = it.next()
            val before = d.y
            d.v = min(MAX_DRIP_SPEED, d.v + GRAVITY * dt)
            d.y += d.v * dt
            var landed = false
            for (l in ledges) {
                val top = l.topAt(d.x) ?: continue
                if (before < top && d.y >= top) {
                    splash(l.id, d.x, top, now, d.r, strength, small = true)
                    feed(l, d.x, DRIP_WATER)
                    landed = true
                    break
                }
            }
            if (landed || d.y > bottom + d.r * 4) it.remove()
        }
        while (drips.size > MAX_DRIPS) drips.removeAt(0)
    }

    companion object {
        /** Сталкиваются только самые ближние капли поля: дальние идут за стеклом. */
        const val COLLIDE_DEPTH = 0.9

        /** Ускорение падения на экране, dp/с² (подобрано на глаз: капля с кромки за 0,1 с уходит на 12 dp). */
        const val GRAVITY = 2400.0
        const val MAX_DRIP_SPEED = 1000.0

        /** Предел радиуса висящей капли, dp: больше она не удерживается и отрывается. */
        const val MIN_CRITICAL = 1.9
        const val MAX_CRITICAL = 2.7

        /** Перешеек держится столько секунд, потом капля отрывается. */
        const val NECK_TIME = 0.12

        /** Сколько воды (в долях предельной капли) приносит удар капли дождя и падение капли с карточки выше. */
        const val IMPACT_WATER = 0.1
        const val DRIP_WATER = 0.5

        /** Вода, стекающая по стеклу сама по себе, долей предельной капли в секунду при полной силе дождя. */
        const val SEEP = 0.06

        /** Какая доля стёкшей капли попадает в висящую (часть остаётся следом на стекле). */
        const val DRAIN_SHARE = 0.7

        const val MAX_SPLASHES = 60
        const val MAX_DRIPS = 40

        private const val MAX_STEP = 0.5
        private const val SITE_SPACING = 38.0
        private const val MIN_ANGLE = 15.0
        private const val MAX_ANGLE = 70.0
        private const val MIN_SPEED = 60.0
        private const val MAX_SPEED = 170.0
        private const val SMALL_POWER = 0.55
        private const val MIN_BIT = 0.35
        private const val MAX_BIT = 0.85
        private const val CROWN_SHARE = 3.0
        private const val MAX_SPLASH_LIFE = 0.4
        private const val DROP_BELOW = 1.3
        private const val DETACH_SPEED = 30.0
        private const val DRIP_SHARE = 0.85
        private const val REST_SHARE = 0.45
    }
}
