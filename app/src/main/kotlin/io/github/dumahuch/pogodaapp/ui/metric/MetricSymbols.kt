package io.github.dumahuch.pogodaapp.ui.metric

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.ui.DataHue
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.drawGlowBar
import io.github.dumahuch.pogodaapp.ui.drawHalo
import io.github.dumahuch.pogodaapp.ui.forecast.hourClockText
import io.github.dumahuch.pogodaapp.ui.hue
import io.github.dumahuch.pogodaapp.ui.hueEdge
import io.github.dumahuch.pogodaapp.ui.pogodaText
import io.github.dumahuch.pogodaapp.ui.sunmoon.goldInk
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/*
 * Рисунки страниц ветра, осадков и влажности (0.8.83, выбор Димы 22.11.2026): компас в духе Apple с выделенным
 * севером, круг суток из столбиков осадков с дугой дня и ночи внутри, полукруг ступеней точки росы.
 */

/** Ощущение по точке росы (NWS): комфортно, ощутимо влажно, душно; шкала полукруга 0…25 °C. */
internal val DewColors = listOf(Color(0xFF8CCFE6), Color(0xFFF2D04B), Color(0xFFF29A3E))
private const val DEW_TOP_C = 25f
internal val DewBands = listOf(13f / DEW_TOP_C, 18f / DEW_TOP_C, 1f)

internal fun dewFraction(celsius: Double): Float = (celsius.toFloat() / DEW_TOP_C).coerceIn(0f, 1f)

/** Красный треугольник севера на кольце компаса. */
private val NorthMark = Color(0xFFE8584F)

/**
 * Компас: частые тонкие деления (каждые 3°, длиннее каждые 30°), буквы сторон света в кольце, север тёплой буквой и
 * красным треугольником на кольце. Сплошная стрелка через круг от стороны, откуда дует, наконечником туда, куда дует;
 * числа в центре нет (скорость написана в карточке «Сейчас»).
 */
@Composable
internal fun WindCompass(fromDegrees: Int, size: Dp, modifier: Modifier = Modifier) {
    val palette = LocalPogodaPalette.current
    val letters = stringArrayResource(R.array.compass_letters).toList()
    val measurer = rememberTextMeasurer()
    val north = goldInk()
    // Буквы сторон света крупные (Дима 22.11): растут вместе с размером компаса.
    val scale = (size.value / COMPASS_BASE_DP).coerceIn(1f, MAX_FONT_SCALE)
    val letterStyle = remember(palette, scale) { pogodaText(12f * scale, 700, color = palette.ink, lineHeight = 1f) }
    Canvas(modifier.size(size)) {
        val c = center
        val k = this.size.minDimension / 120f
        val r = this.size.minDimension / 2 - 2.dp.toPx()
        for (g in 0 until 360 step TICK_DEGREES) {
            val nearCardinal = (0 until 360 step 90).any { val d = Math.floorMod(g - it + 180, 360) - 180; kotlin.math.abs(d) < CARDINAL_GAP }
            if (nearCardinal) continue
            val major = g % 30 == 0
            val length = (if (major) 7f else 5f) * k
            rotate(g.toFloat(), c) {
                drawLine(
                    palette.ink.copy(alpha = if (major) 0.75f else 0.32f),
                    Offset(c.x, c.y - r),
                    Offset(c.x, c.y - r + length),
                    (if (major) 1.3f else 0.8f) * k,
                )
            }
        }
        // Север: красный треугольник на кольце.
        val tri = Path().apply {
            moveTo(c.x - 4f * k, c.y - r - 1f * k)
            lineTo(c.x + 4f * k, c.y - r - 1f * k)
            lineTo(c.x, c.y - r + 7f * k)
            close()
        }
        drawPath(tri, NorthMark)
        letters.take(4).forEachIndexed { i, letter ->
            val style = if (i == 0) letterStyle.copy(color = north) else letterStyle
            val layout = measurer.measure(letter, style)
            val radius = if (i == 0) r - 15f * k else r - 4f * k
            val a = Math.toRadians(i * 90.0)
            val at = Offset(c.x + (radius * sin(a)).toFloat(), c.y - (radius * cos(a)).toFloat())
            drawText(layout, topLeft = Offset(at.x - layout.size.width / 2f, at.y - layout.size.height / 2f))
        }
        // Стрелка кончается до букв: при южном и северном ветре она накрывала «С» (снимок 22.12.2026).
        val reach = r - 23f * k
        rotate(fromDegrees + 180f, c) {
            val width = 2.4f * k
            // Сплошная стрелка: хвост со стороны, откуда дует (внизу после поворота), наконечник вверху.
            drawLine(palette.ink, Offset(c.x, c.y + reach), Offset(c.x, c.y - reach + 6f * k), width, StrokeCap.Round)
            val head = Path().apply {
                moveTo(c.x, c.y - reach)
                lineTo(c.x - 5f * k, c.y - reach + 10f * k)
                lineTo(c.x + 5f * k, c.y - reach + 10f * k)
                close()
            }
            drawPath(head, palette.ink)
        }
    }
}

