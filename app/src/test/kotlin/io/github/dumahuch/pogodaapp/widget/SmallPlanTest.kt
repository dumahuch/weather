package io.github.dumahuch.pogodaapp.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmallPlanTest {
    @Test
    fun singleDigitIsNotLargerThanTwoDigits() {
        // «8°» уже, чем «88°», но размер как у двузначной (решение Димы 08.12).
        val one = SmallPlan.heroSize(0.75f, 1.3f, 116f, 999f, 0.72f)
        val two = SmallPlan.heroSize(1.3f, 1.3f, 116f, 999f, 0.72f)
        assertEquals(two, one, 0.001f)
        // Отрицательная двузначная шире «88°»: мельче.
        assertTrue(SmallPlan.heroSize(1.9f, 1.3f, 116f, 999f, 0.72f) < two)
    }

    @Test
    fun heroLimitedByHeight() {
        assertEquals(50f, SmallPlan.heroSize(1.3f, 1.3f, 500f, 36f, 0.72f), 0.001f)
    }

    @Test
    fun cityShrinksThenDisappearsOrEllipsizes() {
        assertEquals(13f, SmallPlan.citySize(optional = true) { it <= 13f })
        assertNull(SmallPlan.citySize(optional = true) { false })
        assertEquals(SmallPlan.MIN_TEXT, SmallPlan.citySize(optional = false) { false })
    }

    @Test
    fun infoColumnsAlignSecondValuesUnderEachOther() {
        // Значок с числом: зонтик 46, градусник 35; вторые 48 и 61 в 116 dp: широкий промежуток 14 не влезает (46+14+61=121), узкий 8 влезает.
        val narrow = SmallPlan.infoColumns(listOf(listOf(46f, 48f), listOf(35f, 61f)), 116f)
        assertEquals(46f + SmallPlan.INFO_GAP_NARROW, narrow.secondX, 0.001f)
        assertEquals(listOf(true, true), narrow.showSecond)
        // Короткие вторые значения: промежуток широкий.
        val wide = SmallPlan.infoColumns(listOf(listOf(46f, 48f), listOf(35f, 40f)), 116f)
        assertEquals(46f + SmallPlan.INFO_GAP_WIDE, wide.secondX, 0.001f)
    }

    @Test
    fun infoColumnsDropASecondValueThatDoesNotFit() {
        val columns = SmallPlan.infoColumns(listOf(listOf(46f, 48f), listOf(35f, 80f), listOf(40f)), 116f)
        assertEquals(listOf(true, false, false), columns.showSecond)
        assertEquals(SmallPlan.INFO_GAP_WIDE, SmallPlan.infoColumns(emptyList(), 116f).secondX, 0.001f)
    }

    @Test
    fun columnKeepsDaysBySunsetGivingWay() {
        // Значок 24, цифра 25, «↑ ↓» 28, осадки 16, закат 16 (очередь 2); дни 60 в 176 dp.
        val rows = listOf(SmallPlan.Row(24f, 0), SmallPlan.Row(25f, 0), SmallPlan.Row(28f, 0), SmallPlan.Row(16f, 1), SmallPlan.Row(16f, 2))
        val col = SmallPlan.column(rows, 176f, 60f)
        assertTrue(col.days)
        assertEquals(listOf(0, 1, 2, 3), col.keep)
    }

    @Test
    fun columnWithoutRoomForDaysStaysNormal() {
        // С предупреждением дням места нет: дней нет, закат остаётся (как «Обычно»).
        val rows = listOf(SmallPlan.Row(16f, 0), SmallPlan.Row(30f, 0), SmallPlan.Row(25f, 0), SmallPlan.Row(28f, 0), SmallPlan.Row(16f, 1), SmallPlan.Row(16f, 2))
        val col = SmallPlan.column(rows, 176f, 60f)
        assertFalse(col.days)
        assertEquals(rows.indices.toList(), col.keep)
    }

    @Test
    fun columnDropsByQueueAndCentres() {
        val rows = listOf(SmallPlan.Row(60f, 0), SmallPlan.Row(20f, 3), SmallPlan.Row(20f, 1), SmallPlan.Row(20f, 2))
        val col = SmallPlan.column(rows, 100f, null)
        assertEquals(listOf(0, 2), col.keep)
        val top = (100f - 80f - SmallPlan.MIN_GAP) / 2
        assertEquals(listOf(top, top + 60f + SmallPlan.MIN_GAP), col.tops)
    }

    @Test
    fun columnPinsTheTopAndTheBottomGroups() {
        val rows = listOf(SmallPlan.Row(30f, 0), SmallPlan.Row(16f, 0), SmallPlan.Row(18f, 0), SmallPlan.Row(16f, 1))
        val col = SmallPlan.column(rows, 170f, null, split = 2)
        assertEquals(listOf(0f, 30f + SmallPlan.MIN_GAP, 170f - 34f - SmallPlan.MIN_GAP, 170f - 16f), col.tops)
    }
}
