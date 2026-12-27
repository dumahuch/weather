package io.github.dumahuch.pogodaapp.ui.components

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import io.github.dumahuch.pogodaapp.settings.CardFill
import io.github.dumahuch.pogodaapp.ui.PogodaPalette
import io.github.dumahuch.pogodaapp.ui.sky.SkyProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Всё, что нужно стеклу: цвета интерфейса и (когда есть небо) состояние размытия. Стекло не создаёт своё
 * размытие, а берёт то, что ему отдаёт хозяин неба ([LocalGlass]).
 */
@Stable
class Glass internal constructor(
    val palette: PogodaPalette,
    internal val haze: HazeState?,
    internal val cardBlur: HazeBlurStyle,
    /** Тень карточек «Выраженная» (настройка): вторая тень и светлая кромка у всех стеклянных карточек, см. [CardLift]. */
    internal val lifted: Boolean = false,
    /** Снег на верхней кромке карточек (высота сугроба, ветер), пусто у стекла без неба; см. [snowDrift]. */
    internal val snow: SnowOnCards? = null,
    /** Капли дождя на стекле карточек, пусто без дождя; см. [glassDrops]. */
    internal val rain: RainOnGlass? = null,
    /** Запотевание стекла (густота и небо для капель), пусто без тумана и сырости; см. [glassFog]. */
    internal val fog: FogOnGlass? = null,
    /** Доля стекла под инеем (0…1), пусто без мороза; см. [glassFrost]. */
    internal val frost: State<Float>? = null,
    /** Свет вспышки грозы (0…1), пусто без грозы; стекло на миг светлеет, см. [glassFlash]. */
    internal val flash: State<Float>? = null,
    /** Заливка из настройки: какое из двух стёкол (или плита), от неё зависят насыщенность, вуаль и тень. */
    internal val fill: CardFill = CardFill.Glass,
) {
    companion object {
        /** Стекло без размытия: пока неба нет и в проверках. */
        fun flat(palette: PogodaPalette): Glass = Glass(palette, null, GlassBlur.card(0f))
    }
}

val LocalGlass = compositionLocalOf { Glass.flat(PogodaPalette.Neutral) }

/** Шаги, на которые делится «дымчатость» стекла, чтобы не пересоздавать стиль размытия при каждом сдвиге цвета. */
private const val SMOKE_STEPS = 20

/** Стекло для палитры [palette] и состояния размытия [haze] (пустое, пока размывать нечего). */
@Composable
fun rememberGlass(
    palette: PogodaPalette,
    haze: HazeState?,
    lifted: Boolean = false,
    snow: SnowOnCards? = null,
    rain: RainOnGlass? = null,
    fog: FogOnGlass? = null,
    frost: State<Float>? = null,
    flash: State<Float>? = null,
    fill: CardFill = CardFill.Glass,
): Glass {
    val step = (palette.smoke.coerceIn(0f, 1f) * SMOKE_STEPS).roundToInt()
    val color = SkyProbe.blurColor
    val grain = SkyProbe.blurNoise
    val vivid = fill == CardFill.Glass
    val cardBlur = remember(step, color, grain, vivid) { GlassBlur.card(step / SMOKE_STEPS.toFloat(), color, grain, vivid) }
    return remember(palette, haze, cardBlur, lifted, snow, rain, fog, frost, flash, fill) {
        Glass(palette, haze, cardBlur, lifted, snow, rain, fog, frost, flash, fill)
    }
}

/** Доля, на которую тень стекла днём легче макетной: чёрная тень под прозрачным стеклом на жёлтом небе выглядит грязной. */
internal const val DAY_SHADOW_LIGHTER = 0.3f

/** Светлая кромка стекла днём (как у css.glass): на прозрачном стекле край держится на ней. */
internal const val DAY_EDGE_ALPHA = 0.30f

/** Тёмная вуаль «Стекла: цвет сохранён» при светлом тексте (ночью): она поднимает его контраст, не белит небо. */
internal const val SMOKY_VEIL_ALPHA = 0.10f

