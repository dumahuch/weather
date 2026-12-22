package io.github.dumahuch.pogodaapp.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.map.RainPalette
import io.github.dumahuch.pogodaapp.map.TemperatureField
import io.github.dumahuch.pogodaapp.map.WindField
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.components.LocalGlass
import io.github.dumahuch.pogodaapp.ui.components.glassButton
import io.github.dumahuch.pogodaapp.ui.pogodaText
import java.text.NumberFormat
import kotlin.math.roundToInt

/** Легенда слоя: дождь, температура или ветер. */
@Composable
internal fun MapLegend(layer: MapLayer, modifier: Modifier = Modifier, horizontal: Boolean = false) {
    val locale = LocalLocale.current.platformLocale
    val number = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    when (layer) {
        MapLayer.CloudsAndRain, MapLayer.RainOnly -> RainLegend(modifier, horizontal)
        MapLayer.Temperature -> {
            val min = TemperatureField.LegendMin
            val max = TemperatureField.LegendMax
            val colors = remember {
                List(LEGEND_SAMPLES) { k -> Color(0xFF000000.toInt() or TemperatureField.colorOf(max - (max - min) * k / (LEGEND_SAMPLES - 1))) }
            }
            val marks = remember(number) {
                TemperatureField.LegendValues.map { number.format(it) to ((it - min) / (max - min)).toFloat() }
            }
            ScaleLegend(colors, marks, stringResource(R.string.map_legend_unit_temperature), LegendTallHeight, modifier, horizontal)
        }
        MapLayer.Wind -> {
            val colors = remember {
                List(LEGEND_SAMPLES) { k -> Color(0xFF000000.toInt() or WindField.colorOf(WindField.LEGEND_MAX * (1 - k.toDouble() / (LEGEND_SAMPLES - 1)))) }
            }
            val marks = remember(number) { WindField.LegendValues.map { number.format(it) to (it / WindField.LEGEND_MAX).toFloat() } }
            ScaleLegend(colors, marks, stringResource(R.string.map_legend_unit_wind), LegendHeight, modifier, horizontal)
        }
    }
}

/** Легенда дождя: полоса цвета от слабого (внизу) к сильному (вверху), отметки 0,1 / 1 / 5 / 20 / 100 мм/ч по логарифмической шкале. */
@Composable
private fun RainLegend(modifier: Modifier, horizontal: Boolean) {
    val locale = LocalLocale.current.platformLocale
    val colors = remember {
        List(LEGEND_SAMPLES) { k ->
            val position = 1.0 - k.toDouble() / (LEGEND_SAMPLES - 1)
            val mm = 0.1 * Math.pow(RainPalette.LegendValues.last() / RainPalette.LegendValues.first(), position)
            Color(0xFF000000.toInt() or RainPalette.legendColor(mm))
        }
    }
    val marks = remember(locale) {
        val format = NumberFormat.getNumberInstance(locale)
        RainPalette.LegendValues.map { format.format(it) to RainPalette.legendPosition(it).toFloat() }
    }
    ScaleLegend(colors, marks, stringResource(R.string.map_legend_unit), LegendHeight, modifier, horizontal)
}

/**
 * Вертикальная полоса цвета [colors] (сверху вниз) высотой [height] с отметками [marks] (подпись и положение 0…1 снизу
 * вверх) и единицами [unit] под ней. [horizontal]: в низком окне та же шкала лёжа (слева слабое, справа сильное),
 * отметки под полосой, единицы справа; высоты [height] она не занимает.
 */
@Composable
private fun ScaleLegend(
    colors: List<Color>,
    marks: List<Pair<String, Float>>,
    unit: String,
    height: Dp,
    modifier: Modifier,
    horizontal: Boolean,
) {
    if (horizontal) {
        LyingLegend(colors, marks, unit, modifier)
        return
    }
    val palette = LocalPogodaPalette.current
    val glass = LocalGlass.current
    // Подписи растут вместе со шрифтом, поэтому растут и полоса, и поля: иначе нижняя отметка наезжала на единицы.
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val barHeight = height * fontScale.coerceAtMost(LEGEND_MAX_GROWTH)
    val ends = if (fontScale > 1f) 7.dp * fontScale else 6.dp
    Column(
        modifier
            .glassButton(RoundedCornerShape(Radius.Medium), glass)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        // Подписи стоят в своём столбце справа от полосы: его ширина по самой длинной подписи, рамка её вмещает.
        Row(Modifier.padding(vertical = ends).height(barHeight)) {
            Box(Modifier.size(width = 8.dp, height = barHeight).background(Brush.verticalGradient(colors), RoundedCornerShape(4.dp)))
            Spacer(Modifier.width(6.dp))
            Box(Modifier.height(barHeight)) {
                for ((label, position) in marks) {
                    Text(
                        label,
                        style = pogodaText(11f, 500, color = palette.ink, tabular = true),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.offset(y = barHeight * (1f - position) - 7.dp * fontScale),
                    )
                }
            }
        }
        Text(unit, style = pogodaText(11f, 500, color = palette.ink2))
    }
}

@Composable
private fun LyingLegend(colors: List<Color>, marks: List<Pair<String, Float>>, unit: String, modifier: Modifier) {
    val palette = LocalPogodaPalette.current
    val glass = LocalGlass.current
    Row(
        modifier
            .widthIn(max = LyingLegendMaxWidth)
            .fillMaxWidth()
            .glassButton(RoundedCornerShape(Radius.Medium), glass)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Box(Modifier.fillMaxWidth().height(8.dp).background(Brush.horizontalGradient(colors.asReversed()), RoundedCornerShape(4.dp)))
            // Каждая подпись серединой у своего значения, крайние прижаты внутрь полосы. Если соседние сходятся
            // (узкое окно и крупный шрифт), остаются подписи через одну.
            val style = pogodaText(11f, 500, color = palette.ink, tabular = true)
            val measurer = rememberTextMeasurer()
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val width = constraints.maxWidth
                val places = marks.map { (label, position) ->
                    val size = measurer.measure(label, style, softWrap = false, maxLines = 1).size.width
                    val left = (width * position - size / 2f).roundToInt().coerceIn(0, maxOf(0, width - size))
                    Triple(label, left, size)
                }.sortedBy { it.second }
                val gap = with(LocalDensity.current) { LabelGap.roundToPx() }
                val crowded = places.zipWithNext().any { (low, high) -> low.second + low.third + gap > high.second }
                for ((label, left, _) in places.filterIndexed { index, _ -> !crowded || index % 2 == 0 }) {
                    Text(label, style = style, maxLines = 1, softWrap = false, modifier = Modifier.offset { IntOffset(left, 0) })
                }
            }
        }
        Text(unit, style = pogodaText(11f, 500, color = palette.ink2))
    }
}

/** Лежачая шкала не растягивается на всю ширину широкого окна. */
private val LyingLegendMaxWidth = 360.dp

/** Наименьший просвет между соседними подписями лежачей шкалы. */
private val LabelGap = 4.dp

private val LegendHeight = 96.dp

/** Во сколько раз самое большее растёт полоса легенды при крупном шрифте. */
private const val LEGEND_MAX_GROWTH = 1.6f

/** Температурная шкала длиннее: на ней семь отметок через 10 °C. */
private val LegendTallHeight = 132.dp
private const val LEGEND_SAMPLES = 24
