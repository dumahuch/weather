package io.github.dumahuch.pogodaapp.ui.components

import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import io.github.dumahuch.pogodaapp.sky.SnowDriftShape
import java.util.Random

/** Ниже этой высоты (dp) сугроб не рисуется совсем: он ещё полностью прозрачный. */
private const val MIN_VISIBLE_DP = 0.05f

/** Шаг по ширине карточки, на котором строится верх сугроба, и отступ от края, где он начинается (dp). */
private const val STEP_DP = 2.0
private const val EDGE_DP = 3.0

/** Насколько основание уходит вниз за кромку карточки, чтобы не было щели (dp). */
private const val SINK_DP = 1.5f

private const val RIM_WIDTH_DP = 1.1f
private const val RIM_LIFT_DP = 0.4
private const val GRAINS = 90
private const val GRAIN_EDGE_DP = 14.0
private const val SPECKS = 10

/** Верх тела сугроба берёт оттенок неба (доля цвета стекла), низ голубоватый. */
private const val TOP_TINT = 0.12f
private const val BOTTOM_TINT = 0.15f
private val TOP_SNOW = Color.White
private val BOTTOM_SNOW = Color(0xFFB8C8E0)

private var nextSeed = 1

/**
 * Снег на карточках: высота сугроба [level] (dp, 0 без снега), ветер [windMs] и сторона, куда он дует ([lean]: +1 вправо,
 * −1 влево, 0 вдоль экрана), часы осадков [clock] для снежной пыли с гребня (не число, пока часы стоят) и прилипшие снежинки.
 */
@Stable
class SnowOnCards(
    val level: State<Float>,
    val windMs: Double,
    val lean: Double,
    val clock: State<Double>,
    /** Сколько снежинок прилипло к стеклу (0…1), см. [glassFlakes]. */
    val stuck: State<Float>,
) {
    /** Перекос со знаком: больше нуля сугроб выше справа. */
    val skew: Double get() = lean * SnowDriftShape.windSkew(windMs)
}

/**
 * Сугроб на верхней кромке карточки ([SnowOnCards]). Рисуется позади карточки и вне её границ: над верхней кромкой и козырьком
 * за подветренный край. У кнопок и нижней панели [maxShare] ограничивает высоту долей высоты элемента (у карточек без
 * ограничения), чтобы маленькая кнопка не тонула в снегу; у них сугроб ровный, без козырька и пыли.
 */
internal fun Modifier.snowDrift(shape: Shape, snow: SnowOnCards?, tint: Color, maxShare: Float = Float.MAX_VALUE): Modifier =
    if (snow == null) this else this then SnowDriftElement(shape, snow, tint, maxShare)

private class SnowDriftElement(val shape: Shape, val snow: SnowOnCards, val tint: Color, val maxShare: Float) :
    ModifierNodeElement<SnowDriftNode>() {
    override fun create() = SnowDriftNode(shape, snow, tint, maxShare)

    override fun update(node: SnowDriftNode) = node.update(shape, snow, tint, maxShare)

    override fun equals(other: Any?): Boolean =
        other is SnowDriftElement && other.shape == shape && other.snow === snow && other.tint == tint && other.maxShare == maxShare

    override fun hashCode(): Int =
        ((shape.hashCode() * 31 + System.identityHashCode(snow)) * 31 + tint.hashCode()) * 31 + maxShare.hashCode()

    override fun InspectorInfo.inspectableProperties() {
        name = "snowDrift"
    }
}

