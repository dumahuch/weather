package io.github.dumahuch.pogodaapp.ui.tour

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.tour.TourSide
import io.github.dumahuch.pogodaapp.tour.TourTarget
import io.github.dumahuch.pogodaapp.ui.components.Scene
import io.github.dumahuch.pogodaapp.ui.components.SceneAction
import io.github.dumahuch.pogodaapp.ui.components.SceneCard
import io.github.dumahuch.pogodaapp.ui.components.SceneMaxWidth
import io.github.dumahuch.pogodaapp.ui.sky.SkyPause
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/**
 * Знакомство и «Что нового» поверх приложения: затемнение с окном вокруг показываемого и карточка. Само приложение под ним
 * настоящее, со своей погодой; нажатия до него не доходят. [free]: поверх приложения нет ничего другого. Значки системных
 * панелей на затемнении светлые, потом снова по небу ([darkInk]).
 */
@Composable
internal fun TourLayer(tour: TourModel, anchors: TourAnchors, free: Boolean, darkInk: Boolean, onDarkIcons: (Boolean) -> Unit) {
    // Окно с вопросом системы (место, уведомления) или наше об ошибке забирает фокус: тогда ждём. Пауза нужна, чтобы
    // следующее из них успело появиться и чтобы человек сначала увидел погоду.
    val quiet = free && tour.calm && LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(quiet) {
        if (!quiet) return@LaunchedEffect
        delay(QUIET_MS)
        tour.greet()
    }
    val show = tour.show
    val open = show != null
    LaunchedEffect(open, darkInk) { onDarkIcons(darkInk && !open) }
    BackHandler(enabled = open) { tour.back() }
    // Пока слой гаснет, на нём остаётся последнее показанное.
    val kept = remember { Kept() }
    if (show != null) kept.show = show
    AnimatedVisibility(open, enter = fadeIn(tween(LAYER_IN_MS)), exit = fadeOut(tween(LAYER_OUT_MS))) {
        val dim by animateColorAsState(DimColor.copy(alpha = if (kept.show is TourShow.Tip) TIP_DIM else CARD_DIM), label = "tourDim")
        Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }) {
            when (val now = kept.show) {
                null -> Unit
                is TourShow.Tip -> TipLayer(now, anchors, { dim }, tour::next, tour::back, tour::close) { onDarkIcons(false) }
                TourShow.Offer -> BottomCard({ dim }) {
                    SceneCard(
                        Scene.Welcome,
                        title = stringResource(R.string.tour_offer_title),
                        text = stringResource(R.string.tour_offer_text),
                        primary = SceneAction(stringResource(R.string.tour_offer_yes), tour::start),
                        secondary = SceneAction(stringResource(R.string.tour_offer_no), tour::close),
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                    )
                }
                is TourShow.Novelty -> BottomCard({ dim }) { NewsCard(now.news, onClose = tour::close, onTour = tour::start) }
            }
        }
    }
}

/** Последнее показанное; не состояние: меняется только вместе с тем, что его читает. */
private class Kept(var show: TourShow? = null)

/** Карточка у нижнего края поверх всего затемнённого экрана. */
@Composable
private fun BottomCard(dim: () -> Color, card: @Composable () -> Unit) {
    BoxWithConstraints(
        Modifier.fillMaxSize().drawBehind { drawRect(dim()) }.safeDrawingPadding().padding(horizontal = CardSides, vertical = CardEdge),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(Modifier.heightIn(max = maxHeight)) { card() }
    }
}

/**
 * Подсказка: сначала прежняя карточка гаснет, приложение открывает нужный экран, и когда место на нём перестало двигаться,
 * вокруг него открывается окно и проявляется карточка. Дальше окно идёт за местом каждый кадр.
 */