private const val COMPASS_BASE_DP = 120f
private const val MAX_FONT_SCALE = 1.5f
private const val TICK_DEGREES = 3
private const val CARDINAL_GAP = 9

/**
 * Круг суток из столбиков осадков (сверху полночь, по часовой), размер задаёт [modifier]: символ карточки «Сегодня»
 * справа от текста. Столбик часа наружу, длина по количеству, цвет дождя; прошедшие часы сплошные, прогноз контуром,
 * выбранный час [selected] шире, и на дуге суток стоит бегунок с тонкой светлой каймой (Дима 22.11: без белого и без
 * чёрного). Самый сильный час подписан у своего столбика (макет «Единый вид», доска 4). В центре время выбранного часа,
 * под ним его осадки и вероятность. Час выбирает [RainRingPicker] жестом вокруг круга, сам рисунок жестов не ловит.
 * Внутри дуга дня (золотая) и ночи (тёмно-синяя) с плавными рассветом и закатом через [sunriseHour] и [sunsetHour]
 * (доли часа; пусто в полярный день и ночь, тогда дуги нет); светлая кайма вдоль дуги держит её читаемой на тёмном
 * ночном небе.
 */
@Composable
internal fun RainRing(
    values: List<Double?>,
    selected: Int,
    nowIndex: Int?,
    sunriseHour: Double?,
    sunsetHour: Double?,
    valueText: (Double) -> String,
    dryText: String,
    unit: String,
    chanceText: String?,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPogodaPalette.current
    val measurer = rememberTextMeasurer()
    val timeStyle = remember(palette) { pogodaText(16f, 600, color = palette.ink, lineHeight = 1f, tabular = true) }
    val valueStyle = remember(palette) { pogodaText(12f, 500, color = palette.ink2, lineHeight = 1f, tabular = true) }
    val labelStyle = remember(palette) { pogodaText(12f, 600, color = palette.ink, lineHeight = 1f, tabular = true) }
    val hue = palette.hue(DataHue.Rain)
    val edge = palette.hueEdge(hue)
    val selectedValue = values.getOrNull(selected) ?: 0.0
    val amount = if (selectedValue > 0) "${valueText(selectedValue)} $unit" else dryText
    val info = listOfNotNull(amount, chanceText).joinToString(", ")
    val strongest = values.indices.filter { (values[it] ?: 0.0) > 0 }.maxByOrNull { values[it]!! }
    val strongestText = strongest?.let { "${valueText(values[it]!!)} $unit" }
    val description = "${hourClockText(selected)}, $info"
    Canvas(modifier.semantics { contentDescription = description }) {
        val c = center
        val k = this.size.minDimension / RING_SIDE
        val inner = RING_INNER * k
        val longest = RING_LONGEST * k
        if (sunriseHour != null && sunsetHour != null) dayArc(c, RING_ARC_RADIUS * k, RING_ARC_WIDTH * k, sunriseHour, sunsetHour)
        val max = maxOf(MIN_RING_MM, values.filterNotNull().maxOrNull() ?: 0.0)
        val line = 1.5f * k
        fun length(value: Double) = maxOf(3f * k, (value / max).toFloat() * longest)
        values.forEachIndexed { h, v ->
            val value = v ?: 0.0
            val angle = (h + 0.5f) * DEGREES_PER_HOUR
            val w = (if (h == selected) 4.6f else 2.8f) * k
            rotate(angle, c) {
                if (value <= 0) {
                    drawCircle(palette.ink.copy(alpha = 0.28f), (if (h == selected) 1.5f else 0.9f) * k, Offset(c.x, c.y - inner))
                } else {
                    val len = length(value)
                    val at = Offset(c.x - w / 2, c.y - inner - len)
                    if (nowIndex != null && h > nowIndex) {
                        drawRoundRect(
                            hue.to,
                            Offset(at.x + line / 2, at.y + line / 2),
                            Size(w - line, (len - line).coerceAtLeast(line)),
                            CornerRadius(w / 2 - line / 2),
                            style = Stroke(line),
                        )
                    } else {
                        val brush = Brush.verticalGradient(listOf(hue.from, hue.to), startY = at.y, endY = c.y - inner)
                        drawGlowBar(brush, hue.from, edge, at, Size(w, len))
                    }
                }
            }
        }
        val slider = ringPoint(c, RING_ARC_RADIUS * k, (selected + 0.5f) * DEGREES_PER_HOUR)
        val sliderColor = if (selectedValue > 0) hue.from else DryTone
        drawHalo(slider, sliderColor, SLIDER_RADIUS * 2.2f * k)
        drawCircle(sliderColor, SLIDER_RADIUS * k, slider)
        drawCircle(SliderEdge, SLIDER_RADIUS * k, slider, style = Stroke(SLIDER_EDGE * k))
        // Шрифт в dp, как само кольцо: при крупном шрифте системы текст вылезал за круг (то же значение есть в карточке).
        fun inDp(style: TextStyle) = style.copy(fontSize = style.fontSize.value.dp.toSp())
        val time = measurer.measure(hourClockText(selected), inDp(timeStyle))
        // Количество и вероятность в одну строку, пока она входит внутрь дуги; иначе двумя.
        val inside = 2 * (RING_ARC_RADIUS - RING_ARC_WIDTH) * k * RING_TEXT_SHARE
        val oneLine = measurer.measure(info, inDp(valueStyle))
        val lines = if (oneLine.size.width <= inside) listOf(oneLine) else listOfNotNull(amount, chanceText).map { measurer.measure(it, inDp(valueStyle)) }
        val gap = 4.dp.toPx()
        var y = c.y - (time.size.height + gap + lines.sumOf { it.size.height }) / 2
        drawText(time, topLeft = Offset(c.x - time.size.width / 2f, y))
        y += time.size.height + gap
        lines.forEach {
            drawText(it, topLeft = Offset(c.x - it.size.width / 2f, y))
            y += it.size.height
        }
        if (strongest != null && strongestText != null) {
            val text = measurer.measure(strongestText, inDp(labelStyle))
            val angle = (strongest + 0.5f) * DEGREES_PER_HOUR
            val end = ringPoint(c, inner + length(values[strongest]!!) + LABEL_GAP * k, angle)
            // Сбоку от круга подписи не хватает места по ширине: она встаёт выше конца столбика.
            val side = abs(sin(Math.toRadians(angle.toDouble()))).toFloat()
            val left = (end.x - text.size.width / 2f).coerceIn(0f, maxOf(0f, size.width - text.size.width))
            val top = (end.y - text.size.height / 2f - side * side * text.size.height).coerceIn(0f, size.height - text.size.height)
            drawText(text, topLeft = Offset(left, top))
        }
    }
}

