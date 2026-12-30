package io.github.dumahuch.pogodaapp.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Общая фигура часа и панели: у края вкладка вровень с панелью, форма меняется непрерывно (Дима 03.12.2026). */
class HourBlockGeometryTest {

    private val bodyLeft = 16f
    private val bodyRight = 346f
    private val column = 60f
    private val inset = 2f
    private val tabRadius = 14f
    private val bodyRadius = 18f
    private val fillet = 14f
    private val snap = 10.5f

    private fun at(columnLeft: Float) = HourBlockGeometry.edges(
        columnLeft, columnLeft + column, bodyLeft, bodyRight, inset, tabRadius, bodyRadius, fillet, snap,
    )

    @Test
    fun firstColumnSitsFlushWithTheLeftEdge() {
        val e = at(bodyLeft)!!
        assertEquals(bodyLeft, e.tabLeft, 1e-6f)
        assertEquals(0f, e.leftCorner, 1e-6f)
        assertEquals(0f, e.leftFillet, 1e-6f)
        assertEquals(bodyRadius, e.rightCorner, 1e-6f)
        assertEquals(fillet, e.rightFillet, 1e-6f)
        assertEquals(bodyLeft + column - inset, e.tabRight, 1e-6f)
    }

    @Test
    fun edgeColumnAtRestLeavesNoStep() {
        // Лента отступает от панели на 8, вкладка от колонки на 2: зазор 10 в покое даёт прямой край.
        val first = at(bodyLeft + 8f)!!
        assertEquals(bodyLeft, first.tabLeft, 1e-6f)
        assertEquals(0f, first.leftFillet, 1e-6f)
        val last = at(bodyRight - column - 8f)!!
        assertEquals(bodyRight, last.tabRight, 1e-6f)
        assertEquals(0f, last.rightFillet, 1e-6f)
    }

    @Test
    fun lastColumnSitsFlushWithTheRightEdge() {
        val e = at(bodyRight - column)!!
        assertEquals(bodyRight, e.tabRight, 1e-6f)
        assertEquals(0f, e.rightCorner, 1e-6f)
        assertEquals(0f, e.rightFillet, 1e-6f)
        assertEquals(bodyRadius, e.leftCorner, 1e-6f)
        assertEquals(fillet, e.leftFillet, 1e-6f)
    }

    @Test
    fun middleColumnKeepsItsInsetAndFullRadii() {
        val e = at(150f)!!
        assertEquals(152f, e.tabLeft, 1e-6f)
        assertEquals(150f + column - inset, e.tabRight, 1e-6f)
        assertEquals(tabRadius, e.tabRadius, 1e-6f)
        assertEquals(bodyRadius, e.leftCorner, 1e-6f)
        assertEquals(fillet, e.leftFillet, 1e-6f)
        assertEquals(bodyRadius, e.rightCorner, 1e-6f)
        assertEquals(fillet, e.rightFillet, 1e-6f)
    }

    @Test
    fun shapeChangesContinuouslyWhileTheStripScrolls() {
        val step = 0.25f
        // Подтягивание вкладки к краю делает её до полутора раз быстрее прокрутки, скачков нет.
        val limit = step * 1.5f
        var previous: HourBlockEdges? = null
        var x = bodyLeft - column - 10f
        while (x <= bodyRight + 10f) {
            val e = at(x)
            val before = previous
            if (e != null && before != null) {
                assertTrue("край вкладки не прыгает на ${x}", abs(e.tabLeft - before.tabLeft) <= limit)
                assertTrue(abs(e.tabRight - before.tabRight) <= limit)
                assertTrue(abs(e.leftCorner - before.leftCorner) <= limit)
                assertTrue(abs(e.rightCorner - before.rightCorner) <= limit)
                assertTrue(abs(e.leftFillet - before.leftFillet) <= limit)
                assertTrue(abs(e.rightFillet - before.rightFillet) <= limit)
            }
            previous = e
            x += step
        }
    }

    @Test
    fun cornersAndFilletsFitIntoTheGapOnEachSide() {
        var x = bodyLeft - column + 1f
        while (x < bodyRight) {
            val e = at(x)
            if (e != null) {
                assertTrue(e.tabLeft >= bodyLeft - 1e-4f && e.tabRight <= bodyRight + 1e-4f)
                assertTrue(e.leftCorner + e.leftFillet <= e.tabLeft - bodyLeft + 1e-3f)
                assertTrue(e.rightCorner + e.rightFillet <= bodyRight - e.tabRight + 1e-3f)
            }
            x += 0.5f
        }
    }

    @Test
    fun columnPartlyOutsideIsTrimmedToThePanel() {
        val e = at(bodyLeft - 30f)!!
        assertEquals(bodyLeft, e.tabLeft, 1e-6f)
        assertEquals(bodyLeft + 30f - inset, e.tabRight, 1e-6f)
        assertEquals(0f, e.leftCorner, 1e-6f)
        val narrow = at(bodyLeft - 55f)
        assertNotNull(narrow)
        assertEquals(3f, narrow!!.tabRight - narrow.tabLeft, 1e-5f)
        assertEquals(1.5f, narrow.tabRadius, 1e-5f)
    }

    @Test
    fun columnFullyOutsideLeavesOnlyThePanel() {
        assertNull(at(bodyLeft - column - 1f))
        assertNull(at(bodyRight + 1f))
    }
}
