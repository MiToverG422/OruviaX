package com.mi.couiopen17

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PickerTest {
    @Test fun circularRangesNeedMoreValuesThanVisibleRows() {
        assertNull(PickerRange(1..3, true, 3).offset(3, 1))
        assertNull(PickerRange(1..30, false, 3).offset(1, -1))
        val months = PickerRange(1..12, true, 3)
        assertEquals(12, months.offset(1, -1))
        assertEquals(1, months.offset(12, 1))
        assertEquals(Int.MIN_VALUE, PickerRange(Int.MIN_VALUE..Int.MAX_VALUE, true, 3).offset(Int.MAX_VALUE, 1))
    }

    @Test fun halfRowsReturnToThePreviousStopAndFlingUsesRawPixelThresholds() {
        assertEquals(-50, pickerCorrection(50, 100))
        assertEquals(49, pickerCorrection(51, 100))
        assertEquals(-49, pickerCorrection(-51, 100))
        fun fling(speed: Float) = pickerFling(speed, 3.5f, .015f, 157, 0, 0)
        assertNull(fling(750f))
        assertNotNull(fling(-751f))
        assertEquals(fling(5000f), fling(9000f))
        assertEquals(-fling(2000f)!!.distance, fling(-2000f)!!.distance)
        assertEquals(0, fling(5000f)!!.distance % 157)
    }

    @Test fun changingYearOrMonthClampsBeforeApplyingTheInclusiveBounds() {
        val min = LocalDate.of(2023, 11, 18)
        val max = LocalDate.of(2025, 3, 3)
        val leap = PickerDate(LocalDate.of(2024, 2, 29), min, max)
        assertEquals(1..29, leap.days)
        assertEquals(LocalDate.of(2025, 2, 28), leap.select(DatePart.Year, 2025))
        assertEquals(min, leap.select(DatePart.Year, 2023))
        assertEquals(11..12, PickerDate(min, min, max).months)
        assertEquals(1..3, PickerDate(max, min, max).days)
        val january = PickerDate(LocalDate.of(2024, 1, 31), min, max)
        assertEquals(leap.date, january.select(DatePart.Month, 2))
        val oneMonth = PickerDate(min, min, min.plusDays(3))
        assertEquals(11..11, oneMonth.months)
        assertEquals(18..21, oneMonth.days)
    }

    @Test fun localeOrderIgnoresQuotedLiteralsAndDuplicateTokens() {
        assertEquals(listOf(DatePart.Year, DatePart.Month, DatePart.Day), datePickerOrder("yyyy年M月dd日"))
        assertEquals(listOf(DatePart.Month, DatePart.Day, DatePart.Year), datePickerOrder("MMMM d, yyyy"))
        assertEquals(listOf(DatePart.Day, DatePart.Month, DatePart.Year), datePickerOrder("dd 'de y' LLLL yyyy"))
    }
}