internal const val HOURS = 24
internal const val DEGREES_PER_HOUR = 15f

/** Размеры круга в долях k (одна k = 1/[RING_SIDE] стороны): дуга суток, внутренний край и наибольшая длина столбиков;
 * по краям остаётся поле под подпись самого сильного часа. */
private const val RING_SIDE = 140f
private const val LABEL_GAP = 7f

/** Какую долю поперечника дуги может занять строка в центре. */
private const val RING_TEXT_SHARE = 0.92f
private const val RING_ARC_RADIUS = 39f
private const val RING_ARC_WIDTH = 3.4f
private const val RING_INNER = 45f
private const val RING_LONGEST = 13f

/** Бегунок на дуге: радиус и кайма в долях k, цвет сухого часа и светлая кайма (не белая рамка, Дима отверг). */
private const val SLIDER_RADIUS = 4.8f
private const val SLIDER_EDGE = 1.4f
private val DryTone = Color(0xFF8FA3C4)
private val SliderEdge = Color.White.copy(alpha = 0.75f)

/** Точка на окружности радиуса [r] вокруг [c], угол в градусах от верха по часовой. */
private fun ringPoint(c: Offset, r: Float, degrees: Float): Offset {
    val a = Math.toRadians(degrees.toDouble())
    return Offset(c.x + r * sin(a).toFloat(), c.y - r * cos(a).toFloat())
}

/** Наименьший верх шкалы круга, мм за час: слабый дождь не должен выглядеть ливнем. */
private const val MIN_RING_MM = 1.5

internal fun rainLevel(mmPerHour: Double): Int = io.github.dumahuch.pogodaapp.forecast.RainIntensity.ofMmPerHour(mmPerHour).ordinal

/**
 * Ночь, рассвет, день: тёмный индиго, персиковый, золотой (Дима 22.11: ночь должна выглядеть ночью, а не ясным небом);
 * переход занимает по два часа в каждую сторону от восхода и заката.
 */
private val NightTone = Color(0xFF3A4A96)
private val DawnTone = Color(0xFFEC9670)
private val DayTone = Color(0xFFF4B61E)
private const val TWILIGHT_HOURS = 2.0

/** Светлая кайма дуги: на тёмном небе отделяет индиго от фона, на светлом почти не видна. */
private val ArcEdge = Color.White.copy(alpha = 0.55f)

