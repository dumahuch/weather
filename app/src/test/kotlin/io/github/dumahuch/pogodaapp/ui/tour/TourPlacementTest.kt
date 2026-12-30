package io.github.dumahuch.pogodaapp.ui.tour

import androidx.compose.ui.geometry.Rect
import io.github.dumahuch.pogodaapp.tour.TourSide
import org.junit.Assert.assertEquals
import org.junit.Test

class TourPlacementTest {
    private val frame = TourFrame(width = 412f, top = 36f, bottom = 880f, gap = 18f, side = 16f)

    private fun place(hole: Rect?, height: Float, side: TourSide, width: Float = 380f, frame: TourFrame = this.frame) = placeTip(hole, width, height, frame, side)

    @Test
    fun theCardStandsWhereTheMockupPutsIt() {
        assertEquals(TourSpot(16f, 80f, TourSide.Below), place(Rect(16f, 6f, 206f, 62f), 190f, TourSide.Below))
        assertEquals(TourSpot(16f, 206f, TourSide.Above), place(Rect(14f, 414f, 398f, 826f), 190f, TourSide.Above))
    }

    @Test
    fun withoutRoomItGoesToTheOtherSide() {
        assertEquals(TourSide.Above, place(Rect(14f, 600f, 398f, 800f), 190f, TourSide.Below).tail)
        assertEquals(TourSide.Below, place(Rect(14f, 60f, 398f, 200f), 190f, TourSide.Above).tail)
    }

    /** Окно выше экрана: карточка ложится на край, где закроет меньше, и целиком на экране. */
    @Test
    fun aHoleThatFillsTheScreenIsCoveredFromTheEmptierEdge() {
        assertEquals(TourSpot(16f, 36f, null), place(Rect(14f, 200f, 398f, 860f), 190f, TourSide.Below))
        assertEquals(TourSpot(16f, 690f, null), place(Rect(14f, 40f, 398f, 760f), 190f, TourSide.Above))
    }

    @Test
    fun aTallCardTakesTheRoomBesideTheHoleIfItIsEnough() {
        val hole = Rect(14f, 180f, 398f, 300f)
        assertEquals("рядом 562, помещается", 844f, roomForTip(hole, 440f, 200f, frame))
        assertEquals("не помещается: прокрутка", 562f, roomForTip(hole, 700f, 200f, frame))
        assertEquals("рядом тесно: на показываемое", 844f, roomForTip(Rect(14f, 100f, 398f, 800f), 440f, 200f, frame))
        assertEquals(844f, roomForTip(null, 440f, 200f, frame))
    }

    @Test
    fun withoutAHoleItIsInTheMiddle() = assertEquals(TourSpot(16f, 363f, null), place(null, 190f, TourSide.Below))

    /** Широкое окно: карточка стоит у места, а не посередине окна, и не выходит за край. */
    @Test
    fun onAWideWindowTheCardFollowsTheHole() {
        val wide = frame.copy(width = 840f)
        assertEquals(404f, place(Rect(780f, 300f, 830f, 500f), 100f, TourSide.Below, width = 420f, frame = wide).left)
        assertEquals(16f, place(Rect(20f, 60f, 200f, 110f), 100f, TourSide.Below, width = 420f, frame = wide).left)
    }

    @Test
    fun theHoleStaysOnScreen() =
        assertEquals(Rect(8f, 30f, 404f, 880f), holeAround(Rect(0f, 0f, 412f, 2000f), 6f, frame, 8f))
}
