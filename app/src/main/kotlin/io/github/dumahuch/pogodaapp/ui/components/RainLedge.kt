package io.github.dumahuch.pogodaapp.ui.components

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo

/**
 * Карточки и кнопки экрана, о которые бьётся дождь на небе: где они в окне (пиксели) и когда их рисовали последний раз.
 * Карточку на невидимой вкладке не рисуют (и не размещают), поэтому она дождь не ловит.
 */
class RainLedges {
    internal class Entry(val id: Long) {
        var left = 0f
        var top = 0f
        var right = 0f
        var bottom = 0f
        var seen = 0L

        /** Насколько карточка видна (0…1), если она гаснет и проявляется; пусто: всегда видна. Читается при рисовании слоя дождя. */
        var fade: (() -> Float)? = null

        /** Удары дождя о верхнюю кромку (x в dp от левого края), ещё не забранные стеклом карточки. */
        val hits = ArrayList<Double>()

        /** Куда упали капли, сорвавшиеся с карточки выше (x в dp от левого края): на стекле от них остаётся капля. */
        val landed = ArrayList<Double>()

        /** Капли, стёкшие по стеклу за нижнюю кромку: пары (x в dp от левого края, радиус dp). */
        val drains = ArrayList<Double>()

        /** Стекло карточки запотело и хочет знать пути стекающих капель (пока `false`, они не записываются). */
        var wantsTrails = false

        /** Пути стекающих капель, ещё не забранные туманом: пятёрки (x1, y1, x2, y2 в dp от левого верхнего угла, полуширина следа dp). */
        val trails = ArrayList<Double>()
    }

    private val entries = ArrayList<Entry>()

    internal fun add(entry: Entry) {
        if (entry !in entries) entries += entry
    }

    internal fun remove(entry: Entry) {
        entries -= entry
    }

    /** Запись карточки с такими границами в окне (пиксели), если она есть: так стекло находит свою кромку. */
    internal fun at(left: Float, top: Float, right: Float, bottom: Float): Entry? = entries.firstOrNull {
        kotlin.math.abs(it.left - left) < MATCH_PX && kotlin.math.abs(it.top - top) < MATCH_PX &&
            kotlin.math.abs(it.right - right) < MATCH_PX && kotlin.math.abs(it.bottom - bottom) < MATCH_PX
    }

    /** Карточки, нарисованные не раньше [since] (время [System.nanoTime]). */
    internal fun fresh(since: Long): List<Entry> = entries.filter { it.seen != 0L && it.seen >= since && it.right > it.left }
}

/**
 * Видны ли сейчас карточки этой части экрана. Колода вкладок под страницей («Orte», «Einstellungen») остаётся нарисованной,
 * только прозрачной и сдвинутой; без этого знака её карточки считались бы живыми, и дождь ловили бы невидимые карточки
 * главного экрана: под ними висели бы капли посреди чужой страницы. Читается при рисовании.
 */
val LocalRainLedgesLive = staticCompositionLocalOf<() -> Boolean> { { true } }

private var nextId = 1L

/** Допуск сравнения границ карточки и её стекла, пиксели. */
private const val MATCH_PX = 2f

/** Карточка ловит дождь с неба: брызги о верхнюю кромку, капли под нижней. Без дождя ничего не делает. */
internal fun Modifier.rainLedge(rain: RainOnGlass?, fade: (() -> Float)? = null): Modifier =
    if (rain == null) this else this then RainLedgeElement(rain, fade)

private class RainLedgeElement(val rain: RainOnGlass, val fade: (() -> Float)?) : ModifierNodeElement<RainLedgeNode>() {
    override fun create() = RainLedgeNode(rain, fade)

    override fun update(node: RainLedgeNode) = node.update(rain, fade)

    override fun equals(other: Any?): Boolean = other is RainLedgeElement && other.rain === rain && other.fade === fade

    override fun hashCode(): Int = System.identityHashCode(rain) * 31 + System.identityHashCode(fade)

    override fun InspectorInfo.inspectableProperties() {
        name = "rainLedge"
    }
}

private class RainLedgeNode(private var rain: RainOnGlass, fade: (() -> Float)?) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode, CompositionLocalConsumerModifierNode {

    private val entry = RainLedges.Entry(nextId++).also { it.fade = fade }

    fun update(rain: RainOnGlass, fade: (() -> Float)?) {
        entry.fade = fade
        if (rain.ledges !== this.rain.ledges) {
            this.rain.ledges.remove(entry)
            rain.ledges.add(entry)
        }
        this.rain = rain
        invalidateDraw()
    }

    override fun onAttach() {
        rain.ledges.add(entry)
    }

    override fun onDetach() {
        rain.ledges.remove(entry)
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val p = coordinates.positionInRoot()
        entry.left = p.x
        entry.top = p.y
        entry.right = p.x + coordinates.size.width
        entry.bottom = p.y + coordinates.size.height
    }

    override fun ContentDrawScope.draw() {
        // Часы читаются при рисовании: пока карточка на экране и дождь идёт, она перерисовывается и отмечается каждый шаг.
        if (rain.clock.value.isFinite() && currentValueOf(LocalRainLedgesLive)()) entry.seen = System.nanoTime()
        drawContent()
    }
}
