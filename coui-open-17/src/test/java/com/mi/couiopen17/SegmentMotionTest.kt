package com.mi.couiopen17

import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmentMotionTest {
    @Test fun measureLongLabelsBeforeSharingAndPreserveOriginalOrder() {
        assertEquals(listOf(100, 100, 100), segmentWidths(300, listOf(52, 66, 79)))
        assertEquals(listOf(60, 170, 70), segmentWidths(300, listOf(52, 170, 62)))
        assertEquals(listOf(84, 52, 84), segmentWidths(220, listOf(190, 52, 250)))
        assertEquals(listOf(35, 35), segmentWidths(70, listOf(80, 100)))
    }

    @Test fun hitTestUsesPhysicalBoundsAndTheSwitchMarginOnlyDuringDrag() {
        fun geometry(rtl: Boolean) = SegmentGeometry(IntSize(308, 40), 4, listOf(60, 170, 70), 1f, rtl)
        val ltr = geometry(false)
        val rtl = geometry(true)
        assertEquals(34f, ltr.center(0), 0f)
        assertEquals(274f, rtl.center(0), 0f)
        assertEquals(1, ltr.indexAt(65f, false))
        assertEquals(-1, ltr.indexAt(65f, true))
        assertEquals(1, ltr.indexAt(69f, true))
        assertEquals(-1, rtl.indexAt(243f, true))
        assertEquals(1, rtl.indexAt(239f, true))
        assertEquals(-1, rtl.indexAt(309f, false))
    }

    @Test fun scaleAndElasticTravelDependOnSize() {
        assertEquals(.85f, segmentPressScale(40f, 40f, 2f), .001f)
        assertEquals(.97f, segmentPressScale(300f, 300f, 2f), .001f)
        assertEquals(segmentPressScale(80f, 40f, 1f), segmentPressScale(280f, 140f, 3.5f), .001f)
        assertEquals(.55f, segmentWidthParam(100f, 200f, .6f, .4f), .001f)
        assertEquals(.4f, segmentWidthParam(200f, 100f, .5f, .1f), .001f)
        assertEquals(-3f, segmentPull(-100f, 4), .001f)
        assertTrue(segmentPull(10000f, 12) < 12f)
        assertEquals(0f, segmentPull(300f, 0), 0f)
    }

    @Test fun segmentUsesItsOwnDayAndNightGlassAndStroke() {
        assertEquals(ChromeGlass(25f, 0x7F333333, ChromeBlend.ColorDodge, 0x99EFEFEF.toInt(), ChromeBlend.Luminosity),
            segmentGlass(false))
        assertEquals(ChromeGlass(25f, 0x7F7F7F7F, ChromeBlend.Overlay, 0x99262626.toInt(), ChromeBlend.Luminosity),
            segmentGlass(true))
        assertEquals(ChromeStroke(2.5f, .6f, .15f, 1f, 1.15f), segmentStroke(false))
        assertEquals(ChromeStroke(2.5f, .8f, .05f, 1f), segmentStroke(true))
    }
}
