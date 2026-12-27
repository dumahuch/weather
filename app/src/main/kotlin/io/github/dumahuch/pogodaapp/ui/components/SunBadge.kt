package io.github.dumahuch.pogodaapp.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import io.github.dumahuch.pogodaapp.ui.sky.rememberAnimationsEnabled

/*
 * Значок обновления протягиванием (макет «Единый вид», доска 17): бумажные холмы в круге, за ними встаёт солнце вслед за
 * пальцем; поднялось целиком, можно отпускать. Пока идёт загрузка, мимо солнца плывёт облако. Числа из макета, круг 72.
 */
private const val FIELD = 72f
private const val CENTER = 36f
private const val RADIUS = 33f
private const val RING = 2.5f
private const val SUN_LOW = 66f
private const val SUN_HIGH = 32f
private const val CLOUD_Y = 20f
private const val CLOUD_REST = 26f
private const val CLOUD_FROM = -34f
private const val CLOUD_TO = 76f
private const val CLOUD_SCALE = 1.5f
private const val CLOUD_MS = 2200

private val SkyLow = Color(0xFFC9DDE6)
private val SkyHigh = Color(0xFFA9DDF2)
private val SunOuter = listOf(Color(0xFFF3BE4F), Color(0xFFDC510F))
private val SunInner = listOf(Color(0xFFF9F04A), Color(0xFFE48A08))
private val BackHill = listOf(Color(0xFF5BC5A6), Color(0xFF348E95))
private val FrontHill = listOf(Color(0xFFF6E15A), Color(0xFFED7D0C))

private fun parse(path: String): Path = PathParser().parsePathString(path).toPath()

/** [rise] от 0 до 1: насколько поднялось солнце; читается только при отрисовке. [refreshing] пускает облако. */
@Composable
internal fun SunBadge(rise: () -> Float, refreshing: Boolean, modifier: Modifier = Modifier) {
    val disc = remember { parse("M3 36a33 33 0 1 0 66 0a33 33 0 1 0 -66 0z") }
    val back = remember { parse("M0 50C16 40 24 44 36 47C50 50 58 42 72 44V72H0z") }
    val front = remember { parse("M0 60C18 52 30 54 44 57C56 60 64 56 72 54V72H0z") }
    val cloud = remember { parse("M6 17a3.5 3.5 0 0 1-.9-6.9A5.2 5.2 0 0 1 14.6 6.7 5 5 0 0 1 17.5 17z") }
    val drift = cloudDrift(refreshing)
    Canvas(modifier) {
        val risen = if (refreshing) 1f else rise().coerceIn(0f, 1f)
        scale(size.minDimension / FIELD, pivot = Offset.Zero) {
            val center = Offset(CENTER, CENTER)
            drawCircle(lerp(SkyLow, SkyHigh, risen), RADIUS, center)
            clipPath(disc) {
                val sun = Offset(CENTER, SUN_LOW + (SUN_HIGH - SUN_LOW) * risen)
                disc(SunOuter, sun, 13f)
                disc(SunInner, sun, 9.5f)
                if (refreshing) {
                    translate(drift.value, CLOUD_Y) { scale(CLOUD_SCALE, pivot = Offset.Zero) { drawPath(cloud, Color.White) } }
                }
                hill(back, BackHill)
                hill(front, FrontHill)
            }
            drawCircle(Color.White, RADIUS, center, style = Stroke(RING))
        }
    }
}

private fun DrawScope.disc(colors: List<Color>, center: Offset, radius: Float) =
    drawCircle(Brush.verticalGradient(colors, center.y - radius, center.y + radius), radius, center)

private fun DrawScope.hill(path: Path, colors: List<Color>) {
    val bounds = path.getBounds()
    drawPath(path, Brush.verticalGradient(colors, bounds.top, bounds.bottom))
}

/** Где сейчас облако; при выключенных анимациях и пока не обновляется стоит на месте. */
@Composable
private fun cloudDrift(refreshing: Boolean): State<Float> {
    val animations by rememberAnimationsEnabled()
    if (!refreshing || !animations) return remember { mutableStateOf(CLOUD_REST) }
    return rememberInfiniteTransition(label = "cloud").animateFloat(
        CLOUD_FROM,
        CLOUD_TO,
        infiniteRepeatable(tween(CLOUD_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "cloud",
    )
}
