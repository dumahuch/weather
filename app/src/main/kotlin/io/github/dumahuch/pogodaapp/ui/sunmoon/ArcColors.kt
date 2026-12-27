package io.github.dumahuch.pogodaapp.ui.sunmoon

/**
 * Цвет кривой «Солнце и Луна» вдоль пути (0.8.161, Дима 14.12.2026): утром мягкий персиковый, к полудню чистый жёлтый,
 * к закату насыщенный оранжевый; ночью от сиреневого сумеречного вечера через лунно-синюю полночь к розовой заре.
 * Утро и вечер намеренно разные. Метка берёт цвет той точки, где стоит. Опорные точки: доля пути и RGB.
 */
/** Цвета без зависимости от Compose: считаются и проверяются обычными тестами. */
internal object ArcColors {
    private val DAY = listOf(
        0f to 0xF4AE72,
        0.25f to 0xF5C04A,
        0.5f to 0xF6C82E,
        0.75f to 0xF29A2E,
        1f to 0xEC723C,
    )

    private val NIGHT = listOf(
        0f to 0xB98BD6,
        0.28f to 0x8F9CEA,
        0.5f to 0x8DB4F0,
        0.72f to 0xA6A8EC,
        1f to 0xF0B0B8,
    )

    /** Опорные точки (доля пути и RGB) для градиента по всему пути: от восхода к закату днём, от заката к восходу ночью. */
    fun stops(daytime: Boolean): List<Pair<Float, Int>> = points(daytime)

    /** Цвет (RGB) в точке пути [fraction] от 0 до 1: плавно между соседними опорными точками. */
    fun at(daytime: Boolean, fraction: Float): Int {
        val points = points(daytime)
        val f = fraction.coerceIn(0f, 1f)
        val next = points.indexOfFirst { it.first >= f }.coerceAtLeast(1)
        val (fromAt, from) = points[next - 1]
        val (toAt, to) = points[next]
        val t = if (toAt > fromAt) ((f - fromAt) / (toAt - fromAt)).coerceIn(0f, 1f) else 0f
        return mix(from, to, t)
    }

    private fun points(daytime: Boolean) = if (daytime) DAY else NIGHT

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun channel(shift: Int): Int {
            val from = (a shr shift) and 0xFF
            val to = (b shr shift) and 0xFF
            return (from + (to - from) * t).toInt().coerceIn(0, 255)
        }
        return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}
