package com.mi.couiopen17

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class PopupRowLayoutTest {
    @Test fun mixedPopupMovesTheSameMaskBetweenChoicesAndRows() {
        val rows = PopupRows(5, 3)
        rows.measure(0, 52)
        rows.measure(1, 40)
        rows.choices[0] = IntRect(12, 0, 71, 40)
        rows.choices[1] = IntRect(79, 0, 138, 40)
        rows.choices[2] = IntRect(146, 0, 204, 40)
        assertEquals(5, rows.choiceAt(12f, 0f, 0))
        assertEquals(-1, rows.choiceAt(74f, 12f, 0)) // gutter
        assertEquals(-1, rows.choiceAt(100f, 40f, 0)) // divider
        assertEquals(6, rows.choiceAt(100f, 29f, 10))
        assertEquals(1, rows.indexAt(42f, 10))
        val first = rows.choiceBounds(5, 10, 216, 8, 17f)
        val second = rows.choiceBounds(6, 10, 216, 8, 17f)
        assertEquals(PopupRowBounds(-10f, 40f, 17f, 3f, 4f, 137f), first)
        assertEquals(PopupRowBounds(-10f, 40f, 17f, 3f, 37.5f, 103.5f), first.toward(second, .5f))
        assertEquals(PopupRowBounds(42f, 40f), second.toward(rows.bounds(1, 10, 28f), 1f))
        rows.choices.reverse()
        assertEquals(7, rows.choiceAt(12f, 0f, 0)) // mirrored row
    }

    @Test fun hitTestingAndMaskUseTheSameMeasuredHeights() {
        val rows = PopupRows(3)
        rows.measure(0, 40)
        rows.measure(1, 72)
        rows.measure(2, 40)
        assertEquals(-1, rows.indexAt(-1f, 0))
        assertEquals(0, rows.indexAt(39.9f, 0))
        assertEquals(1, rows.indexAt(40f, 0))
        assertEquals(1, rows.indexAt(111.9f, 0))
        assertEquals(2, rows.indexAt(112f, 0))
        assertEquals(-1, rows.indexAt(152f, 0))
        assertEquals(1, rows.indexAt(0f, 55))
        assertEquals(PopupRowBounds(-15f, 72f), rows.bounds(1, 55, 28f))
        assertEquals(PopupRowBounds(57f, 40f), rows.bounds(2, 55, 28f))
        rows.measure(1, 94)
        assertEquals(1, rows.indexAt(57f, 55))
        assertEquals(PopupRowBounds(79f, 40f), rows.bounds(2, 55, 28f))
    }

    @Test fun maskAnimatesBothBoundsAndShapeAndUsesTheReducedInnerRadius() {
        val rows = PopupRows(2)
        rows.measure(0, 40)
        rows.measure(1, 72)
        rows.multiline[1] = true
        val regular = popupMultilineRadius(menuContourForLevel(1))
        val reduced = popupMultilineRadius(menuContourForLevel(0))
        assertEquals(28.dp, regular)
        assertEquals(20.dp, reduced)
        assertEquals(PopupRowBounds(40f, 72f, 20f, 3f), rows.bounds(1, 0, reduced.value))

        val start = rows.bounds(0, 0, regular.value)
        val end = rows.bounds(1, 0, regular.value)
        assertEquals(PopupRowBounds(20f, 56f, 24f, 2f), start.toward(end, .5f))
        assertEquals(24f, PopupRowBounds(0f, 52f, 22f, 1.5f).roundRadius(26f), .001f)
        assertEquals(20f, PopupRowBounds(0f, 40f, 28f, 3f).roundRadius(20f), .001f)
    }

    @Test fun menuFitsVisibleWindowAndFlipsOnlyWhenNecessary() {
        val available = IntRect(16, 40, 395, 800)
        val anchor = IntRect(380, 80, 408, 120)
        val menu = IntSize(168, 160)
        assertEquals(IntOffset(227, 128), popupPosition(available, anchor, 398f, menu, 8))
        assertEquals(IntOffset(16, 532), popupPosition(available, IntRect(0, 700, 40, 740), 12f, menu, 8))
        assertEquals(IntOffset(16, 40), popupPosition(available, anchor, 16f, IntSize(168, 760), 8))
    }
}
