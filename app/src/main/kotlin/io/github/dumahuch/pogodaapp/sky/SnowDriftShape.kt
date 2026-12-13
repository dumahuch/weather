package io.github.dumahuch.pogodaapp.sky

import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Форма и высота сугроба на верхней кромке карточки (всё в dp). Высота по данным: сколько снега лежит или выпало за последние
 * часы, идёт ли снег, температура и ветер. Ветер сдувает снег с наветренной стороны и наметает к подветренной, там сугроб выше
 * и нависает козырьком (карниз; Yu и др. 2023), при сильном ветре с гребня сдувает снежную пыль, а очень сильный уносит часть
 * сугроба. Низ повторяет скруглённые углы карточки. Рисует [io.github.dumahuch.pogodaapp.ui.components.snowDrift].
 */
internal object SnowDriftShape {
    /** Наибольшая высота сугроба (dp) и высота при снеге, который только начался (не ниже, чтобы его сразу было видно). */
    const val MAX_HEIGHT_DP = 14.0
    const val SNOWING_MIN_DP = 8.0

    /** Лежащий снег: с какого слоя (см) он виден сугробом, какой высоты тогда сугроб (dp) и при каком слое он наибольший. */
    const val LYING_MIN_CM = 0.5
    private const val LYING_MIN_DP = 5.0
    private const val FULL_CM = 20.0

    /** Выше этой температуры (°C) лежащий снег без снегопада тает. */
    private const val MELT_ABOVE_C = 1.0

    /** Ветер (м/с), с которого он уносит часть сугроба, и с которого уносит наибольшую долю [SCOUR_SHARE]. */
    private const val SCOUR_FROM_MS = 6.0
    private const val SCOUR_TO_MS = 14.0
    private const val SCOUR_SHARE = 0.4

    /** За сколько секунд сугроб вырастает с нуля при слабом и при сильном снеге (решение Димы 13.12: заметно быстро; было 40 и 12). */
    private const val LIGHT_GROW_SECONDS = 8.0
    private const val HEAVY_GROW_SECONDS = 5.0

    /** При открытии приложения, если снег уже лежит: сразу такая доля высоты, остаток дорастает за столько секунд. */
    const val OPEN_SHARE = 0.8
    const val OPEN_FINISH_SECONDS = 2.5

    /** Таяние, dp в секунду: у нуля и при сильном тепле ([WARM_C]). */
    private const val MELT_DP_PER_SECOND = 0.5
    private const val WARM_MELT_DP_PER_SECOND = 1.5
    private const val WARM_C = 6.0

    /** Перекос по ветру: с какого ветра (м/с) появляется и при каком полный; насколько выше подветренный край. */
    private const val SKEW_FROM_MS = 1.5
    private const val SKEW_TO_MS = 6.0
    private const val LEE_SHARE = 0.5
    private const val LEE_FILL = 0.85

    /** Козырёк: наибольший вынос за кромку (dp), доля высоты сугроба, и ветер (м/с), который его срывает. */
    private const val CORNICE_MAX_DP = 8.0
    private const val CORNICE_SHARE = 0.6
    private const val CORNICE_TORN_FROM_MS = 10.0
    private const val CORNICE_TORN_MS = 16.0

    /** Снежная пыль с гребня: с какого ветра (м/с; хлопья сдуваются при 4–5 м/с, ISSW 2006) и когда в полную силу. */
    private const val POWDER_FROM_MS = 4.5
    private const val POWDER_TO_MS = 9.0

    /**
     * Сколько сугроба должно быть (dp). [snowing] идёт снег, [lyingCm] сколько снега лежит (или выпало за последние часы),
     * [temperatureC] температура, [windMs] ветер. Идёт снег: не ниже [SNOWING_MIN_DP]; снега нет, но лежит и не тепло:
     * сугроб по слою; тепло: тает до нуля.
     */
    fun targetDp(snowing: Boolean, lyingCm: Double, temperatureC: Double?, windMs: Double): Double {
        val lying = if (lyingCm >= LYING_MIN_CM) {
            LYING_MIN_DP + (MAX_HEIGHT_DP - LYING_MIN_DP) * sqrt(((lyingCm - LYING_MIN_CM) / (FULL_CM - LYING_MIN_CM)).coerceIn(0.0, 1.0))
        } else {
            0.0
        }
        val base = when {
            snowing -> max(SNOWING_MIN_DP, lying)
            (temperatureC ?: 0.0) <= MELT_ABOVE_C -> lying
            else -> 0.0
        }
        return base * (1 - SCOUR_SHARE * smooth(SCOUR_FROM_MS, SCOUR_TO_MS, windMs))
    }

