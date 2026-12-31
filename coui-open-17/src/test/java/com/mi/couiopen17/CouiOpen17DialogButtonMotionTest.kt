package com.mi.couiopen17

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test

class CouiOpen17DialogButtonMotionTest {
    @Test fun spotlightTracksTheFingerDuringDragAndStretch() {
        // Center (100, 30) moves to (110, 26). A local offset of (40, -10) becomes (50, -8).
        val local = buttonSpotlightPosition(
            position = Offset(160f, 18f), size = IntSize(200, 60),
            translation = Offset(10f, -4f), scaleX = 1.25f, scaleY = .8f,
        )
        assertEquals(140f, local.x, .0001f)
        assertEquals(20f, local.y, .0001f)
    }

    @Test fun dragKeepsTheSubpixelCenterOfOddSizedButtons() {
        val local = buttonSpotlightPosition(
            position = Offset(92.5f, 33.5f), size = IntSize(201, 61),
            translation = Offset(-8f, 3f), scaleX = .8f, scaleY = 1.25f,
        )
        assertEquals(Offset(100.5f, 30.5f), local)
    }
}