/** Цвет тени карточек: у стекла днём легче на [DAY_SHADOW_LIGHTER], ночью как в макете; у плиты как в макете. */
internal fun Glass.cardShadowColor(): Color =
    if (solid) CardShadowColor else CardShadowColor.copy(alpha = 1f - DAY_SHADOW_LIGHTER * (1f - palette.smoke.coerceIn(0f, 1f)))

/** Линия по краю: у стекла днём светлая ([DAY_EDGE_ALPHA] белого), ночью цвета текста; у плиты своя. */
internal fun Glass.edgeColor(): Color =
    if (solid) palette.glassLine else lerp(Color.White.copy(alpha = DAY_EDGE_ALPHA), palette.glassLine, palette.smoke.coerceIn(0f, 1f))

/** Вуаль над заливкой: только у «Стекла: цвет сохранён», чёрная и только при светлом тексте; иначе пусто. */
internal fun Glass.veilColor(): Color? =
    if (fill == CardFill.Glass && !solid && palette.smoke > 0f) Color.Black.copy(alpha = SMOKY_VEIL_ALPHA * palette.smoke.coerceIn(0f, 1f)) else null

/**
 * Размытие под стеклом (Haze). С 0.8.148 размытие 6 dp и зерно 0,03 (Дима 02.12.2026 выбрал по макету «Структура стекла»:
 * при 12 dp и зерне 0,10–0,16 стекло было матовым). У карточек яркость и насыщенность фона зависят от того, насколько
 * стекло дымчатое («Авто»: днём лёгкое, при светлом тексте дымчатое); у «Стекла: цвет сохранён» насыщенность выше на
 * [VIVID_EXTRA]. У кнопок и нижней панели насыщенность 1,6.
 */
internal object GlassBlur {
    val Radius: Dp = 6.dp

    /** Зерно у всех стёкол: совсем без него на плавных переходах неба могут проступить полосы. */
    const val NOISE = 0.03f

    /** Добавка к насыщенности у «Стекла: цвет сохранён». */
    const val VIVID_EXTRA = 0.25f

    /** Яркость фона под карточкой: от 1 до 0,85. */
    fun brightness(smoke: Float): Float = 1f - 0.15f * smoke

    /** Насыщенность фона под карточкой: от 1,6 до 2. */
    fun saturation(smoke: Float): Float = 1.6f + 0.4f * smoke

    /** Яркость и насыщенность одной матрицей: оба действия линейны и от порядка не зависят. */
    fun colorMatrix(saturation: Float, brightness: Float): ColorMatrix {
        val matrix = ColorMatrix().apply { setToSaturation(saturation) }
        val values = matrix.values
        for (row in 0 until 3) {
            for (column in 0 until 5) values[row * 5 + column] *= brightness
        }
        return matrix
    }

    /** Стиль размытия карточки; [color] и [grain] выключают яркость с насыщением и зерно только для замера на экране проверки. */
    fun card(smoke: Float, color: Boolean = true, grain: Boolean = true, vivid: Boolean = false): HazeBlurStyle = HazeBlurStyle {
        blurRadius(Radius)
        noiseFactor(if (grain) NOISE else 0f)
        if (color) {
            val saturation = saturation(smoke) + if (vivid) VIVID_EXTRA else 0f
            colorEffects(listOf(HazeColorEffect.colorFilter(ColorFilter.colorMatrix(colorMatrix(saturation, brightness(smoke))))))
        }
    }

    val Button: HazeBlurStyle = HazeBlurStyle {
        blurRadius(Radius)
        noiseFactor(NOISE)
        colorEffects(listOf(HazeColorEffect.colorFilter(ColorFilter.colorMatrix(colorMatrix(1.6f, 1f)))))
    }
}

/**
 * Один слой тени в единицах макета (CSS px = dp): сдвиг, размытие, расширение и непрозрачность.
 * Для вставных теней (блик по кромке) расширение сжимает «дыру», как в CSS.
 */
