package com.mi.couiopen17

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GlassFootprintTest {
    private val pageSize = IntSize(1272, 780)
    private val control = IntSize(1160, 140)
    private val page = Rect(-56f, -406f, 1216f, 374f)
    private val visible = page.copy(top = 0f)

    @Test fun pinnedHeaderDoesNotReadTheHiddenPartOfTheGradient() {
        val sample = checkNotNull(glassFootprint(page, visible, pageSize, control, 0f))
        assertEquals(IntRect(0, 0, 1160, 140), sample.crop)
        assertEquals(Offset(-56f, -406f), sample.origin)
        assertEquals(Offset(1f, 1f), sample.magnification)
    }

    @Test fun mirrorOnlyStartsAtTheViewportOrAfterThreeSigma() {
        val full = checkNotNull(glassFootprint(page, visible, pageSize, control, 25f))
        assertEquals(IntRect(-45, 0, 1205, 185), full.crop)
        assertEquals(Offset(-11f, -406f), full.origin)
        val middle = checkNotNull(glassFootprint(page, visible, pageSize, control, 12.5f))
        assertEquals(IntRect(-24, 0, 1184, 164), middle.crop)
        assertEquals(Offset(-32f, -406f), middle.origin)
    }

    @Test fun translatedPagePreservesSubpixelMotionAndScale() {
        val shifted = Rect(-10.25f, -49.75f, 625.75f, 340.25f)
        val footprint = checkNotNull(glassFootprint(shifted, shifted, pageSize, IntSize(200, 80), 25f))
        assertEquals(IntRect(-10, -45, 245, 125), footprint.crop)
        assertEquals(Offset(-.25f, -4.75f), footprint.origin)
        assertEquals(Offset(.5f, .5f), footprint.magnification)
    }

    @Test fun offscreenOrUnrecordedSourcesDoNotContributePixels() {
        assertNull(glassFootprint(page, visible, IntSize.Zero, control, 25f))
        assertNull(glassFootprint(page, visible, pageSize, IntSize.Zero, 25f))
        assertNull(glassFootprint(page, visible.copy(top = 141f), pageSize, control, 25f))
        assertNull(glassFootprint(page, page.copy(left = Float.NaN), pageSize, control, 25f))
        assertNull(glassFootprint(page, page.copy(left = 1159.8f), pageSize, control, 0f))
    }
}
