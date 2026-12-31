package com.mi.couiopen17

import androidx.compose.ui.unit.IntOffset
import org.junit.Assert.*
import org.junit.Test

class HistoryLayoutTest {
    private fun flow(vararg widths: Int, open: Boolean = false) =
        historyLayout(widths.toList(), width = 160, size = 28, gap = 8, expanded = open)

    @Test fun exactFitOfTheLastChipNeedsNoArrow() {
        val result = flow(76, 76, 60, 92)
        assertEquals(listOf(IntOffset.Zero, IntOffset(84, 0), IntOffset(0, 36), IntOffset(68, 36)), result.positions)
        assertEquals(64, result.height)
        assertNull(result.toggle)
    }

    @Test fun overflowReservesOneGapAndButtonOnRowTwo() {
        val result = flow(160, 124, 80, 76)
        assertEquals(2, result.positions.size)
        assertEquals(IntOffset(132, 36), result.toggle)
        assertEquals(64, result.height)
        val expanded = flow(160, 124, 80, 76, open = true)
        assertEquals(4, expanded.positions.size)
        assertEquals(IntOffset(84, 108), expanded.toggle)
    }

    @Test fun collapseButtonCanWrapToItsOwnLine() {
        val result = flow(160, 160, 160, open = true)
        assertEquals(IntOffset(0, 108), result.toggle)
        assertEquals(136, result.height)
    }

    @Test fun displayLimitPreservesShortTermsAndSurrogatePairs() {
        assertEquals("1234567890123", historyLabel("1234567890123"))
        assertEquals("1234567890123...", historyLabel("12345678901234"))
        assertEquals("123456789012...", historyLabel("123456789012📱"))
    }
}
