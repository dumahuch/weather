package io.github.dumahuch.pogodaapp.home

/**
 * Предел роста блока цифр по ширине экрана (step-40: предел по высоте поднят до 1,7, и «66°» со значком погоды при
 * крупном шрифте системы уже не поместилась бы). Ширины знаков измерены по Bai Jamjuree Light (цифры разной ширины, см. [DIGIT_ADVANCE_EM]); расчёт
 * повторяет раскладку `HeroBlock`: цифры, зазор и правая колонка (градус или значок, что шире) стоят в ряд.
 * Чистая логика без Android: [HeroWidthTest].
 */
internal object HeroWidth {

    /**
     * Ширина цифр 0…9 у Bai Jamjuree Light в em (шрифт без табличных цифр: «1» узкая, «0» широкая). Межбуквенного
     * интервала нет: макет Димы 30.11.2026 сделан с естественными промежутками шрифта.
     */
    private val DIGIT_ADVANCE_EM = doubleArrayOf(0.639, 0.350, 0.549, 0.583, 0.573, 0.591, 0.599, 0.485, 0.613, 0.603)
    private const val OTHER_ADVANCE_EM = 0.6
    private const val MINUS_ADVANCE_EM = 0.567

    /**
     * Минус придвинут к цифрам: боковые поля минуса и цифры вместе давали зазор вдвое больше, чем в макете (в em размера
     * цифр, считается и в ширине, и в раскладке).
     */
    const val MINUS_TIGHTEN_EM = 0.04f

    /**
     * Размер знака минуса в долях размера цифр (решение Димы 28.11.2026, вариант B макета): минус шириной 0,44 em
     * выглядел планкой, равной цифре. Знак рисуется отдельно и стоит на середине цифр по высоте ([MINUS_LIFT_EM]).
     */
    const val MINUS_SCALE = 0.62f

    /** Середина цифр Bai Jamjuree по высоте над базовой линией, em (цифры 0,708, середина 0,354); середина минуса 0,324. */
    const val DIGIT_MID_EM = 0.354f
    const val MINUS_MID_EM = 0.324f

    /** На сколько поднять базовую линию уменьшенного минуса, в долях размера цифр, чтобы его середина осталась на середине цифр. */
    const val MINUS_LIFT_EM = DIGIT_MID_EM - MINUS_MID_EM * MINUS_SCALE

    /**
     * Размер градуса в долях размера цифр. Кольцо градуса Bai Jamjuree 0,257 em высотой: при 0,47 оно занимает 0,17
     * высоты цифр, как прежнее кольцо Manrope при 0,34 (решение Димы 07.11.2026 «меньше», step-42).
     */
    const val DEGREE_SCALE = 0.47f

    /** Зазор между цифрами и правой колонкой, в долях размера градуса. */
    const val DEGREE_GAP_EM = 0.04f

    /**
     * Градус придвинут к цифрам, доля размера цифр: между чернилами цифры и кольца остаётся 0,048 em у «7» (самые узкие
     * поля 0,026 em) и 0,064 em у «2», как в макете.
     */
    const val DEGREE_PULL_EM = 0.026f

    /** Знак градуса 0,384 em шириной. */
    const val DEGREE_ADVANCE_EM = 0.384
    private const val DEGREE_EM = DEGREE_ADVANCE_EM * DEGREE_SCALE - DEGREE_PULL_EM

    private const val GAP_EM = DEGREE_SCALE * DEGREE_GAP_EM

    /**
     * Значок 72 dp при цифрах 124 sp и масштабе 1; в dp, шрифт системы его не меняет. С step-44 значок растёт вместе с
     * цифрами (при масштабе 1,3 это 94 dp; решение Димы 08.11.2026, вариант D): иначе облако выглядело приписью (0,31
     * высоты цифр вместо 0,41).
     */
    private const val GLYPH_DP_AT_124 = 72.0
    private const val GLYPH_BASE_DIGITS = 124.0

    /**
     * Вес значка при центровке блока (вариант D, решение Димы 08.11.2026): центруются цифры с градусом и половина
     * ширины значка, а не весь значок. Цифры стоят ближе к центру экрана (сдвиг влево 29 dp вместо 48 dp), значок
     * свисает вправо. Стеклянное облако лёгкое, цифры тяжёлее: так блок выглядит ровнее.
     */
    const val ICON_CENTER_WEIGHT = 0.5f

    /** Размер значка в dp при цифрах [digitsSize] sp и масштабе блока [scale]. */
    fun glyphDp(digitsSize: Int, scale: Float): Float = (GLYPH_DP_AT_124 * digitsSize / GLYPH_BASE_DIGITS).toFloat() * scale

    /**
     * Ширина правой колонки (градус [degree] или значок [glyph], что шире), которую учитывает центровка: градус
     * целиком, значок с весом [ICON_CENTER_WEIGHT].
     */
    fun centeringSide(degree: Float, glyph: Float): Float = degree + (maxOf(degree, glyph) - degree) * ICON_CENTER_WEIGHT

    /** Запас до края экрана с каждой стороны. */
    private const val SIDE_MARGIN_DP = 8f

    /** Ширина цифр в em размера цифр: «−12» это три знака, минус уменьшен до [MINUS_SCALE] и придвинут на [MINUS_TIGHTEN_EM]. */
    fun digitsEm(digits: String): Double = digits.sumOf {
        when (it) {
            '−' -> MINUS_SCALE * MINUS_ADVANCE_EM - MINUS_TIGHTEN_EM
            in '0'..'9' -> DIGIT_ADVANCE_EM[it - '0']
            else -> OTHER_ADVANCE_EM
        }
    }

    /**
     * Наибольший масштаб блока, при котором он помещается в [widthDp] (с запасом по краям). Значок считается всегда,
     * даже при ясном небе, где его нет: размер цифр не должен зависеть от погоды. Не меньше 1: при нехватке места уже
     * на обычном размере блок решает [HeroFit]. Цифры, градус и значок растут вместе с масштабом (с step-44); блок
     * центрируется по [centeringSide], поэтому слева проверяется он, а справа край значка.
     */
    fun maxScale(digits: String, digitsSize: Int, widthDp: Float, fontScale: Float): Float {
        val size = digitsSize.toDouble()
        val text = fontScale * size * (digitsEm(digits) + GAP_EM)
        val degree = fontScale * size * DEGREE_EM
        val glyph = GLYPH_DP_AT_124 * size / GLYPH_BASE_DIGITS
        val side = maxOf(degree, glyph)
        val centering = centeringSide(degree.toFloat(), glyph.toFloat())
        val available = widthDp - 2 * SIDE_MARGIN_DP
        if (text <= 0.0) return 1f
        val left = available / (text + centering)
        // Правый край значка: середина экрана плюс половина цифр с зазором, плюс вся колонка без половины центровки.
        val rightReach = text / 2 + side - centering / 2
        val right = (widthDp / 2 - SIDE_MARGIN_DP) / rightReach
        return minOf(left, right).toFloat().coerceAtLeast(1f)
    }
}