internal data class ShadowLayer(val dx: Float, val dy: Float, val blur: Float, val spread: Float, val alpha: Float)

/** Тень карточек, `--sh3d` макета: семь слоёв цвета hsl(205 20% 10%). Порядок как в макете, сверху вниз. */
internal val CardShadow = listOf(
    ShadowLayer(0f, 0f, 0.75f, 0f, 0.2f),
    ShadowLayer(0.7f, 0.8f, 1.2f, -0.4f, 0.1f),
    ShadowLayer(1.3f, 1.5f, 2.2f, -0.8f, 0.1f),
    ShadowLayer(2.3f, 2.6f, 3.9f, -1.2f, 0.1f),
    ShadowLayer(3.9f, 4.4f, 6.6f, -1.7f, 0.1f),
    ShadowLayer(6.5f, 7.2f, 10.9f, -2.1f, 0.1f),
    ShadowLayer(8f, 9f, 14f, -2.5f, 0.2f),
)
internal val CardShadowColor = Color(20, 26, 31)

/** Блик по верхней левой кромке карточки, `--rim` макета (вставные тени цвета hsl(205 20% 90%)). */
internal val CardRim = listOf(
    ShadowLayer(2f, 2f, 1f, -3f, 0.8f),
    ShadowLayer(4f, 4f, 2f, -6f, 0.3f),
    ShadowLayer(1.5f, 1.5f, 1.5f, -0.75f, 0.15f),
    ShadowLayer(1.5f, 1.5f, 0.25f, 0f, 0.03f),
    ShadowLayer(0f, 0f, 0.25f, 0.5f, 0.03f),
)
internal val CardRimColor = Color(224, 230, 235)

/**
 * Добавка, которая отделяет карточки от серого неба сильнее обычного: вторая тень под обычной и тонкая светлая кромка.
 * Белой вуали над заливкой с 0.8.148 нет: она возвращала стеклу матовость (разбор 02.12.2026). С 0.5.3 она была только у плиток «Подробно», с 0.5.4 это ступень
 * «Выраженная» настройки «Тень карточек» и действует на все стеклянные карточки ([Glass.lifted]).
 * Обычная тень и блик остаются как в макете, добавка лежит поверх них.
 */
internal object CardLift {
    val Shadow = listOf(
        ShadowLayer(0f, 1f, 2.5f, 0f, 0.30f),
        ShadowLayer(0f, 4f, 10f, -1f, 0.30f),
        ShadowLayer(0f, 10f, 22f, -4f, 0.30f),
    )

    /** Прозрачность светлой кромки: заметна на любом небе, но не превращается в рамку. */
    const val RIM_ALPHA = 0.30f
}

/** Тень кнопок и нижней панели: `0 8px 20px -10px`. */
internal val ButtonShadow = listOf(ShadowLayer(0f, 8f, 20f, -10f, 1f))

/**
 * Стекло карточек: размытый фон, заливка цвета неба, блик по верхней левой кромке, тонкая линия, семислойная
 * тень снаружи и блик по кромке внутри. Всё по макету (`.glass`). Без размытия ([Glass.flat]) рисуется
 * то же самое, кроме самого размытия. Если у стекла включена ступень «Выраженная» ([Glass.lifted]), добавляются вторая
 * тень и светлая кромка ([CardLift]). При густом инее под содержимым мягкая тень ([frostInk]).
 */
fun Modifier.glassCard(shape: Shape, glass: Glass): Modifier =
    glassFrame(shape, glass).glassFill(shape, glass, blur = true).frostInk(glass.frost, glass.palette.smoke)

