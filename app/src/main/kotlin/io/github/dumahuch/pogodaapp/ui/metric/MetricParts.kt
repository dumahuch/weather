package io.github.dumahuch.pogodaapp.ui.metric

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.ui.DataHue
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.drawHalo
import io.github.dumahuch.pogodaapp.ui.hue

/*
 * Общие части страниц ветра, осадков и влажности: форма карточки, стрелка ветра, шкалы Бофорта и видимости.
 */

internal val CardShape = RoundedCornerShape(24.dp)

/**
 * Стрелка ветра со стороной [side] в центре области рисования: показывает, куда дует (направление «откуда» плюс 180°),
 * тонкая линия с открытым наконечником.
 */
internal fun DrawScope.drawWindArrow(fromDegrees: Int, color: Color, side: Float, at: Offset = center) {
    val unit = side / 24f
    val width = 1.9f * unit
    rotate(fromDegrees + 180f, at) {
        drawLine(color, Offset(at.x, at.y + 8f * unit), Offset(at.x, at.y - 8f * unit), width, StrokeCap.Round)
        val head = Path().apply {
            moveTo(at.x - 4.5f * unit, at.y - 3.5f * unit)
            lineTo(at.x, at.y - 8f * unit)
            lineTo(at.x + 4.5f * unit, at.y - 3.5f * unit)
        }
        drawPath(head, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun WindArrow(fromDegrees: Int, size: Dp, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) { drawWindArrow(fromDegrees, color, this.size.minDimension) }
}

/** Ступени Бофорта 0…12 от бирюзового спокойного к тёмно-красному урагану (макет «Единый вид», доска 4). */
internal val BeaufortColors = listOf(
    0xFF2B8FA3, 0xFF2B8FA3, 0xFF2B8FA3, 0xFF2F8C98, 0xFF4F8F7E, 0xFF7F9360, 0xFFB3963F,
    0xFFE08F33, 0xFFEC7A36, 0xFFE5524A, 0xFFD4413F, 0xFFB83040, 0xFF9A2A4A,
).map { Color(it) }

/**
 * Две подписи над шкалой с серединами [first] и [second] (первая левее) и ширинами: не налезают друг на друга и не
 * выходят за край [total]. Возвращает левые края.
 */
internal fun separateLabels(first: Float, firstWidth: Float, second: Float, secondWidth: Float, gap: Float, total: Float): Pair<Float, Float> {
    var left = (first - firstWidth / 2).coerceIn(0f, maxOf(0f, total - firstWidth))
    var right = (second - secondWidth / 2).coerceIn(0f, maxOf(0f, total - secondWidth))
    if (right < left + firstWidth + gap) {
        right = minOf(left + firstWidth + gap, maxOf(0f, total - secondWidth))
        left = minOf(left, maxOf(0f, right - gap - firstWidth))
    }
    return left to right
}

/**
 * Шкала Бофорта из 13 ступеней от штиля до урагана: название слева над полоской, закрашено до ступени «сейчас»,
 * дальше бледно. «Сейчас» белым кругом с цветом ступени, порывы кольцом, подписи над ними; концы шкалы подписаны ниже.
 */
@Composable
internal fun BeaufortScale(step: Int, gustStep: Int?, nowLabel: String) {
    val palette = LocalPogodaPalette.current
    val gust = gustStep?.takeIf { it != step }
    // Для чтения с экрана: где стоит метка «сейчас» и порывы (на полоске это видно только глазами).
    val names = stringArrayResource(R.array.beaufort_names)
    val gusts = stringResource(R.string.metric_marker_gusts)
    val description = buildString {
        append(stringResource(R.string.metric_beaufort)).append(": ").append(nowLabel).append(' ').append(step).append(", ").append(names.getOrElse(step) { "" })
        if (gust != null) append("; ").append(gusts).append(' ').append(gust).append(", ").append(names.getOrElse(gust) { "" })
    }
    val measurer = rememberTextMeasurer()
    val nowStyle = TextRole.captionStrong(palette.ink)
    val gustStyle = TextRole.caption(palette.ink2)
    Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description }) {
        Text(stringResource(R.string.metric_beaufort), style = TextRole.cardTitle(palette.ink2))
        Canvas(Modifier.fillMaxWidth().height(34.dp)) {
            val gap = 2.dp.toPx()
            val segment = size.width / BeaufortColors.size
            val barTop = size.height - 12.dp.toPx()
            val thick = 7.dp.toPx()
            BeaufortColors.forEachIndexed { i, color ->
                val at = Offset(i * segment + gap / 2, barTop)
                drawRoundRect(color.copy(alpha = if (i <= step) 1f else 0.38f), at, Size(segment - gap, thick), CornerRadius(thick / 2))
            }
            val middle = barTop + thick / 2
            val now = Offset((step + 0.5f) * segment, middle)
            drawHalo(now, BeaufortColors[step], 14.dp.toPx())
            drawCircle(Color.White, 7.dp.toPx(), now)
            drawCircle(BeaufortColors[step], 4.5.dp.toPx(), now)
            val nowText = measurer.measure(nowLabel, nowStyle)
            if (gust == null) {
                drawText(nowText, topLeft = Offset((now.x - nowText.size.width / 2).coerceIn(0f, size.width - nowText.size.width), 0f))
            } else {
                val at = Offset((gust + 0.5f) * segment, middle)
                drawCircle(palette.ink, 5.dp.toPx(), at, style = Stroke(1.8.dp.toPx()))
                val gustText = measurer.measure(gusts, gustStyle)
                val (left, right) = if (now.x <= at.x) {
                    separateLabels(now.x, nowText.size.width.toFloat(), at.x, gustText.size.width.toFloat(), 6.dp.toPx(), size.width)
                } else {
                    separateLabels(at.x, gustText.size.width.toFloat(), now.x, nowText.size.width.toFloat(), 6.dp.toPx(), size.width)
                        .let { it.second to it.first }
                }
                drawText(nowText, topLeft = Offset(left, 0f))
                drawText(gustText, topLeft = Offset(right, 0f))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
            Text(stringResource(R.string.metric_calm), style = TextRole.caption(palette.ink2), modifier = Modifier.weight(1f))
            Text(stringResource(R.string.metric_hurricane), style = TextRole.caption(palette.ink2))
        }
    }
}

/** Шкала видимости из шести ступеней Met Office, точка на нынешней; подписи концов ниже. Цвет влажности переходом. */
@Composable
internal fun VisibilityScale(level: Int, levels: Int) {
    val palette = LocalPogodaPalette.current
    val hue = palette.hue(DataHue.Humidity)
    // Для чтения с экрана: номер ступени (слово и расстояние стоят в тексте над шкалой).
    val description = stringResource(R.string.a11y_scale_step, level + 1, levels)
    Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description }) {
        Canvas(Modifier.fillMaxWidth().height(14.dp)) {
            val gap = 2.dp.toPx()
            val segment = size.width / levels
            val y = size.height / 2
            for (i in 0 until levels) {
                val color = lerp(hue.from, hue.to, i / (levels - 1f))
                drawRoundRect(
                    color.copy(alpha = if (i <= level) 1f else 0.3f),
                    Offset(i * segment + gap / 2, y - 4.dp.toPx()),
                    Size(segment - gap, 8.dp.toPx()),
                    CornerRadius(4.dp.toPx()),
                )
            }
            val at = Offset((level + 0.5f) * segment, y)
            val color = lerp(hue.from, hue.to, level / (levels - 1f))
            drawHalo(at, color, 12.dp.toPx())
            drawCircle(Color.White, 6.5.dp.toPx(), at)
            drawCircle(color, 4.dp.toPx(), at)
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text(stringResource(R.string.metric_vis_fog), style = TextRole.caption(palette.ink2), modifier = Modifier.weight(1f))
            Text(stringResource(R.string.metric_vis_far), style = TextRole.caption(palette.ink2))
        }
    }
}