private class SnowDriftNode(
    private var shape: Shape,
    private var snow: SnowOnCards,
    private var tint: Color,
    private var maxShare: Float,
) : Modifier.Node(), DrawModifierNode {

    /** Свой у каждой карточки: соседние сугробы не должны быть одинаковыми. */
    private val seed = nextSeed++

    /** Пылинки с гребня: место на гребне (dp от подветренного края), скорости, радиус, фаза; свои у каждой карточки. */
    private val dust = Random(seed * DUST_SEED.toLong()).let { random ->
        List(DUST_GRAINS) {
            Dust(
                from = random.nextDouble() * DUST_SPAN_DP,
                vx = DUST_VX_MIN + random.nextDouble() * (DUST_VX_MAX - DUST_VX_MIN),
                vy = DUST_VY_MIN + random.nextDouble() * (DUST_VY_MAX - DUST_VY_MIN),
                radius = DUST_R_MIN + random.nextDouble() * (DUST_R_MAX - DUST_R_MIN),
                phase = random.nextDouble(),
            )
        }
    }

    fun update(shape: Shape, snow: SnowOnCards, tint: Color, maxShare: Float) {
        this.shape = shape
        this.snow = snow
        this.tint = tint
        this.maxShare = maxShare
        invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        val card = maxShare == Float.MAX_VALUE
        val height = minOf(snow.level.value, size.height / density * maxShare)
        if (height >= MIN_VISIBLE_DP && size.width > 0f) {
            val skew = if (card) snow.skew else 0.0
            // Подветренная сторона рисуется справа; ветер влево зеркалит сугроб.
            if (skew < 0) {
                scale(-1f, 1f, Offset(size.width / 2f, 0f)) { drawDrift(height, -skew, card) }
            } else {
                drawDrift(height, skew, card)
            }
        }
        drawContent()
    }

    private fun DrawScope.drawDrift(heightDp: Float, skew: Double, card: Boolean) {
        val px = density
        val width = size.width / px.toDouble()
        val radius = topRadiusDp(shape.createOutline(size, layoutDirection, this), px)
        val h = heightDp.toDouble()
        fun base(x: Double) = SnowDriftShape.edgeDrop(x, width, radius)
        fun top(x: Double) = base(x) - h * SnowDriftShape.share(x, width, seed, skew)
        val last = width - EDGE_DP
        val cornice = if (card) SnowDriftShape.corniceDp(h, skew, snow.windMs) else 0.0

        val body = Path()
        val rim = Path()
        var x = EDGE_DP
        body.moveTo((x * px).toFloat(), ((base(x) + SINK_DP) * px).toFloat())
        while (x <= last) {
            val y = top(x)
            body.lineTo((x * px).toFloat(), (y * px).toFloat())
            val lifted = Offset((x * px).toFloat(), ((y - RIM_LIFT_DP) * px).toFloat())
            if (x == EDGE_DP) rim.moveTo(lifted.x, lifted.y) else rim.lineTo(lifted.x, lifted.y)
            x += STEP_DP
        }
        x -= STEP_DP
        if (cornice >= MIN_CORNICE_DP) {
            // Козырёк: гребень выходит за подветренный край и свисает, снизу возвращается к кромке карточки.
            val crest = top(x)
            val tipX = width + cornice
            val tipY = crest + cornice * CORNICE_DROOP
            body.quadraticTo(((width + cornice * 0.6) * px).toFloat(), ((crest - h * 0.04) * px).toFloat(), (tipX * px).toFloat(), (tipY * px).toFloat())
            rim.quadraticTo(((width + cornice * 0.6) * px).toFloat(), ((crest - h * 0.04 - RIM_LIFT_DP) * px).toFloat(), (tipX * px).toFloat(), ((tipY - RIM_LIFT_DP) * px).toFloat())
            val under = maxOf(CORNICE_MIN_THICK_DP, h * CORNICE_THICK)
            body.quadraticTo((width * px).toFloat(), ((tipY + under) * px).toFloat(), (x * px).toFloat(), ((base(x) + SINK_DP) * px).toFloat())
        }
        while (x >= EDGE_DP) {
            body.lineTo((x * px).toFloat(), ((base(x) + SINK_DP) * px).toFloat())
            x -= STEP_DP
        }
        body.close()

        val sky = tint.copy(alpha = 1f)
        val brush = Brush.verticalGradient(
            0f to lerp(TOP_SNOW, sky, TOP_TINT),
            1f to lerp(BOTTOM_SNOW, sky, BOTTOM_TINT),
            startY = (-h * px).toFloat(),
            endY = SINK_DP * px,
        )
        // Молодой сугроб проявляется из прозрачного, кромка тоньше самого сугроба.
        val fade = SnowDriftShape.visibility(h).toFloat()
        drawPath(body, brush, alpha = fade)
        val rimWidth = minOf(RIM_WIDTH_DP, heightDp) * px
        drawPath(rim, Color.White.copy(alpha = 0.9f * fade), style = Stroke(width = rimWidth, cap = StrokeCap.Round))
        drawGrain(h, width, px, fade, ::top)
        if (card) drawDust(h, width, px, fade, ::top)
    }

    /**
     * Снежная пыль: при ветре от 4–5 м/с с гребня у подветренного края срываются крупинки и улетают за кромку, поднимаясь и
     * опускаясь. Часы читаются только тогда, поэтому без пыли карточка не перерисовывается каждый кадр.
     */
    private fun DrawScope.drawDust(h: Double, width: Double, px: Float, fade: Float, top: (Double) -> Double) {
        val strength = SnowDriftShape.powder(snow.windMs)
        if (strength <= 0.0 || h < DUST_MIN_DP) return
        val t = snow.clock.value
        if (!t.isFinite()) return
        val speed = snow.windMs / DUST_REF_MS
        for (grain in dust) {
            val age = ((t / DUST_LIFE + grain.phase) % 1.0) * DUST_LIFE
            val x0 = width - EDGE_DP - grain.from
            val x = x0 + grain.vx * speed * age
            val y = top(x0) - grain.vy * age + DUST_FALL * age * age
            val life = 1 - age / DUST_LIFE
            val alpha = (DUST_ALPHA * strength * fade * life * minOf(1.0, age * DUST_FADE_IN)).toFloat()
            drawCircle(Color.White.copy(alpha = alpha), (grain.radius * px).toFloat(), Offset((x * px).toFloat(), (y * px).toFloat()))
        }
    }

    /** Зерно: тёмные и светлые крупинки внутри сугроба и несколько ярких искорок. */
    private fun DrawScope.drawGrain(h: Double, width: Double, px: Float, fade: Float, top: (Double) -> Double) {
        val random = Random(seed * GRAIN_SEED.toLong() + 1)
        val edge = minOf(GRAIN_EDGE_DP, width / 4)
        repeat(GRAINS) {
            val x = edge + random.nextDouble() * (width - 2 * edge)
            val y = top(x) + random.nextDouble() * h * SnowDriftShape.taper(x, width)
            val alpha = (0.12f + random.nextFloat() * 0.18f) * fade
            val color = if (random.nextBoolean()) Color(0xFF96ACCC).copy(alpha = alpha) else Color.White.copy(alpha = alpha * 2)
            drawCircle(color, (0.5f + random.nextFloat() * 0.5f) * px, Offset((x * px).toFloat(), (y * px).toFloat()))
        }
        if (h <= SPECK_MIN_DP) return
        // Искорки тоже проявляются постепенно, начиная с SPECK_MIN_DP.
        val speck = 0.8f * SnowDriftShape.visibility(h - SPECK_MIN_DP).toFloat()
        repeat(SPECKS) {
            val x = edge + random.nextDouble() * (width - 2 * edge)
            val y = top(x) + random.nextDouble() * h * SPECK_DEPTH
            drawCircle(Color.White.copy(alpha = speck), 0.9f * px, Offset((x * px).toFloat(), (y * px).toFloat()))
        }
    }

    private fun topRadiusDp(outline: Outline, px: Float): Double = when (outline) {
        is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x / px.toDouble()
        else -> 0.0
    }
}

