package io.github.dumahuch.pogodaapp.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class SliceAxisTest {
    @Test
    fun sameLengthIsOnePiece() {
        assertEquals(listOf(SlicePiece(0, 240, 0, 240)), sliceAxis(240, 240))
    }

    @Test
    fun grownKeepsEdgesAndStretchesOnlyMiddle() {
        assertEquals(
            listOf(SlicePiece(0, 119, 0, 119), SlicePiece(119, 2, 119, 1762), SlicePiece(121, 119, 1881, 119)),
            sliceAxis(240, 2000),
        )
    }

    @Test
    fun shrunkPiecesStayInsideAndFillTarget() {
        val pieces = sliceAxis(2000, 241)
        assertEquals(241, pieces.sumOf { it.toSize })
        assertEquals(2000, pieces.last().from + pieces.last().fromSize)
        assertEquals(120, pieces.first().toSize)
    }

    @Test
    fun noRoomMeansNothingOutside() {
        assertEquals(0, sliceAxis(240, 0).size)
    }
}