/** Снаружи карточки: тени, кромка, линия. Заливка и размытие отдельно ([glassFill]). */
private fun Modifier.glassFrame(shape: Shape, glass: Glass): Modifier {
    val palette = glass.palette
    return this
        .then(if (glass.lifted) Modifier.rasterShadow(shape, CardLift.Shadow, inset = false, color = glass.cardShadowColor()) else Modifier)
        .rasterShadow(shape, CardShadow, inset = false, color = glass.cardShadowColor())
        .snowDrift(shape, glass.snow, palette.glass)
        .rainLedge(glass.rain)
        .clip(shape)
        .rasterShadow(shape, CardRim, inset = true, color = CardRimColor)
        .topHighlight(shape, palette.glassHighlight)
        .border(1.dp, glass.edgeColor(), shape)
}

/**
 * Внутри карточки: размытый фон (если [blur]), заливка цвета неба, тёмная вуаль ночью ([veilColor]), блик и светлая кромка, туман
 * и капли. С [fogPatch] и [frostPatch] палец для тумана и инея ловит внешняя коробка ([GlassCardBox]).
 */
private fun Modifier.glassFill(shape: Shape, glass: Glass, blur: Boolean, fogPatch: FogPatch? = null, frostPatch: FogPatch? = null): Modifier {
    val palette = glass.palette
    val lifted = glass.lifted
    return this
        .then(if (blur) Modifier.hazeGlass(glass, glass.cardBlur) else Modifier)
        .background(palette.glass, shape)
        .then(glass.veilColor()?.let { Modifier.background(it, shape) } ?: Modifier)
        .background(
            Brush.linearGradient(0f to palette.sheen, 0.55f to Color.Transparent),
            shape,
        )
        .then(if (lifted) Modifier.border(1.dp, Color.White.copy(alpha = CardLift.RIM_ALPHA), shape) else Modifier)
        .glassFlash(glass.flash)
        .glassFog(glass.fog, palette.glass, fogPatch, glass.rain)
        .glassFrost(glass.frost, palette.glass, palette.smoke, frostPatch)
        .glassFlakes(glass.snow)
        .glassDrops(glass.rain, glass.flash, palette.smoke)
}

/**
 * Высокая стеклянная карточка (раскрытый раздел настроек выше экрана). Haze обрезает слой размытия по границам экрана,
 * поэтому у карточки выше экрана ниже обрыва стекло оставалось без размытия (0.7.12). Здесь размытие делится на куски не выше
 * [BlurChunk] и лежит под содержимым; заливка, вуаль, блик, тень и линия остаются у всей карточки, вид тот же.
 */
@Composable
fun GlassCardBox(shape: Shape, glass: Glass, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val fogPatch = remember { FogPatch() }
    val frostPatch = remember { FogPatch() }
    Box(modifier.glassFrame(shape, glass).fogWiping(glass.fog, fogPatch).frostWiping(glass.frost, frostPatch)) {
        ChunkedBlur(glass, Modifier.matchParentSize())
        Box(Modifier.matchParentSize().glassFill(shape, glass, blur = false, fogPatch = fogPatch, frostPatch = frostPatch))
        Box(Modifier.frostInk(glass.frost, glass.palette.smoke)) { content() }
    }
}

/** Наибольшая высота одного куска размытия: заведомо ниже экрана любого из Pixel. */
private val BlurChunk = 360.dp

/**
 * Границы кусков размытия для высоты [height] px: поровну, каждый не выше [maxChunk] px, всегда хотя бы один. Первая
 * граница 0, последняя [height].
 */
internal fun chunkEdges(height: Int, maxChunk: Int): List<Int> {
    val count = ((height + maxChunk - 1) / maxChunk).coerceAtLeast(1)
    return (0..count).map { index -> (height.toLong() * index / count).toInt() }
}

/** Куски размытия на всю высоту родителя, поровну; число кусков считается на каждом размере заново. */
@Composable
private fun ChunkedBlur(glass: Glass, modifier: Modifier) {
    if (glass.haze == null) return
    SubcomposeLayout(modifier) { constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val edges = if (SkyProbe.blurChunks) chunkEdges(height, BlurChunk.roundToPx()) else listOf(0, height)
        val placed = (0 until edges.size - 1).map { index ->
            val top = edges[index]
            val bottom = edges[index + 1]
            val measurable = subcompose(index) { Box(Modifier.hazeGlass(glass, glass.cardBlur)) }.first()
            top to measurable.measure(Constraints.fixed(width, bottom - top))
        }
        layout(width, height) { placed.forEach { (top, placeable) -> placeable.place(0, top) } }
    }
}

