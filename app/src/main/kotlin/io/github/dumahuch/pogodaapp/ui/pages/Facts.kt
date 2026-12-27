package io.github.dumahuch.pogodaapp.ui.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.components.FitText
import io.github.dumahuch.pogodaapp.ui.components.RowLine
import io.github.dumahuch.pogodaapp.ui.largeFont
import io.github.dumahuch.pogodaapp.ui.metric.longestWord
import io.github.dumahuch.pogodaapp.ui.metric.widestText
import io.github.dumahuch.pogodaapp.ui.sunmoon.CardTitle

/*
 * Дополнительные сведения карточки по единому виду (claude/rules-style.md, раздел 0): то, чего нет на графике, стоит
 * столбцом «подпись, значение, пояснение» без подложки, части карточки разделяет тонкая линия.
 */

/** Сведение: подпись, значение, пояснение. */
internal class Fact(val label: String, val value: String, val note: String?)

/**
 * Два сведения рядом. Друг под другом при крупном шрифте и когда значение или слово не помещается в половину ширины:
 * на узком окне «8 Std. 15 Min.» и «Mäßig hoch» обрезались (26.12.2026).
 */
@Composable
internal fun Facts(first: Fact, second: Fact?, modifier: Modifier = Modifier) {
    // Одно сведение мерить не нужно: оно стоит в колонке рядом с рисунком, а там размер спрашивают заранее, и
    // раскладка по ширине (BoxWithConstraints) роняла бы приложение.
    if (second == null) FactColumn(first, modifier.fillMaxWidth()) else TwoFacts(first, second, modifier)
}

@Composable
private fun TwoFacts(first: Fact, second: Fact, modifier: Modifier) = BoxWithConstraints(modifier.fillMaxWidth()) {
    val facts = listOf(first, second)
    val share = (maxWidth - FACT_GAP) / 2
    val palette = LocalPogodaPalette.current
    val words = facts.flatMap { listOfNotNull(it.label, it.note) }
    val fits = widestText(facts.map { it.value }, TextRole.value()) <= share &&
        longestWord(words, TextRole.captionStrong(palette.ink2)) <= share
    if (largeFont() || !fits) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(FACT_GAP)) {
            facts.forEach { FactColumn(it, Modifier.fillMaxWidth()) }
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FACT_GAP)) {
            facts.forEach { FactColumn(it, Modifier.weight(1f)) }
        }
    }
}

private val FACT_GAP = 12.dp

@Composable
private fun FactColumn(fact: Fact, modifier: Modifier) {
    val palette = LocalPogodaPalette.current
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(fact.label, style = TextRole.captionStrong(palette.ink2))
        FitText(fact.value, TextRole.value(), maxLines = 1)
        fact.note?.let { Text(it, style = TextRole.caption(palette.ink2)) }
    }
}

/** Черта между частями карточки. */
@Composable
internal fun CardDivider() = RowLine(Modifier.padding(vertical = 12.dp))

/** Заголовок карточки и легенда её графика справа; не входят в строку: легенда строкой ниже. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CardHeader(title: String, legend: List<Triple<Mark, Color, String>>, modifier: Modifier = Modifier) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        CardTitle(title, Modifier.padding(end = 8.dp))
        if (legend.isNotEmpty()) MapLegend(legend)
    }
}
