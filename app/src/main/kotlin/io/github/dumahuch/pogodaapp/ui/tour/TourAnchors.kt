package io.github.dumahuch.pogodaapp.ui.tour

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.relocation.bringIntoView
import io.github.dumahuch.pogodaapp.tour.TourTarget

/** Где сейчас на экране места из подсказок. Метки сами сообщают о себе; пока знакомства нет, это ничего не стоит. */
internal class TourAnchors {
    private val spots = mutableListOf<TourAnchorNode>()

    fun add(spot: TourAnchorNode) {
        spots += spot
    }

    fun remove(spot: TourAnchorNode) {
        spots -= spot
    }

    /** Последняя из меток: пока окна сменяются, уходящее ещё на экране вместе с приходящим. */
    fun spot(target: TourTarget): TourAnchorNode? = spots.lastOrNull { it.target == target && it.placed != null }
}

internal val LocalTourAnchors = staticCompositionLocalOf<TourAnchors?> { null }

/** Отмечает место, о котором говорит подсказка [target]. */
internal fun Modifier.tourAnchor(target: TourTarget): Modifier = this then TourAnchorElement(target)

private data class TourAnchorElement(val target: TourTarget) : ModifierNodeElement<TourAnchorNode>() {
    override fun create() = TourAnchorNode(target)

    override fun update(node: TourAnchorNode) {
        node.target = target
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "tourAnchor"
        value = target
    }
}

internal class TourAnchorNode(var target: TourTarget) :
    Modifier.Node(),
    LayoutAwareModifierNode,
    CompositionLocalConsumerModifierNode,
    ObserverModifierNode {
    private var coordinates: LayoutCoordinates? = null
    private var anchors: TourAnchors? = null

    val placed: LayoutCoordinates? get() = coordinates?.takeIf { isAttached && it.isAttached }

    override fun onAttach() = onObservedReadsChanged()

    override fun onObservedReadsChanged() = observeReads {
        val now = currentValueOf(LocalTourAnchors)
        if (now === anchors) return@observeReads
        anchors?.remove(this)
        now?.add(this)
        anchors = now
    }

    override fun onDetach() {
        anchors?.remove(this)
        anchors = null
        coordinates = null
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
    }

    /** Место в координатах [root]; то, что срезано краем ленты или страницы, не считается. Пусто, если его не видно. */
    fun boundsIn(root: LayoutCoordinates): Rect? {
        val here = placed ?: return null
        if (!root.isAttached) return null
        return root.localBoundingBoxOf(here, clipBounds = true).takeIf { it.width > 0f && it.height > 0f }
    }

    /**
     * Прокручивает страницу так, чтобы было видно место и ещё [above] и [below] пикселей вокруг: там ляжет карточка. Всё
     * вместе не больше [window]: то, что выше окна, прокрутка оставляет как есть, и карточка закрывала бы само место.
     */
    suspend fun reveal(above: Float, below: Float, window: Float) {
        val size = placed?.size ?: return
        val spare = (window - size.height).coerceAtLeast(0f)
        val top = minOf(above, spare)
        bringIntoView { Rect(0f, -top, size.width.toFloat(), size.height + minOf(below, spare - top)) }
    }
}