/** Сугроб на кнопке и нижней панели не выше этой доли их высоты. */
private const val BUTTON_SNOW_SHARE = 0.25f

/**
 * Подложка кнопок и нижней панели: молочнее карточек, своя тень, размытие с насыщением 1,6; снег, капли и туман как у
 * карточек. [catchRain] выключают у кнопки, которая бывает невидимой (прозрачной), но рисуется: иначе дождь с неба
 * разбивался бы о пустое место.
 */
fun Modifier.glassButton(shape: Shape, glass: Glass, catchRain: Boolean = true, rainFade: (() -> Float)? = null): Modifier {
    val palette = glass.palette
    return this
        .rasterShadow(shape, ButtonShadow, inset = false, color = palette.shadow)
        .snowDrift(shape, glass.snow, palette.glass, BUTTON_SNOW_SHARE)
        .rainLedge(glass.rain.takeIf { catchRain }, rainFade)
        .clip(shape)
        .topHighlight(shape, palette.buttonHighlight)
        .border(1.dp, glass.edgeColor(), shape)
        .hazeGlass(glass, GlassBlur.Button)
        .background(palette.buttonBackground, shape)
        .glassFlash(glass.flash)
        .glassFog(glass.fog, palette.glass, rain = glass.rain)
        .glassFrost(glass.frost, palette.glass, palette.smoke)
        .glassDrops(glass.rain, glass.flash, palette.smoke)
        .frostInk(glass.frost, palette.smoke)
}

/**
 * Отблеск грозы: стекло на миг светлеет вместе со вспышкой. Стоит после [clip], поэтому закрашивает только стекло; значение
 * читается при рисовании, и между разрядами стекло не перерисовывается.
 */
private fun Modifier.glassFlash(flash: State<Float>?): Modifier {
    if (flash == null) return this
    return drawBehind {
        val light = flash.value
        if (light > MIN_FLASH) drawRect(GlareColor, alpha = light * GLARE_ALPHA)
    }
}

private val GlareColor = Color(0.86f, 0.91f, 1f)
private const val GLARE_ALPHA = 0.14f
private const val MIN_FLASH = 0.004f

/**
 * Погода на плашке предупреждения и шторке: сугроб (не выше четверти высоты, как у кнопок) и брызги над кромкой. Ставится до [clip]
 * формы; остальное ([glassWeatherInside]) после заливки.
 */
fun Modifier.glassWeatherOutside(shape: Shape, glass: Glass): Modifier =
    this.snowDrift(shape, glass.snow, glass.palette.glass, BUTTON_SNOW_SHARE).rainLedge(glass.rain)

/** Погода внутри стекла: отблеск грозы, туман, иней и капли; ставится после заливки. Палец туман и иней не стирает. */
fun Modifier.glassWeatherInside(glass: Glass): Modifier =
    this.glassFlash(glass.flash).glassFog(glass.fog, glass.palette.glass, rain = glass.rain).glassFrost(glass.frost, glass.palette.glass, glass.palette.smoke).glassDrops(glass.rain, glass.flash, glass.palette.smoke)
        .frostInk(glass.frost, glass.palette.smoke)

/** Только размытый фон карточек, без заливки, тени и кромки: у плоского стекла плашек предупреждений. */
fun Modifier.hazeCardBlur(glass: Glass): Modifier = hazeGlass(glass, glass.cardBlur)

private fun Modifier.hazeGlass(glass: Glass, style: HazeBlurStyle): Modifier {
    val haze = glass.haze ?: return this
    return hazeBlur(input = HazeInput.Sources(haze), style = style)
}

