package com.mi.couiopen17

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.junit.Assert.*
import org.junit.Test

class PreferenceMetricsTest {
    @Test fun ordinaryRowStylesDoNotReplaceOtherBodyStyles() {
        assertEquals(16.sp, CouiOpen17Typography.headline1.fontSize)
        assertEquals(13.sp, CouiOpen17Typography.preferenceBody.fontSize)
        assertEquals(1.1739f.em, CouiOpen17Typography.preferenceBody.lineHeight)
        assertEquals(12.sp, CouiOpen17Typography.preferenceCategory.fontSize)
        assertEquals(1.143f.em, CouiOpen17Typography.preferenceCategory.lineHeight)
        assertEquals(14.sp, CouiOpen17Typography.body2.fontSize)
    }

    @Test fun assignmentProtectsShortValuesAndReservesRoomForLongLabels() {
        // At 1x the end decoration is a 4 dp gap + a 12 dp jump arrow.
        assertEquals(48, assignmentWidthPx(240, 220, 48, 80, 16))
        assertEquals(96, assignmentWidthPx(240, 220, 210, 80, 16))
        assertEquals(170, assignmentWidthPx(240, 70, 210, 80, 18))
        assertEquals(64, assignmentWidthPx(64, 200, 300, 80, 18))
    }

    @Test fun g5RoundsTheBaseBeforeApplyingTheFontScaleCap() {
        assertEquals(20f, g5Pixels(19.6875f, 1f), .001f)
        assertEquals(26f, g5Pixels(25.6f, 1.3f), .001f)
        assertEquals(32f, g5Pixels(40f, 2f), .001f)
    }

    @Test fun switchAlphaAndStretchRespectTheUnderlyingSurfaceAndEndStops() {
        assertEquals(Color(0x29000000), switchOffTrackColor(false, true))
        assertEquals(Color(0x40FFFFFF), switchOffTrackColor(true, true))
        assertEquals(Color(0x14000000), switchOffTrackColor(false, false))
        assertEquals(Color(0x26FFFFFF), switchOffTrackColor(true, false))
        assertEquals(0f, switchStretch(0f), .0001f)
        assertEquals(.3f, switchStretch(133f / 383f), .0001f)
        assertEquals(0f, switchStretch(1f), .0001f)
    }
}
