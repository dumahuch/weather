package io.github.dumahuch.pogodaapp.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import io.github.dumahuch.pogodaapp.home.HourWater
import io.github.dumahuch.pogodaapp.ui.DataHue
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.drawGlowPath
import io.github.dumahuch.pogodaapp.ui.pogodaText
import io.github.dumahuch.pogodaapp.weather.HourPoint
import io.github.dumahuch.pogodaapp.weather.HourSnow

/** Цвета воды: заливка и линия по поверхности. */
private class WaterTone(val fill: Color, val line: Color)

/**
 * Осадки водой у дна карточки (макет, доска 1). Уровень держит светящаяся линия по поверхности, заливка гаснет ко дну и
 * к краям дождя, поэтому у открытого часа нет прямого среза (Дима 16.12 и 27.12.2026). Количество стоит над каждым
 * мокрым часом, шкалы нет. Снег лиловым слоем лежит над дождём; час только со снегом целиком лиловый. Высоты и подписи
 * считает [HourWater]. [lead]: насколько вода первого часа заходит левее ленты, до самого края карточки.
 */
@Composable
internal fun WaterLayer(
    hours: List<HourPoint>,
    labels: List<String?>,
    lead: Dp,
    modifier: Modifier,
    stretch: Float = 1f,
    textScale: Float = 1f,
    columnWidth: Dp = HourColumnWidth * stretch,
) {
    val spells = remember(hours) { HourWater.spells(hours) }
    if (spells.isEmpty()) return
    val palette = LocalPogodaPalette.current
    val measurer = rememberTextMeasurer()
    val labelStyle = remember(palette, textScale) { pogodaText(12f * textScale, 600, color = palette.ink, lineHeight = 1f, tabular = true) }
    val total = remember(hours) { hours.map { HourWater.height(it) } }
    val rain = remember(hours) {
        hours.indices.map { i ->
            val hour = hours[i]
            if (HourSnow.share(hour.precipitationMm, hour.snowfallCm) <= 0.0) return@map total[i]
            val mm = HourSnow.rainMm(hour.precipitationMm, hour.snowfallCm)
            if (mm < MIN_RAIN_MM) 0f else minOf(HourWater.height(mm), total[i])
        }
    }
    val smoke = palette.smoke.coerceIn(0f, 1f)
    val water = WaterTone(lerp(DataHue.Rain.day.from, DataHue.Rain.night.to, smoke), lerp(DataHue.Rain.day.to, DataHue.Rain.night.from, smoke))
    val snow = WaterTone(lerp(SnowFillOnLight, SnowFillOnDark, smoke), lerp(SnowEdgeOnLight, SnowEdgeOnDark, smoke))
    Canvas(modifier) {
        val unit = density * stretch
        val width = columnWidth.toPx()
        val bottom = size.height
        for (spell in spells) drawSpell(Wave(spell, total, rain, width, unit, bottom, lead.toPx(), size.width), water, snow)
        // Слева направо; подпись, которая налезла бы на соседнюю (крупный шрифт), пропускается.
        var free = -lead.toPx()
        for (i in spells.flatten()) {
            val label = labels[i] ?: continue
            val text = measurer.measure(label, labelStyle, softWrap = false, maxLines = 1)
            val left = i * width + (width - text.size.width) / 2
            if (left < free) continue
            drawText(text, topLeft = Offset(left, bottom - total[i] * unit - text.size.height - LABEL_GAP * unit))
            free = left + text.size.width + LABEL_GAP * unit
        }
    }
}

/**
 * Один дождь на ленте: от середины сухого часа до него до середины сухого часа после, а у края ленты до края карточки.
 * Все размеры в пикселях; высоты [total] и [rain] в единицах колонки.
 */
private class Wave(
    val hours: IntRange,
    private val total: List<Float>,
    private val rain: List<Float>,
    private val width: Float,
    val unit: Float,
    val bottom: Float,
    lead: Float,
    stripWidth: Float,
) {
    private val atStart = hours.first == 0
    private val atEnd = hours.last == total.lastIndex
    val left = if (atStart) -lead else x(hours.first - 1)
    val right = if (atEnd) stripWidth + lead else x(hours.last + 1)

    /** Где кончается затухание у краёв: у начала карточки коротко, у начала дождя почти до середины первого часа. */
    val solidFrom = if (atStart) left + CARD_EDGE_FADE * unit else x(hours.first) - width * SPELL_EDGE
    val solidTo = if (atEnd) right - CARD_EDGE_FADE * unit else x(hours.last) + width * SPELL_EDGE

    val hasSnow = hours.any { total[it] > rain[it] }
    val totalTop get() = bottom - hours.maxOf { total[it] } * unit
    val rainTop get() = bottom - hours.maxOf { rain[it] } * unit

    fun x(index: Int) = index * width + width / 2

    /** Час со снегом: [total] выше дождя. */
    fun snowy(index: Int) = total[index] > rain[index]

    private fun y(heights: List<Float>, index: Int) = bottom - (if (index in hours) heights[index] else 0f) * unit

    /** Точки поверхности слева направо: края отрезка и середины часов. */
    private fun points(heights: List<Float>): List<Offset> = buildList {
        add(Offset(left, if (atStart) y(heights, hours.first) else bottom))
        for (i in hours) add(Offset(x(i), y(heights, i)))
        add(Offset(right, if (atEnd) y(heights, hours.last) else bottom))
    }

    private fun Path.wave(points: List<Offset>) {
        for (i in 1 until points.size) {
            val from = points[i - 1]
            val to = points[i]
            val middle = (from.x + to.x) / 2
            cubicTo(middle, from.y, middle, to.y, to.x, to.y)
        }
    }

    private fun surface(heights: List<Float>) = Path().apply {
        val points = points(heights)
        moveTo(points[0].x, points[0].y)
        wave(points)
    }

    val rainSurface get() = surface(rain)
    val totalSurface get() = surface(total)

    val rainBody get() = surface(rain).apply {
        lineTo(right, bottom)
        lineTo(left, bottom)
        close()
    }

    /** Слой снега: между поверхностью дождя и общей поверхностью. */
    val snowBody get() = surface(total).apply {
        val back = points(rain).asReversed()
        lineTo(back[0].x, back[0].y)
        wave(back)
        close()
    }
}

