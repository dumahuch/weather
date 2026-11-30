package io.github.dumahuch.pogodaapp.ui

import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.ui.components.SoftIndication

/**
 * Цвета экрана из макета (дневной вариант). Это нейтральный вид без неба ([PogodaPalette.Neutral]):
 * с небом цвета интерфейса считаются заново под картину (см. пакет sky).
 */
object PogodaColors {
    val Ink = Color(0xFF101722)
    val Ink2 = Ink.copy(alpha = 0.74f)
    val Glass = Color(0xFFEEF3F9).copy(alpha = 0.33f)
    val GlassLine = Ink.copy(alpha = 0.10f)
    val GlassHighlight = Color.White.copy(alpha = 0.30f)
    val ButtonHighlight = Color.White.copy(alpha = 0.80f)
    val Shadow = Color(0xFF142238).copy(alpha = 0.16f)
    val Sheen = Color.White.copy(alpha = 0.20f)
    val ButtonBackground = Color.White.copy(alpha = 0.55f)
    val ButtonOn = Color.White.copy(alpha = 0.80f)
    val Button2 = Ink.copy(alpha = 0.20f)
    val Accent = Color(0xFF1C56A0)
    val AccentSoft = Accent.copy(alpha = 0.20f)
    val Bar = Color(0xFF2E628E)
    val Warning = Color(0xFFC0692D)

    /**
     * Уровни предупреждений DWD (1 жёлтый, 2 оранжевый, 3 красный, 4 фиолетовый), приглушённые под стиль приложения:
     * значения `--lv1`…`--lv4` макета (решение Димы 27.10).
     */
    val AlertLevels = listOf(Color(0xFFB38B2C), Color(0xFFC0692D), Color(0xFFA6433B), Color(0xFF7C4A94))

    val SkyTop = Color(0xFF6F9CC8)
    val SkyMiddle = Color(0xFF9DBFDD)
    val SkyHorizon = Color(0xFFC9DCEA)
    val SkyBrush: Brush = Brush.verticalGradient(listOf(SkyTop, SkyMiddle, SkyHorizon))
}

/** Manrope: переменный шрифт, вес выбирается осью wght (200…800). */
val Manrope = FontFamily(
    listOf(200, 300, 400, 500, 600, 700).map { weight ->
        Font(
            resId = R.font.manrope,
            weight = FontWeight(weight),
            variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
        )
    },
)

/**
 * Bai Jamjuree Light (300): шрифт только для крупной температуры на «Главной» (решение Димы 30.11.2026). В файле цифры
 * и знаки «° − % + - . ,»: кириллицы у шрифта нет, весь остальной текст остаётся на [Manrope].
 */
val BaiJamjuree = FontFamily(Font(resId = R.font.bai_jamjuree_light, weight = FontWeight.Light))

/**
 * Стиль текста экрана: размер, вес и межстрочный интервал в долях размера, как в макете.
 * Цвет по умолчанию не задан: текст берёт основной цвет палитры из [LocalContentColor][androidx.compose.material3.LocalContentColor].
 */
fun pogodaText(
    size: Float,
    weight: Int,
    color: Color = Color.Unspecified,
    lineHeight: Float = 1.25f,
    letterSpacing: TextUnit = 0.sp,
    tabular: Boolean = false,
    family: FontFamily = Manrope,
): TextStyle = TextStyle(
    fontFamily = family,
    fontWeight = FontWeight(weight),
    fontSize = size.sp,
    lineHeight = (size * lineHeight).sp,
    letterSpacing = letterSpacing,
    fontFeatureSettings = if (tabular) "tnum" else null,
    color = color,
)

@Composable
fun PogodaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = PogodaColors.Accent,
            background = PogodaColors.SkyMiddle,
            onBackground = PogodaColors.Ink,
            surface = PogodaColors.SkyMiddle,
            onSurface = PogodaColors.Ink,
        ),
    ) {
        // Своя подсветка нажатия вместо волны Material: без серых вспышек строк при прокрутке (0.7.14).
        CompositionLocalProvider(LocalIndication provides SoftIndication, content = content)
    }
}