/** Радиус маски размытия Android (`BlurMaskFilter`) для размытия с сигмой [sigma] пикселей (Skia: сигма = 0,57735 · радиус + 0,5). */
internal fun maskRadiusForSigma(sigma: Float): Float = if (sigma <= 0.5f) 0f else (sigma - 0.5f) / 0.57735f

/**
 * Светлая линия в один dp по верхней кромке формы (CSS `inset 0 1px 0`): форма без самой себя, сдвинутой вниз.
 * Чёткая заливка без размытия, поэтому дешёвая.
 */
private fun Modifier.topHighlight(shape: Shape, color: Color): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val band = Path.combine(PathOperation.Difference, outline.toPath(), outline.shifted(0f, 1.dp.toPx()))
    onDrawWithContent {
        drawContent()
        drawPath(band, color)
    }
}

/**
 * Тень по слоям, как CSS `box-shadow` (при [inset] как `box-shadow: inset`). Размытые слои один раз рисуются в
 * растр на фоновом потоке, а на экран выводятся картинкой с цветом: так видеокарта не размывает тени каждый
 * кадр, и они не зависят от того, как часто пересобирается экран. Пока растр не готов, тени нет.
 * Наружная тень видна только вне формы (под прозрачным стеклом её нет). Размытие CSS радиуса B это гауссова сигма B / 2.
 */
private fun Modifier.rasterShadow(shape: Shape, layers: List<ShadowLayer>, inset: Boolean, color: Color): Modifier =
    this then RasterShadowElement(shape, layers, inset, color)

private class RasterShadowElement(
    val shape: Shape,
    val layers: List<ShadowLayer>,
    val inset: Boolean,
    val color: Color,
) : ModifierNodeElement<RasterShadowNode>() {
    override fun create() = RasterShadowNode(shape, layers, inset, color)

    override fun update(node: RasterShadowNode) = node.update(shape, layers, inset, color)

    override fun equals(other: Any?): Boolean =
        other is RasterShadowElement && other.shape == shape && other.layers == layers && other.inset == inset && other.color == color

    override fun hashCode(): Int = ((shape.hashCode() * 31 + layers.hashCode()) * 31 + inset.hashCode()) * 31 + color.hashCode()

    override fun InspectorInfo.inspectableProperties() {
        name = "rasterShadow"
    }
}

/** От чего зависит растр тени: размер, плотность, форма и слои. Цвет в растр не входит, он накладывается при выводе. */
private data class ShadowKey(
    val size: Size,
    val density: Float,
    val direction: LayoutDirection,
    val shape: Shape,
    val layers: List<ShadowLayer>,
    val inset: Boolean,
)

