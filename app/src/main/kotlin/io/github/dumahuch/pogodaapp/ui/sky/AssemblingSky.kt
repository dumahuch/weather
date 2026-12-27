package io.github.dumahuch.pogodaapp.ui.sky

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import io.github.dumahuch.pogodaapp.sky.Celestial
import io.github.dumahuch.pogodaapp.sky.DiArt
import io.github.dumahuch.pogodaapp.sky.SkyBody
import io.github.dumahuch.pogodaapp.sky.SkyScene
import kotlin.math.roundToInt

/*
 * Первый запуск (макет «Единый вид», доска 17): пока погоды ещё не было ни разу, вместо серых заглушек небо собирается само.
 * Холмы дневной картины выходят снизу один за другим, за ними поднимается солнце. Если данные пришли раньше, настоящее небо
 * проявляется поверх, не дожидаясь. При выключенных анимациях картина стоит собранной.
 */
private const val ASSEMBLE_MS = 1100

/** Доля всего времени: когда начинается следующая гряда и сколько она выходит. */
private const val HILL_STEP = 0.14f
private const val HILL_PART = 0.44f

/** Откуда выходят гряда и солнце и где солнце встаёт, доли высоты окна. */
private const val HILL_DROP = 0.45f
private const val SUN_START = 0.72f
private const val SUN_END = 0.25f

/** Солнце, чуть после полудня: по нему берутся место по горизонтали и размер диска ([Celestial.discs]). */
private val AfternoonSun = SkyBody("sun", false, 35.0, 1.5, 1.0, 1.0, true)

/** Как далеко вышла часть, которая начинает в [start] и выходит [length] времени: от 0 до 1. */
internal fun assemblyStep(progress: Float, start: Float, length: Float): Float =
    FastOutSlowInEasing.transform(((progress - start) / length).coerceIn(0f, 1f))

@Composable
internal fun AssemblingSky(modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { DiBitmapStore(context) }
    val celestial = remember(context) { CelestialBitmaps(context) }
    DisposableEffect(celestial) { onDispose { celestial.clear() } }
    val layers by produceState<List<ImageBitmap>?>(null, store) {
        celestial.ensure(setOf(AfternoonSun.file))
        value = store.decode(SkyScene.Afternoon)?.layers
    }
    val animations by rememberAnimationsEnabled()
    val progress = remember { Animatable(0f) }
    LaunchedEffect(layers != null, animations) {
        if (layers == null) return@LaunchedEffect
        if (animations) progress.animateTo(1f, tween(ASSEMBLE_MS, easing = LinearEasing)) else progress.snapTo(1f)
    }
    Canvas(modifier) {
        val ready = layers ?: return@Canvas
        val moved = progress.value
        layer(ready, DiArt.Layer.Sky, shift = 0f, alpha = assemblyStep(moved, 0f, HILL_PART))
        sun(celestial.get(AfternoonSun.file), assemblyStep(moved, HILL_STEP, 1f - HILL_STEP))
        DiArt.Layer.entries.drop(1).forEachIndexed { index, hill ->
            val out = assemblyStep(moved, index * HILL_STEP, HILL_PART)
            layer(ready, hill, shift = (1f - out) * HILL_DROP * size.height, alpha = if (out > 0f) 1f else 0f)
        }
    }
}

private fun DrawScope.layer(layers: List<ImageBitmap>, layer: DiArt.Layer, shift: Float, alpha: Float) {
    val image = layers[layer.ordinal]
    val place = DiArt.place(layer, size.width.toDouble(), size.height.toDouble(), pan = 0.5, lift = 0.0)
    drawImage(
        image,
        dstOffset = IntOffset(place.left.roundToInt(), (place.top + shift).roundToInt()),
        dstSize = IntSize((image.width * place.scale).roundToInt(), (image.height * place.scale).roundToInt()),
        alpha = alpha,
        filterQuality = FilterQuality.Medium,
    )
}

private fun DrawScope.sun(image: ImageBitmap?, risen: Float) {
    if (image == null || risen <= 0f) return
    val disc = Celestial.discs(listOf(AfternoonSun), size.width.toDouble(), size.height.toDouble()).single()
    val side = disc.imageSize.roundToInt().coerceAtLeast(1)
    val start = size.height * SUN_START
    val y = start + (size.height * SUN_END - start) * risen
    drawImage(
        image,
        dstOffset = IntOffset((disc.cx - side / 2.0).roundToInt(), (y - side / 2f).roundToInt()),
        dstSize = IntSize(side, side),
        filterQuality = FilterQuality.High,
    )
}
