package io.github.dumahuch.pogodaapp.sky

import java.util.Random
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Карточка, о которую бьётся дождь: прямоугольник в dp слоя дождя со скруглёнными углами [corner]. [id] постоянен,
 * пока карточка на экране: по нему у неё свои висящие капли.
 */
internal class Ledge(
    val id: Long,
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
    val corner: Double,
    /** Насколько карточка видна, 0…1: нижняя панель гаснет при входе в места и настройки, её капли гаснут вместе с ней. */
    val fade: Float = 1f,
) {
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

    /**
     * Висящая под нижней кромкой капля: место от левого края карточки, объём (радиус в кубе), предел, темп набухания
     * [pace] (у каждой точки свой) и время перешейка [neckTime] до отрыва.
     */
    class Pendant(val x: Double, var volume: Double, val critical: Double, val pace: Double = 1.0, val neckTime: Double = NECK_TIME) {
        /** Время с начала перешейка или −1, пока капля просто висит. */
        var neck = -1.0

        /** Секунд с отрыва прошлой капли (после него остаток втягивается к кромке); пока не отрывалась, очень много. */
        var sinceDetach = Double.MAX_VALUE
        val radius: Double get() = cbrt(volume)

        /** Перешеек от 0 (капля висит) до 1 (вот-вот оторвётся): капля вытягивается, основание тончает. */
        val stretch: Double get() = if (neck < 0) 0.0 else (neck / neckTime).coerceIn(0.0, 1.0)

        /** Втягивание остатка после отрыва от 0 (только что оторвалась) до 1 (осела на кромке). */
        val settled: Double get() = (sinceDetach / RECOIL_TIME).coerceIn(0.0, 1.0)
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

    /**
     * Висящие капли карточки [ledge] (создаются при первом взгляде на неё, сразу немного мокрые). Расставлены неровно:
     * то пусто, то две-три рядом, размеры от мелких до заметно крупных (у каждой свой темп и время перешейка).
     */
    fun pendants(ledge: Ledge): List<Pendant> {
        val known = sites[ledge.id]
        if (known != null && abs((sitesWidth[ledge.id] ?: 0.0) - ledge.width) < 1) return known
        val corner = min(ledge.corner, ledge.width / 2)
        val flat = (ledge.width - 2 * corner).coerceAtLeast(0.0)
        val made = ArrayList<Pendant>()
        if (flat <= 0) {
            made += newPendant(ledge.width / 2)
        } else if (known != null && known.isNotEmpty()) {
            // Карточка стала шире или уже (нижняя панель при смене вкладки): прежние капли остаются на своих местах,
            // уходят только вылезшие за новую кромку, а в новой полосе добавляются недостающие (Дима 16.12.2026).
            made += known.filter { it.x >= corner && it.x <= corner + flat }
            fill(made, (made.lastOrNull()?.x ?: corner) + gap(), corner + flat)
            if (made.isEmpty()) made += newPendant(corner + flat / 2)
        } else {
            fill(made, corner + gap(), corner + flat)
            if (made.isEmpty()) made += newPendant(corner + flat / 2)
        }
        sites[ledge.id] = made
        sitesWidth[ledge.id] = ledge.width
        return made
    }

    /** Расставляет капли от [start] до [end] (от левого края карточки) после уже стоящих в [made]. */
    private fun fill(made: ArrayList<Pendant>, start: Double, end: Double) {
        var x = start
        while (x < end) {
            val site = newPendant(x)
            val last = made.lastOrNull()
            // Соседние капли не слипаются: между центрами не меньше суммы пределов и зазора.
            if (last == null || x - last.x >= last.critical + site.critical + MIN_BETWEEN) {
                made += site
                x += gap()
            } else {
                x = last.x + last.critical + site.critical + MIN_BETWEEN
            }
        }
    }

    /** Расстояние до следующей капли: чаще средне, иногда впритык (гроздь). */
    private fun gap(): Double =
        if (random.nextDouble() < CLUSTER_CHANCE) CLUSTER_GAP * (0.5 + random.nextDouble()) else MIN_SPACING + (MAX_SPACING - MIN_SPACING) * random.nextDouble().pow(1.5)

    private fun newPendant(x: Double): Pendant {
        val c = MIN_CRITICAL + (MAX_CRITICAL - MIN_CRITICAL) * random.nextDouble().pow(1.6)
        return Pendant(
            x,
            c * c * c * (0.05 + 0.85 * random.nextDouble()),
            c,
            MIN_PACE + (MAX_PACE - MIN_PACE) * random.nextDouble(),
            MIN_NECK_TIME + (MAX_NECK_TIME - MIN_NECK_TIME) * random.nextDouble(),
        )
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
            if (p.sinceDetach < RECOIL_TIME) p.sinceDetach += dt
            if (p.neck < 0) {
                // Чем крупнее капля, тем охотнее копится вода: набухание ускоряется к концу.
                val fill = p.radius / p.critical
                p.volume += SEEP * strength * p.pace * (0.6 + 0.8 * fill * fill) * p.critical * p.critical * p.critical * dt
                if (p.radius >= p.critical) p.neck = 0.0
                continue
            }
            p.neck += dt
            if (p.neck < p.neckTime) continue
            val r = p.radius
            drips += Drip(ledge.left + p.x, ledge.bottom + r * DROP_BELOW, DETACH_SPEED, r * DRIP_SHARE)
            // На кромке остаётся лишь малая капелька: она втягивается обратно к кромке, а не вырастает на ровном месте.
            val rest = p.critical * (MIN_REST + (MAX_REST - MIN_REST) * random.nextDouble())
            p.volume = rest * rest * rest
            p.neck = -1.0
            p.sinceDetach = 0.0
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

        /** Предел радиуса висящей капли, dp: больше она не удерживается и отрывается (мелких много, крупных мало). */
        const val MIN_CRITICAL = 1.4
        const val MAX_CRITICAL = 3.8

        /** Перешеек держится столько секунд, потом капля отрывается (у каждой точки своё время в этих пределах). */
        const val NECK_TIME = 0.12
        const val MIN_NECK_TIME = 0.08
        const val MAX_NECK_TIME = 0.25

        /** Остаток после отрыва втягивается к кромке столько секунд. */
        const val RECOIL_TIME = 0.15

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
        private const val MIN_SPACING = 14.0
        private const val MAX_SPACING = 110.0
        private const val CLUSTER_CHANCE = 0.25
        private const val CLUSTER_GAP = 12.0
        private const val MIN_BETWEEN = 2.0
        private const val MIN_PACE = 0.5
        private const val MAX_PACE = 1.8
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
        private const val MIN_REST = 0.18
        private const val MAX_REST = 0.35
    }
}

/**
 * Время (нс), раньше которого запись карточки считается устаревшей. Отсчёт от прошлого шага слоя дождя, а не от «сейчас»:
 * во время перехода между окнами часы дождя стоят, карточки не перерисовываются и не отмечаются. Если мерить от «сейчас»,
 * после перехода нижняя панель выпадала из списка на шаг, и её капли выбрасывались и вырастали заново в других местах
 * (Дима 14.12.2026). Первый шаг ([lastRun] == 0) меряется от [now].
 */
internal fun freshSince(lastRun: Long, now: Long, window: Long): Long = (if (lastRun == 0L) now else lastRun) - window