    /** За сколько секунд сугроб вырастает с нуля по силе снега (0…1): чем сильнее снег, тем быстрее. */
    fun growSeconds(strength: Double): Double =
        LIGHT_GROW_SECONDS + (HEAVY_GROW_SECONDS - LIGHT_GROW_SECONDS) * strength.coerceIn(0.0, 1.0)

    /** Скорость таяния (dp в секунду) при температуре [temperatureC]: в тепло быстрее. */
    fun meltDpPerSecond(temperatureC: Double?): Double =
        MELT_DP_PER_SECOND + (WARM_MELT_DP_PER_SECOND - MELT_DP_PER_SECOND) * smooth(MELT_ABOVE_C, WARM_C, temperatureC ?: 0.0)

    /** Перекос сугроба по ветру [windMs] от 0 (тихо, сугроб ровный) до 1. */
    fun windSkew(windMs: Double): Double = smooth(SKEW_FROM_MS, SKEW_TO_MS, windMs)

    /** Сила снежной пыли с гребня (0…1) при ветре [windMs]. */
    fun powder(windMs: Double): Double = smooth(POWDER_FROM_MS, POWDER_TO_MS, windMs)

    /**
     * Доля высоты сугроба в точке [x] карточки шириной [width] при перекосе [skew] (0…1, подветренная сторона справа):
     * неровность [profile], тоньше к краям ([taper]), с наветренной стороны ниже, с подветренной выше и до самого края.
     */
    fun share(x: Double, width: Double, seed: Int, skew: Double): Double {
        val u = (x / width).coerceIn(0.0, 1.0)
        val edge = taper(x, width)
        val lee = if (u > HALF) edge + (1 - edge) * LEE_FILL * skew * smooth(HALF, 1.0, u) else edge
        return profile(x, seed) * lee * (1 + LEE_SHARE * skew * (2 * u - 1))
    }

    /** Вынос козырька за подветренный край (dp) у сугроба высотой [heightDp] при перекосе [skew] и ветре [windMs]. */
    fun corniceDp(heightDp: Double, skew: Double, windMs: Double): Double =
        min(CORNICE_MAX_DP, CORNICE_SHARE * heightDp) * skew * (1 - smooth(CORNICE_TORN_FROM_MS, CORNICE_TORN_MS, windMs))

    /** Ширина, на которой сугроб набирает полную высоту от края карточки, и доля высоты у самого края. */
    private const val TAPER_DP = 44.0
    private const val EDGE_SHARE = 0.12
    private const val MIN_PROFILE = 0.25

    /** Пока сугроб ниже этой высоты (dp), он проявляется из прозрачного: иначе первая полоска появлялась бы внезапно. */
    const val FADE_IN_DP = 3.0

    /** Непрозрачность сугроба высотой [heightDp]: от 0 у пустой кромки плавно до 1 к [FADE_IN_DP]. */
    fun visibility(heightDp: Double): Double = smooth(0.0, FADE_IN_DP, heightDp)

    /** Доля высоты на расстоянии [x] от левого края карточки шириной [width]: у краёв тоньше. У узкой кнопки полная высота ровно посередине. */
    fun taper(x: Double, width: Double): Double =
        EDGE_SHARE + (1 - EDGE_SHARE) * smooth(0.0, 1.0, min(x, width - x) / min(TAPER_DP, width / 2))

    /** Неровность верха в точке [x] (0,25…1,0), у каждой карточки своя по [seed]. */
    fun profile(x: Double, seed: Int): Double {
        val p0 = phase(seed, 0)
        val p1 = phase(seed, 1)
        val p2 = phase(seed, 2)
        return (0.62 + 0.2 * sin(x * 0.045 + p0) + 0.12 * sin(x * 0.11 + p1) + 0.06 * sin(x * 0.27 + p2)).coerceAtLeast(MIN_PROFILE)
    }

    /** Насколько ниже верхней грани карточки лежит её скруглённая кромка в точке [x] (0 на прямом участке, [radius] у самого края). */
    fun edgeDrop(x: Double, width: Double, radius: Double): Double {
        val d = min(x, width - x).coerceAtLeast(0.0)
        if (radius <= 0.0 || d >= radius) return 0.0
        val k = radius - d
        return radius - sqrt(radius * radius - k * k)
    }

    /** Фаза номер [i] для [seed]: тот же [seed] даёт тот же сугроб, другой другой. */
    private fun phase(seed: Int, i: Int): Double {
        val h = (seed * 73856093) xor ((i + 1) * 19349663)
        return ((h and 0xFFFF) / 65536.0) * 2 * PI
    }

    private const val HALF = 0.5
}