private class RasterShadowNode(
    private var shape: Shape,
    private var layers: List<ShadowLayer>,
    private var inset: Boolean,
    color: Color,
) : Modifier.Node(), DrawModifierNode {

    private var tint = ColorFilter.tint(color, BlendMode.SrcIn)
    private var image: ImageBitmap? = null
    private var imageKey: ShadowKey? = null
    private var margin = 0
    private var pendingKey: ShadowKey? = null
    private var pending: Job? = null
    private val sizeSettle = SizeSettle()
    private var settling: Job? = null

    fun update(shape: Shape, layers: List<ShadowLayer>, inset: Boolean, color: Color) {
        this.shape = shape
        this.layers = layers
        this.inset = inset
        tint = ColorFilter.tint(color, BlendMode.SrcIn)
        invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        if (size.minDimension > 0f) ensureImage(ShadowKey(size, density, layoutDirection, shape, layers, inset))
        if (!inset) drawShadowImage()
        drawContent()
        if (inset) drawShadowImage()
    }

    /**
     * Готовый растр выводится по размеру карточки: пока карточка раскрывается и её размер меняется каждый кадр, тень идёт
     * за краем, а не отстаёт и не догоняет скачком. Растр прежнего размера выводится девятью частями ([sliceAxis]): углы и
     * толщина кромки остаются своими, тянутся только прямые участки. Растянутый целиком растр свёрнутой карточки давал на
     * раскрывающейся косые светлые полосы (Дима 23.12.2026).
     */
    private fun ContentDrawScope.drawShadowImage() {
        val ready = image ?: return
        val from = imageKey?.size ?: return
        val width = ready.width + ceil(size.width).toInt() - ceil(from.width).toInt()
        val height = ready.height + ceil(size.height).toInt() - ceil(from.height).toInt()
        val rows = sliceAxis(ready.height, height)
        sliceAxis(ready.width, width).forEach { x ->
            rows.forEach { y ->
                drawImage(
                    ready,
                    srcOffset = IntOffset(x.from, y.from),
                    srcSize = IntSize(x.fromSize, y.fromSize),
                    dstOffset = IntOffset(x.to - margin, y.to - margin),
                    dstSize = IntSize(x.toSize, y.toSize),
                    colorFilter = tint,
                )
            }
        }
    }

    private fun ContentDrawScope.ensureImage(key: ShadowKey) {
        if (key == imageKey) return
        // Размер меняется (карточка раскрывается): новый растр не собирается каждый кадр, а один раз, когда размер встал.
        sizeSettle.note(key.size.width, key.size.height, System.nanoTime())
        if (image != null && !sizeSettle.settled(System.nanoTime())) {
            pending?.cancel()
            pendingKey = null
            if (settling?.isActive != true) {
                settling = coroutineScope.launch {
                    delay(SETTLE_MILLIS)
                    invalidateDraw()
                }
            }
            return
        }
        if (key == pendingKey) return
        pending?.cancel()
        pendingKey = key
        val outline = key.shape.createOutline(key.size, key.direction, this)
        val width = ceil(key.size.width).toInt()
        val height = ceil(key.size.height).toInt()
        val marginPx = if (key.inset) 0 else ceil(key.layers.maxOf { layer -> layer.reach() } * key.density).toInt()
        pending = coroutineScope.launch {
            val bitmap = withContext(Dispatchers.Default) {
                renderShadow(outline, key.layers, key.inset, key.density, width, height, marginPx).toGpuBitmap()
            }
            image = bitmap.asImageBitmap()
            imageKey = key
            margin = marginPx
            pendingKey = null
            invalidateDraw()
        }
    }
}

/** Кусок растра по одной оси: откуда берётся и куда ложится, пиксели. */
internal data class SlicePiece(val from: Int, val fromSize: Int, val to: Int, val toSize: Int)

/**
 * Как вывести растр длиной [source] на длину [target] по одной оси: оба края остаются своей длины, тянется (или
 * сжимается) только середина. Одинаковые длины дают один кусок. Край не больше половины новой длины и оставляет в
 * середине растра хотя бы пиксель, чтобы было что тянуть.
 */
internal fun sliceAxis(source: Int, target: Int): List<SlicePiece> {
    if (source == target) return listOf(SlicePiece(0, source, 0, target))
    val edge = minOf((source - 1) / 2, target / 2).coerceAtLeast(0)
    return listOf(
        SlicePiece(0, edge, 0, edge),
        SlicePiece(edge, source - 2 * edge, edge, target - 2 * edge),
        SlicePiece(source - edge, edge, target - edge, edge),
    ).filter { it.fromSize > 0 && it.toSize > 0 }
}

/** Насколько слой выходит за форму (dp): хвост размытия (три сигмы), расширение и сдвиг. */
private fun ShadowLayer.reach(): Float = blur * 1.5f + abs(spread) + maxOf(abs(dx), abs(dy))

private fun alphaPaint(alpha: Float, sigma: Float): android.graphics.Paint =
    android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb((alpha.coerceIn(0f, 1f) * 255f).roundToInt(), 255, 255, 255)
        val radius = maskRadiusForSigma(sigma)
        if (radius > 0f) maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
    }

/**
 * Растр тени в виде карты прозрачности (один канал). Наружная тень: слои, форма, увеличенная на расширение и
 * сдвинутая, размытые; потом вырезана сама форма. Вставная тень: «снаружи» формы, сжатой на расширение и сдвинутой,
 * размытое и обрезанное по форме. Слои, полоса которых целиком вне формы, не рисуются: они дают меньше 2 %.
 */
