package io.github.dumahuch.pogodaapp.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.components.LineIconView
import io.github.dumahuch.pogodaapp.ui.components.LineIcons
import io.github.dumahuch.pogodaapp.ui.pogodaText

/** Строка «Нет сети, данные N ч назад» под сводкой погоды (оранжевая подсветка, как в макете). */
@Composable
fun OfflinePill(title: String, age: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(Radius.Medium)
    val warning = LocalPogodaPalette.current.warning
    Row(
        modifier
            .background(warning.copy(alpha = 0.16f), shape)
            .border(1.dp, warning.copy(alpha = 0.30f), shape)
            .padding(start = 8.dp, top = 6.dp, end = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LineIconView(LineIcons.CloudOff, 16.dp, warning)
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(title) }
                append(", ")
                append(age)
            },
            style = pogodaText(12.5f, 500, lineHeight = 1.3f),
        )
    }
}
