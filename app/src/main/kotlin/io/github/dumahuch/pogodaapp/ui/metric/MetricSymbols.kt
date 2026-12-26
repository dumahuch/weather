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
import io.github.dumahuch.pogodaapp.ui.DataTone
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.PogodaPalette
import io.github.dumahuch.pogodaapp.ui.dataTone
import io.github.dumahuch.pogodaapp.ui.forecast.hourClockText
import io.github.dumahuch.pogodaapp.ui.pogodaText
import io.github.dumahuch.pogodaapp.ui.sunmoon.goldInk
import kotlin.math.cos
import kotlin.math.sin

/*
 * Рисунки страниц ветра, осадков и влажности (0.8.83, выбор Димы 22.11.2026): компас в духе Apple с выделенным
 * севером, круг суток из столбиков осадков с дугой дня и ночи внутри, полукруг ступеней точки росы.
 */

/** Сила осадков (AMS): слабые, умеренные, сильные. */
internal val RainColors = listOf(Color(0xFFA9D3F7), Color(0xFF6FA6EE), Color(0xFF4C78E0))

/** Контраст ступеней с карточкой при тёмном тексте: чем сильнее осадки, тем темнее. */
private val RainContrasts = listOf(DataTone.MARK_CONTRAST, 4.2f, 6f)

/** Цвета силы осадков под нынешнее небо: ночью прежние, днём их тёмные близнецы. */
internal fun PogodaPalette.rainColors(): List<Color> = RainColors.mapIndexed { i, color -> dataTone(color, RainContrasts[i]) }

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
 * справа от текста. Столбик часа наружу, длина по количеству, цвет по силе; прошедшие часы сплошные, прогноз контуром,
 * выбранный час [selected] шире, и на дуге суток стоит бегунок цвета его столбика с тонкой светлой каймой (Дима 22.11:
 * без белого и без чёрного). В центре время выбранного часа и его осадки. Час выбирает [RainRingPicker] жестом вокруг
 * круга, сам рисунок жестов не ловит. Внутри дуга дня (золотая) и ночи (тёмно-синяя) с плавными рассветом и закатом
 * через [sunriseHour] и [sunsetHour] (доли часа; пусто в полярный день и ночь, тогда дуги нет); светлая кайма вдоль
 * дуги держит её читаемой на тёмном ночном небе.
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
    val timeStyle = remember(palette) { pogodaText(22f, 500, color = palette.ink, lineHeight = 1f, tabular = true) }
    val valueStyle = remember(palette) { pogodaText(13f, 600, color = palette.ink2, lineHeight = 1f, tabular = true) }
    val rainColors = remember(palette) { palette.rainColors() }
    val selectedValue = values.getOrNull(selected) ?: 0.0
    val amount = if (selectedValue > 0) "${valueText(selectedValue)} $unit" else dryText
    val description = "${hourClockText(selected)}, $amount" + (chanceText?.let { ", $it" } ?: "")
    Canvas(modifier.semantics { contentDescription = description }) {
        val c = center
        val k = this.size.minDimension / 120f
        val inner = RING_INNER * k
        val longest = RING_LONGEST * k
        if (sunriseHour != null && sunsetHour != null) dayArc(c, RING_ARC_RADIUS * k, RING_ARC_WIDTH * k, sunriseHour, sunsetHour)
        val max = maxOf(MIN_RING_MM, values.filterNotNull().maxOrNull() ?: 0.0)
        val line = 1.5f * k
        values.forEachIndexed { h, v ->
            val value = v ?: 0.0
            val angle = (h + 0.5f) * DEGREES_PER_HOUR
            val w = (if (h == selected) 4.6f else 2.8f) * k
            rotate(angle, c) {
                if (value <= 0) {
                    drawCircle(palette.ink.copy(alpha = 0.28f), (if (h == selected) 1.5f else 0.9f) * k, Offset(c.x, c.y - inner))
                } else {
                    val len = maxOf(3f * k, (value / max).toFloat() * longest)
                    val color = rainColors[rainLevel(value)]
                    if (nowIndex != null && h > nowIndex) {
                        drawRoundRect(
                            color,
                            Offset(c.x - w / 2 + line / 2, c.y - inner - len + line / 2),
                            Size(w - line, (len - line).coerceAtLeast(line)),
                            CornerRadius(w / 2 - line / 2),
                            style = Stroke(line),
                        )
                    } else {
                        drawRoundRect(color, Offset(c.x - w / 2, c.y - inner - len), Size(w, len), CornerRadius(w / 2))
                    }
                }
            }
        }
        val slider = ringPoint(c, RING_ARC_RADIUS * k, (selected + 0.5f) * DEGREES_PER_HOUR)
        drawCircle(if (selectedValue > 0) rainColors[rainLevel(selectedValue)] else DryTone, SLIDER_RADIUS * k, slider)
        drawCircle(SliderEdge, SLIDER_RADIUS * k, slider, style = Stroke(SLIDER_EDGE * k))
        // Шрифт в dp, как само кольцо: при крупном шрифте системы текст вылезал за круг (то же значение есть на плитках).
        val small = valueStyle.copy(fontSize = valueStyle.fontSize.value.dp.toSp())
        val time = measurer.measure(hourClockText(selected), timeStyle.copy(fontSize = timeStyle.fontSize.value.dp.toSp()))
        val main = measurer.measure(amount, small)
        // Вероятность часа под значением (Дима 22.11: отдельный график по часам убран, вероятность переехала в круг).
        val chance = chanceText?.let { measurer.measure(it, small) }
        val gap = 6.dp.toPx()
        val total = time.size.height + gap + main.size.height + (chance?.let { it.size.height + gap / 2 } ?: 0f)
        var y = c.y - total / 2
        drawText(time, topLeft = Offset(c.x - time.size.width / 2f, y))
        y += time.size.height + gap
        drawText(main, topLeft = Offset(c.x - main.size.width / 2f, y))
        if (chance != null) {
            y += main.size.height + gap / 2
            drawText(chance, topLeft = Offset(c.x - chance.size.width / 2f, y))
        }
    }
}

internal const val HOURS = 24
internal const val DEGREES_PER_HOUR = 15f

/** Размеры круга в долях k (одна k = 1/120 стороны): дуга суток, внутренний край и наибольшая длина столбиков. */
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
    val ink = palette.ink
    Box(modifier.size(size).semantics { contentDescription = speedKmh?.toString() ?: "" }) {
        Canvas(Modifier.matchParentSize()) {
            val k = this.size.minDimension / 100f
            val tower = Path().apply {
                moveTo(47f * k, 96f * k)
                lineTo(50f * k, 48f * k)
                lineTo(53f * k, 96f * k)
                close()
            }
            drawPath(tower, ink)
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
            for (i in 0 until 3) rotate(i * 120f + 20f, hub) { drawPath(blade, ink) }
            drawCircle(ink, 4.5f * k, hub)
        }
    }
}

/** Ось ветряка в долях квадрата рисунка (50, 44 из 100): вокруг неё поворачивается слой лопастей. */
private val WINDMILL_HUB = TransformOrigin(0.5f, 0.44f)

private const val WINDMILL_TURN_SECONDS = 49f
private const val WINDMILL_FASTEST_S = 0.6f
private const val WINDMILL_SLOWEST_S = 20f