private fun renderShadow(
    outline: Outline,
    layers: List<ShadowLayer>,
    inset: Boolean,
    density: Float,
    width: Int,
    height: Int,
    margin: Int,
): Bitmap {
    val bitmap = Bitmap.createBitmap(width + 2 * margin, height + 2 * margin, Bitmap.Config.ALPHA_8)
    val canvas = android.graphics.Canvas(bitmap)
    canvas.translate(margin.toFloat(), margin.toFloat())
    val inside = outline.toPath().asAndroidPath()
    if (inset) canvas.clipPath(inside)
    for (layer in layers) {
        val spread = layer.spread * density
        val dx = layer.dx * density
        val dy = layer.dy * density
        val paint = alphaPaint(layer.alpha, layer.blur / 2f * density)
        if (inset) {
            if (layer.spread + maxOf(abs(layer.dx), abs(layer.dy)) + layer.blur <= 0f) continue
            val hole = outline.grown(-spread).shifted(dx, dy)
            val reach = layer.reach() * density + 2f * density
            val complement = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(-reach, -reach, width + reach, height + reach))
                addPath(hole)
            }
            canvas.drawPath(complement.asAndroidPath(), paint)
        } else {
            canvas.drawPath(outline.grown(spread).shifted(dx, dy).asAndroidPath(), paint)
        }
    }
    if (!inset) {
        val clear = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        }
        canvas.drawPath(inside, clear)
    }
    return bitmap
}

/**
 * Тот же растр, но живущий в видеопамяти: программный растр кэш видеокарты выбрасывает при нехватке места и грузит заново
 * на каждом кадре прокрутки (трасса 27.11.2026, «Солнце и Луна»: около 1,7 мс на кадр). Если телефон не умеет, остаётся
 * прежний растр.
 */
private fun Bitmap.toGpuBitmap(): Bitmap {
    val gpu = try {
        copy(Bitmap.Config.HARDWARE, false)
    } catch (e: IllegalArgumentException) {
        null
    } catch (e: IllegalStateException) {
        null
    }
    if (gpu == null) return this
    recycle()
    return gpu
}

/** Контур, увеличенный на [by] со всех сторон (отрицательное число сжимает); углы растут вместе с ним. */
internal fun Outline.grown(by: Float): Outline = when (this) {
    is Outline.Rectangle -> Outline.Rectangle(Rect(rect.left - by, rect.top - by, rect.right + by, rect.bottom + by))
    is Outline.Rounded -> Outline.Rounded(
        RoundRect(
            left = roundRect.left - by,
            top = roundRect.top - by,
            right = roundRect.right + by,
            bottom = roundRect.bottom + by,
            topLeftCornerRadius = roundRect.topLeftCornerRadius.grown(by),
            topRightCornerRadius = roundRect.topRightCornerRadius.grown(by),
            bottomRightCornerRadius = roundRect.bottomRightCornerRadius.grown(by),
            bottomLeftCornerRadius = roundRect.bottomLeftCornerRadius.grown(by),
        ),
    )
    // Для произвольной формы расширение не считается: форма остаётся прежней.
    is Outline.Generic -> this
}

private fun CornerRadius.grown(by: Float) = CornerRadius((x + by).coerceAtLeast(0f), (y + by).coerceAtLeast(0f))

/** Контур как путь. Путь произвольной формы отдаётся как есть: менять его нельзя. */
private fun Outline.toPath(): Path = when (this) {
    is Outline.Rectangle -> Path().apply { addRect(rect) }
    is Outline.Rounded -> Path().apply { addRoundRect(roundRect) }
    is Outline.Generic -> path
}

/** Контур, сдвинутый на ([dx], [dy]), как новый путь. */
private fun Outline.shifted(dx: Float, dy: Float): Path = Path().apply { addPath(toPath(), Offset(dx, dy)) }
