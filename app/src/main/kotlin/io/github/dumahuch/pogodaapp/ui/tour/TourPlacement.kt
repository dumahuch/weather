package io.github.dumahuch.pogodaapp.ui.tour

import androidx.compose.ui.geometry.Rect
import io.github.dumahuch.pogodaapp.tour.TourSide

/** Размеры окна и карточки подсказки в пикселях. [top] и [bottom] границы между системными панелями. */
internal data class TourFrame(val width: Float, val top: Float, val bottom: Float, val gap: Float, val side: Float)

/** Куда встала карточка: верх, левый край и сторона, с которой хвостик показывает на место; пусто, если показывать нечем. */
internal data class TourSpot(val left: Float, val top: Float, val tail: TourSide?)

/**
 * Ставит карточку рядом с окном вокруг показываемого: с нужной стороны, не помещается там, так с другой. Окно бывает выше
 * экрана (почти квадратный экран, крупный шрифт), тогда карточка ложится на него с края, где закроет меньше, без хвостика.
 */
internal fun placeTip(hole: Rect?, cardWidth: Float, cardHeight: Float, frame: TourFrame, prefer: TourSide): TourSpot {
    val middle = (frame.width - cardWidth) / 2
    if (hole == null) return TourSpot(middle, ((frame.top + frame.bottom - cardHeight) / 2).coerceAtLeast(frame.top), null)
    val left = (hole.center.x - cardWidth / 2).coerceIn(frame.side, maxOf(frame.side, frame.width - frame.side - cardWidth))
    val above = hole.top - frame.gap - cardHeight
    val below = hole.bottom + frame.gap
    val fitsAbove = above >= frame.top
    val fitsBelow = below + cardHeight <= frame.bottom
    return when {
        fitsBelow && (prefer == TourSide.Below || !fitsAbove) -> TourSpot(left, below, TourSide.Below)
        fitsAbove -> TourSpot(left, above, TourSide.Above)
        hole.top - frame.top > frame.bottom - hole.bottom -> TourSpot(left, frame.top, null)
        else -> TourSpot(left, (frame.bottom - cardHeight).coerceAtLeast(frame.top), null)
    }
}

/**
 * Наибольшая высота карточки, которой для всего текста нужно [natural]. Рядом с окном она не помещается, но места не меньше
 * [least], так ей достаётся это место, а текст прокручивается: иначе она закрыла бы то, о чём говорит.
 */
internal fun roomForTip(hole: Rect?, natural: Float, least: Float, frame: TourFrame): Float {
    val whole = frame.bottom - frame.top
    if (hole == null) return whole
    val room = maxOf(hole.top - frame.gap - frame.top, frame.bottom - frame.gap - hole.bottom)
    return if (natural > room && room >= least) room else whole
}

/** Окно вокруг места: чуть шире самого места, но не за край экрана. */
internal fun holeAround(target: Rect, outset: Float, frame: TourFrame, edge: Float): Rect = Rect(
    left = (target.left - outset).coerceAtLeast(edge),
    top = (target.top - outset).coerceAtLeast(frame.top - outset),
    right = (target.right + outset).coerceAtMost(frame.width - edge),
    bottom = (target.bottom + outset).coerceAtMost(frame.bottom),
)
