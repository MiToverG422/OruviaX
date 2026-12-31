package com.mi.couiopen17

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppBarSampleAreaTest {
    private val window = IntSize(1272, 2772)
    private val header = IntSize(1272, 780)

    private fun frame(dx: Float) = appBarSampleArea(
        Rect(dx, 0f, dx + window.width, 2772f), window,
        Rect(dx, -406f, dx + window.width, 374f), header, window,
    )

    @Test fun aMovingPageSamplesOnlyThePartInsideTheWindow() {
        val right = checkNotNull(frame(427f))
        assertEquals(IntSize(845, 374), right.pixels)
        assertEquals(Offset.Zero, right.sourceOrigin)
        assertEquals(Offset(0f, 406f), right.outputOrigin)

        val left = checkNotNull(frame(-845f))
        assertEquals(IntSize(427, 374), left.pixels)
        assertEquals(Offset(-845f, 0f), left.sourceOrigin)
        assertEquals(Offset(845f, 406f), left.outputOrigin)

        assertNull(frame(1272f))
        assertNull(frame(-1272f))
        assertEquals(IntSize(1272, 374), frame(0f)?.pixels)
    }

    @Test fun scalingIsAppliedBeforeSamplingAndUndoneWhenDrawing() {
        val scaled = checkNotNull(appBarSampleArea(
            Rect(17f, 0f, 653f, 1386f), window,
            Rect(17f, -203f, 653f, 187f), header, window,
        ))
        assertEquals(IntSize(636, 187), scaled.pixels)
        assertEquals(Offset(.5f, .5f), scaled.sourceScale)
        assertEquals(Offset(2f, 2f), scaled.outputScale)
        assertEquals(Offset(0f, 406f), scaled.outputOrigin)
    }

    @Test fun fractionalTranslationKeepsThePixelGridAndEmptyTargetsSkipDrawing() {
        val sample = checkNotNull(frame(427.25f))
        assertEquals(IntSize(845, 374), sample.pixels)
        assertEquals(Offset(.25f, 0f), sample.sourceOrigin)
        assertEquals(Offset(-.25f, 406f), sample.outputOrigin)
        assertNull(frame(Float.NaN))
        assertNull(appBarSampleArea(Rect.Zero, window, Rect.Zero, header, window))
    }
}
