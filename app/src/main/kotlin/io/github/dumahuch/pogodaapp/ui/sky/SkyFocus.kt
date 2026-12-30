package io.github.dumahuch.pogodaapp.ui.sky

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

/**
 * Небо на внутренних страницах отходит назад (доска 13 макета «Единый вид», принята Димой 27.12.2026): чуть не в фокусе и
 * спокойнее вверху, под заголовком. «Главная» остаётся резкой: там небо и есть погода. Осадки резкие везде (Дима 30.12.2026). Карточки не меняются.
 */
@Stable
internal class SkyFocus {
    /** Сейчас на экране внутренняя страница. */
    var soft by mutableStateOf(false)
}

internal val LocalSkyFocus = staticCompositionLocalOf<SkyFocus?> { null }

/** Доля ухода из фокуса: 0 на «Главной», 1 на внутренней странице; меняется плавно. */
@Composable
internal fun SkyFocus.amount(): State<Float> = animateFloatAsState(if (soft) 1f else 0f, tween(FOCUS_MILLIS), label = "skyFocus")

/** Слой размытого неба появится на экране впервые (или заново). Не состояние Compose: читается и меняется при рисовании. */
private class FreshLayer(var value: Boolean = true)

/**
 * Небо не в фокусе без лишней работы видеокарты: пока [amount] больше нуля, оно рисуется в слой в [SHRINK] раза меньше по
 * каждой стороне (в 16 раз меньше точек, чем резкое), там размывается и растягивается на место. Поверх ложится вуаль:
 * светлая под тёмным текстом ([darkInk]), тёмная под светлым, так что контраст надписей от неё только растёт.
 */
@Composable
internal fun Modifier.softSky(amount: () -> Float, darkInk: () -> Boolean): Modifier {
    val layer = rememberGraphicsLayer()
    val fresh = remember { FreshLayer() }
    return drawWithContent {
        val share = amount()
        if (share <= 0f) {
            fresh.value = true
            drawContent()
            return@drawWithContent
        }
        val small = IntSize(ceil(size.width / SHRINK).toInt(), ceil(size.height / SHRINK).toInt())
        val radius = (BLUR.toPx() * share / SHRINK).coerceAtLeast(MIN_RADIUS_PX)
        layer.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
        // Небо должно закрыть слой до последней точки: иначе по правому и нижнему краю проступает то, что под небом.
        val down = Offset(small.width / size.width, small.height / size.height)
        layer.record(size = small) {
            scale(down.x, down.y, pivot = Offset.Zero) { this@drawWithContent.drawContent() }
        }
        scale(1f / down.x, 1f / down.y, pivot = Offset.Zero) { drawLayer(layer) }
        // Слой, которого в прошлом кадре на экране не было, отдаёт свои точки только к следующему: без резкого неба поверх
        // на один кадр проступал светлый фон-подложка (найдено 30.12.2026). Размытия в этом кадре ещё почти нет.
        if (fresh.value) {
            fresh.value = false
            drawContent()
        }
        val dark = darkInk()
        val veil = if (dark) LightVeil else DarkVeil
        val (top, middle, bottom) = if (dark) LIGHT_VEIL_ALPHAS else DARK_VEIL_ALPHAS
        drawRect(
            Brush.verticalGradient(
                0f to veil.copy(alpha = top * share),
                VEIL_MIDDLE to veil.copy(alpha = middle * share),
                1f to veil.copy(alpha = bottom * share),
            ),
        )
    }
}

private const val FOCUS_MILLIS = 300

/** Во сколько раз меньше слой размытого неба по каждой стороне. */
private const val SHRINK = 4f

/** Радиус размытия на экране (в макете «blur 5px»: это среднее отклонение, радиус Android примерно в 1,7 раза больше). */
private val BLUR = 8.dp
private const val MIN_RADIUS_PX = 0.01f

/** Вуаль днём из макета: вверху плотнее, к 40 % высоты сходит. */
private val LightVeil = Color(0xFFD6DDE2)
private val LIGHT_VEIL_ALPHAS = Triple(0.62f, 0.22f, 0.12f)

/** Ночная вуаль (в макете её нет): тёмная и слабее дневной, чтобы звёзды и холмы оставались видны. */
private val DarkVeil = Color(0xFF0B1220)
private val DARK_VEIL_ALPHAS = Triple(0.45f, 0.18f, 0.10f)
private const val VEIL_MIDDLE = 0.4f