@Composable
private fun TipLayer(
    tip: TourShow.Tip,
    anchors: TourAnchors,
    dim: () -> Color,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onOpened: () -> Unit,
) {
    var shown by remember { mutableStateOf(tip) }
    var hole by remember { mutableStateOf<Rect?>(null) }
    val share = remember { Animatable(0f) }
    val place = remember { TipPlace() }
    val opened by rememberUpdatedState(onOpened)
    // Виджет рисуется, пока идут первые подсказки: к своей он готов.
    val widget = rememberWidgetSample()
    val density = LocalDensity.current
    LaunchedEffect(tip) {
        share.animateTo(0f, tween(HIDE_MS))
        shown = tip
        hole = null
        val target = tip.step.target
        hole = target?.let { settledPlace(anchors, it, tip.step.side, place, with(density) { (TipGap * 2).toPx() }) }
        // «Карта», уходя, вернула значкам системных панелей цвет неба.
        opened()
        launch { share.animateTo(1f, tween(SHOW_MS)) }
        while (target != null) {
            withFrameNanos { }
            place.boundsOf(anchors, target)?.let { hole = it }
        }
    }
    // Нажатие мимо времени (карточка ещё гаснет или проявляется) не перескакивает через подсказку.
    fun settled(action: () -> Unit): () -> Unit = { if (!share.isRunning && share.value == 1f) action() }
    val top = WindowInsets.statusBars.getTop(density)
    val bottom = WindowInsets.navigationBars.getBottom(density)
    Layout(
        content = {
            TipTail()
            TipCard(shown, widget, onNext = settled(onNext), onBack = settled(onBack), onClose = onClose, modifier = Modifier.graphicsLayer { alpha = share.value })
        },
        modifier = Modifier
            .fillMaxSize()
            .onPlaced { place.root = it }
            .then(if (hole != null) Modifier.testTag(TOUR_HOLE_TAG) else Modifier)
            .drawBehind { drawDim(dim(), hole?.let { around(it, shown.step.target, frame(size.width, size.height, top, bottom)) }, radiusOf(shown.step.target), share.value) },
    ) { (tailOf, cardOf), constraints ->
        val frame = frame(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), top, bottom)
        val cardWidth = minOf(constraints.maxWidth - 2 * CardSides.roundToPx(), SceneMaxWidth.roundToPx())
        val around = hole?.let { around(it, shown.step.target, frame) }
        val room = roomForTip(around, cardOf.maxIntrinsicHeight(cardWidth).toFloat(), LeastCard.toPx(), frame)
        val card = cardOf.measure(Constraints(minWidth = cardWidth, maxWidth = cardWidth, maxHeight = room.toInt().coerceAtLeast(0)))
        val tail = tailOf.measure(Constraints())
        place.cardHeight = card.height
        layout(constraints.maxWidth, constraints.maxHeight) {
            val spot = placeTip(around, card.width.toFloat(), card.height.toFloat(), frame, shown.step.side)
            if (spot.tail != null && around != null) {
                val inset = TailInset.toPx()
                val x = around.center.x.coerceIn(spot.left + inset, spot.left + card.width - inset)
                val y = if (spot.tail == TourSide.Below) spot.top + TailDip.toPx() else spot.top + card.height - TailDip.toPx()
                tail.placeWithLayer((x - tail.width / 2f).roundToInt(), (y - tail.height / 2f).roundToInt()) { alpha = share.value }
            }
            card.place(spot.left.roundToInt(), spot.top.roundToInt())
        }
    }
}

/** Что известно о раскладке подсказки: корень слоя и высота карточки. */
private class TipPlace {
    var root: LayoutCoordinates? = null
    var cardHeight = 0

    fun boundsOf(anchors: TourAnchors, target: TourTarget): Rect? = root?.let { anchors.spot(target)?.boundsIn(it) }
}

/**
 * Ждёт, пока место [target] появится, прокручивает к нему страницу и ждёт, пока оно не встанет. Не дождались (страница не
 * открылась): пусто, и карточка встанет посередине, показ на этом не застрянет.
 */