private fun DrawScope.drawSpell(wave: Wave, water: WaterTone, snow: WaterTone) {
    fun fading(color: Color, top: Float) = Brush.verticalGradient(
        0f to color.copy(alpha = color.alpha * FILL_TOP),
        FILL_MIDDLE_AT to color.copy(alpha = color.alpha * FILL_MIDDLE),
        1f to color.copy(alpha = 0f),
        startY = minOf(top, wave.bottom - 1f),
        endY = wave.bottom,
    )
    val line = LINE_DP * wave.unit
    // Слой нужен, чтобы края погасли у всего нарисованного вместе.
    drawContext.canvas.saveLayer(Rect(wave.left, wave.totalTop - line * GLOW_ROOM, wave.right, wave.bottom), Paint())
    if (wave.hasSnow) drawPath(wave.snowBody, fading(snow.fill, wave.totalTop))
    drawPath(wave.rainBody, fading(water.fill, wave.rainTop))
    // Линия только над водой: у самого дна (сухая середина соседнего часа) она не нужна.
    clipRect(left = wave.left, right = wave.right, bottom = wave.bottom - line * 0.75f) {
        drawGlowPath(wave.rainSurface, water.line, line)
        if (wave.hasSnow) drawGlowPath(wave.totalSurface, snowLine(wave, snow.line), line)
    }
    val span = wave.right - wave.left
    drawRect(
        Brush.horizontalGradient(
            0f to Color.Transparent,
            ((wave.solidFrom - wave.left) / span).coerceIn(0f, 0.5f) to Color.Black,
            ((wave.solidTo - wave.left) / span).coerceIn(0.5f, 1f) to Color.Black,
            1f to Color.Transparent,
            startX = wave.left,
            endX = wave.right,
        ),
        topLeft = Offset(wave.left, 0f),
        size = Size(span, wave.bottom),
        blendMode = BlendMode.DstIn,
    )
    drawContext.canvas.restore()
}

/** Линия снега видна только там, где есть снег: между часами она плавно появляется и гаснет. */
private fun snowLine(wave: Wave, color: Color): Brush {
    val clear = color.copy(alpha = 0f)
    val span = wave.right - wave.left
    val stops = wave.hours.map { ((wave.x(it) - wave.left) / span).coerceIn(0f, 1f) to if (wave.snowy(it)) color else clear }
    val ends = listOf(0f to stops.first().second) + stops + (1f to stops.last().second)
    return Brush.horizontalGradient(colorStops = ends.toTypedArray(), startX = wave.left, endX = wave.right)
}

/** Плотность заливки у поверхности, на [FILL_MIDDLE_AT] высоты и у дна (0). */
private const val FILL_TOP = 0.85f
private const val FILL_MIDDLE = 0.42f
private const val FILL_MIDDLE_AT = 0.55f

private const val LINE_DP = 2f

/** Сколько толщин линии над водой занимает её свечение. */
private const val GLOW_ROOM = 3f

/** Просвет между водой и числом над ней и между соседними числами. */
private const val LABEL_GAP = 4f

/** Затухание воды у края карточки и у края дождя (в долях колонки от середины крайнего часа). */
private const val CARD_EDGE_FADE = 28f
private const val SPELL_EDGE = 0.15f

/** Дождь в смешанном часе меньше этого (мм) не рисуется отдельно от снега: иначе тонкая синяя полоска мешала бы снегу. */
private const val MIN_RAIN_MM = 0.05

/** Снег на ленте: светлый лилово-белый на тёмном небе, насыщенный лиловый на светлом, чтобы не сливался с водой и стеклом. */
private val SnowFillOnDark = Color(0xFFE6EAFF)
private val SnowFillOnLight = Color(0xFF8C97D6)
private val SnowEdgeOnDark = Color.White
private val SnowEdgeOnLight = Color(0xFF3E4A9A)