/** Дуга суток внутри круга: тёмно-синяя ночью, золотая днём, с плавными рассветом и закатом и светлой каймой. */
private fun DrawScope.dayArc(c: Offset, radius: Float, width: Float, sunrise: Double, sunset: Double) {
    fun f(hour: Double) = (hour / HOURS).coerceIn(0.0, 1.0).toFloat()
    val stops = listOf(
        0f to NightTone,
        f(sunrise - TWILIGHT_HOURS) to NightTone,
        f(sunrise) to DawnTone,
        f(sunrise + TWILIGHT_HOURS) to DayTone,
        f(sunset - TWILIGHT_HOURS) to DayTone,
        f(sunset) to DawnTone,
        f(sunset + TWILIGHT_HOURS) to NightTone,
        1f to NightTone,
    ).sortedBy { it.first }.toTypedArray()
    drawCircle(ArcEdge, radius, c, style = Stroke(width + 2.6f * (width / RING_ARC_WIDTH)))
    // Градиент по кругу начинается справа (3 часа): поворот на −90°, чтобы полночь была сверху.
    rotate(-90f, c) {
        drawCircle(Brush.sweepGradient(*stops, center = c), radius, c, style = Stroke(width))
    }
}

/**
 * Ветряк (Дима 22.11, вместо малого компаса в «Сейчас»): башня и три лопасти, лопасти крутятся, пока страница открыта.
 * Один оборот за 49 / скорость секунд (7 км/ч: 7 с, 30 км/ч: 1,6 с), не быстрее 0,6 с и не медленнее 20 с; при скорости
 * меньше 1 км/ч (штиль) и без скорости ветряк стоит. Если у телефона анимации выключены, лопасти не вращаются.
 */
@Composable
internal fun Windmill(speedKmh: Int?, size: Dp, modifier: Modifier = Modifier) {
    val palette = LocalPogodaPalette.current
    val moving = speedKmh != null && speedKmh >= 1
    val period = if (speedKmh != null && moving) (WINDMILL_TURN_SECONDS / speedKmh).coerceIn(WINDMILL_FASTEST_S, WINDMILL_SLOWEST_S) else WINDMILL_SLOWEST_S
    val transition = rememberInfiniteTransition(label = "windmill")
    // Угол читается только при выводе слоя лопастей: экран не пересобирается и не перерисовывается каждый кадр,
    // видеокарта лишь поворачивает готовую картинку (до 0.8.92 кадр ветра собирался заново 120 раз в секунду).
    val turn = transition.animateFloat(
        initialValue = 0f,
        targetValue = if (moving) 360f else 0f,
        animationSpec = infiniteRepeatable(tween((period * 1000).toInt(), easing = LinearEasing), RepeatMode.Restart),
        label = "windmillTurn",
    )
    val tower = palette.ink.copy(alpha = 0.38f)
    val hubColor = palette.ink
    val hue = palette.hue(DataHue.Wind)
    Box(modifier.size(size).semantics { contentDescription = speedKmh?.toString() ?: "" }) {
        Canvas(Modifier.matchParentSize()) {
            val k = this.size.minDimension / 100f
            val mast = Path().apply {
                moveTo(46f * k, 96f * k)
                lineTo(50f * k, 46f * k)
                lineTo(54f * k, 96f * k)
                close()
            }
            drawPath(mast, tower)
        }
        Canvas(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    rotationZ = turn.value
                    transformOrigin = WINDMILL_HUB
                },
        ) {
            val k = this.size.minDimension / 100f
            val hub = Offset(50f * k, 44f * k)
            val blade = Path().apply {
                moveTo(hub.x, hub.y)
                cubicTo(46f * k, 30f * k, 47f * k, 14f * k, 50f * k, 4f * k)
                cubicTo(53f * k, 14f * k, 54f * k, 30f * k, hub.x, hub.y)
                close()
            }
            val paint = Brush.linearGradient(listOf(hue.from, hue.to), start = hub, end = Offset(hub.x, 4f * k))
            for (i in 0 until 3) {
                rotate(i * 120f + 20f, hub) {
                    drawPath(blade, paint)
                    drawPath(blade, hue.to, style = Stroke(0.8f * k))
                }
            }
            drawCircle(hubColor, 4.5f * k, hub)
        }
    }
}

/** Ось ветряка в долях квадрата рисунка (50, 44 из 100): вокруг неё поворачивается слой лопастей. */
private val WINDMILL_HUB = TransformOrigin(0.5f, 0.44f)

private const val WINDMILL_TURN_SECONDS = 49f
private const val WINDMILL_FASTEST_S = 0.6f
private const val WINDMILL_SLOWEST_S = 20f