private suspend fun settledPlace(anchors: TourAnchors, target: TourTarget, side: TourSide, place: TipPlace, gap: Float): Rect? {
    withTimeoutOrNull(SETTLE_LIMIT_MS) {
        // Не раньше второго кадра: к нему карточка с новым текстом уже измерена, а приложение начало открывать экран.
        repeat(2) { withFrameNanos { } }
        while (anchors.spot(target) == null || SkyPause.active) withFrameNanos { }
        val room = place.cardHeight + gap
        val window = place.root?.size?.height?.toFloat() ?: 0f
        // Карточка снизу: место важнее просвета над ним, поэтому сверху просим только малое.
        anchors.spot(target)?.reveal(if (side == TourSide.Above) room else gap / 2, if (side == TourSide.Below) room else gap, window - 2 * gap)
        var last: Rect? = null
        var still = 0
        while (still < STILL_FRAMES) {
            withFrameNanos { }
            val now = place.boundsOf(anchors, target)
            still = if (now != null && now == last && !SkyPause.active) still + 1 else 0
            last = now
        }
    }
    return place.boundsOf(anchors, target)
}

private fun Density.frame(width: Float, height: Float, top: Int, bottom: Int) =
    TourFrame(width, top = top + CardEdge.toPx(), bottom = height - bottom - CardEdge.toPx(), gap = TipGap.toPx(), side = CardSides.toPx())

private fun Density.around(target: Rect, what: TourTarget?, frame: TourFrame): Rect =
    holeAround(target, if (what == TourTarget.Place) PlaceOutset.toPx() else HoleOutset.toPx(), frame, HoleEdge.toPx())

/** Скругление окна по макету: у того, что показано, скругление на отступ меньше. */
private fun radiusOf(target: TourTarget?): Dp = when (target) {
    TourTarget.Captions -> 20.dp
    TourTarget.Rain -> 18.dp
    else -> 28.dp
}

/** Затемнение [dim] с окном [hole]; [share] насколько окно открылось. */
private fun DrawScope.drawDim(dim: Color, hole: Rect?, radius: Dp, share: Float) {
    if (hole == null || share <= 0f) {
        drawRect(dim)
        return
    }
    val corner = CornerRadius(minOf(radius.toPx(), hole.height / 2, hole.width / 2))
    val window = RoundRect(hole, corner)
    val outside = Path().apply {
        fillType = PathFillType.EvenOdd
        addRect(Rect(0f, 0f, size.width, size.height))
        addRoundRect(window)
    }
    drawPath(outside, dim)
    if (share < 1f) drawPath(Path().apply { addRoundRect(window) }, dim.copy(alpha = dim.alpha * (1f - share)))
    drawRoundRect(Color.White.copy(alpha = share), hole.topLeft, hole.size, corner, Stroke(HoleLine.toPx()))
}

/** Метка для проверки: вокруг показываемого открыто окно. */
internal const val TOUR_HOLE_TAG = "tourHole"

private val DimColor = Color(0xFF0B1220)

/** Затемнение под карточкой на весь экран и под подсказкой с окном. */
private const val CARD_DIM = 0.45f
private const val TIP_DIM = 0.62f

/** Погода на виду столько, прежде чем встречать. */
private const val QUIET_MS = 1_200L
private const val LAYER_IN_MS = 220
private const val LAYER_OUT_MS = 160
private const val HIDE_MS = 120
private const val SHOW_MS = 200

/** Столько кадров подряд место стоит, значит, экран открылся; дольше [SETTLE_LIMIT_MS] не ждём. */
private const val STILL_FRAMES = 8
private const val SETTLE_LIMIT_MS = 2_500L

private val CardSides = 16.dp
private val CardEdge = 12.dp

/** От окна до карточки: хвостик закрывает половину. */
private val TipGap = 18.dp
private val HoleOutset = 6.dp
private val PlaceOutset = 4.dp
private val HoleEdge = 8.dp
private val HoleLine = 2.5.dp

/** Ниже этого карточка с прокруткой текста неудобна: пусть лучше ляжет на показываемое. */
private val LeastCard = 200.dp

/** Насколько середина хвостика внутри карточки и как близко он подходит к её краям. */
private val TailDip = 2.dp
private val TailInset = 32.dp