private class Dust(val from: Double, val vx: Double, val vy: Double, val radius: Double, val phase: Double)

private const val GRAIN_SEED = 7919

/** Козырёк: короче этого (dp) не рисуется; насколько свисает кончик (доля выноса) и толщина снизу (доля высоты, не тоньше dp). */
private const val MIN_CORNICE_DP = 0.8
private const val CORNICE_DROOP = 0.35
private const val CORNICE_THICK = 0.3
private const val CORNICE_MIN_THICK_DP = 1.5

/** Пыль: число крупинок, откуда с гребня (dp от края), скорости (dp/с при ветре [DUST_REF_MS]), размер, жизнь (с). */
private const val DUST_SEED = 6151
private const val DUST_GRAINS = 16
private const val DUST_SPAN_DP = 40.0
private const val DUST_VX_MIN = 35.0
private const val DUST_VX_MAX = 80.0
private const val DUST_VY_MIN = 4.0
private const val DUST_VY_MAX = 14.0
private const val DUST_R_MIN = 0.5
private const val DUST_R_MAX = 1.3
private const val DUST_LIFE = 1.4
private const val DUST_FALL = 9.0
private const val DUST_REF_MS = 7.0
private const val DUST_ALPHA = 0.8
private const val DUST_FADE_IN = 8.0
private const val DUST_MIN_DP = 3.0
private const val SPECK_MIN_DP = 3.0
private const val SPECK_DEPTH = 0.8
