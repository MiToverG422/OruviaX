package com.mi.couiopen17

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CouiOpen17DialogLayoutTest {
    @Test fun titleUsesHeightQualifiersIndependentlyOfRotationAndFontScale() {
        assertEquals(80.dp, dialogTitleLimit(299))
        assertEquals(120.dp, dialogTitleLimit(300))
        assertEquals(120.dp, dialogTitleLimit(559))
        assertEquals(160.dp, dialogTitleLimit(560))
        assertEquals(160.dp, dialogTitleLimit(1000))
    }

    @Test fun visiblePanelExcludesTheWindowInsets() {
        for ((window, panel) in listOf(360 to 328, 392 to 360, 411 to 360, 432 to 360)) {
            val outer = minOf(window.dp, DialogWindowMetrics.OuterWidth)
            assertEquals(panel.dp, outer - DialogWindowMetrics.SideInset * 2)
        }
        assertEquals(600.dp, DialogWindowMetrics.OuterHeight - DialogWindowMetrics.BottomInset)
    }

    @Test fun centerPadInBothOrientationsExceptFoldsAndCompactHeights() {
        assertTrue(DialogWindowMetrics.center(700.dp, 1000.dp, foldable = false))
        assertTrue(DialogWindowMetrics.center(1000.dp, 700.dp, foldable = false))
        assertTrue(DialogWindowMetrics.center(480.dp, 840.dp, foldable = false))
        assertFalse(DialogWindowMetrics.center(479.dp, 1000.dp, foldable = false))
        assertFalse(DialogWindowMetrics.center(839.dp, 700.dp, foldable = false))
        assertFalse(DialogWindowMetrics.center(900.dp, 700.dp, foldable = true))
    }

    @Test fun consumeTheNavigationBarOnlyOnceAndKeepFallbackSpacing() {
        assertEquals(32.dp, DialogWindowMetrics.extraBottom(0.dp, gestures = false))
        assertEquals(8.dp, DialogWindowMetrics.extraBottom(24.dp, gestures = true))
        assertEquals(12.dp, DialogWindowMetrics.extraBottom(48.dp, gestures = false))
        assertEquals(32.dp, DialogWindowMetrics.extraBottom(64.dp, gestures = false))
    }

    @Test fun buttonBarDecidesFromMeasuredLabelWidthIncludingEdgeInsets() {
        // 360dp visible, minus 16dp per edge, minus 4dp to the center and 12dp per label side.
        fun layout(positive: Int, negative: Int?) = dialogButtonLayout(328, 4, 12, positive, negative)
        assertFalse(layout(136, 136).stacked)
        assertTrue(layout(137, 136).stacked)
        assertTrue(layout(136, 137).stacked)
        assertFalse(layout(304, null).positiveMultiline)
        assertTrue(layout(305, null).positiveMultiline)
        assertTrue(layout(100, 305).negativeMultiline)
        assertFalse(layout(200, null).stacked)
    }
}
