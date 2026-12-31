package com.mi.couiopen17

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwitchSliderMotionTest {
    @Test fun slowDragSelectsTheClosestPhysicalStopInEitherDirection() {
        for (rtl in listOf(false, true)) {
            assertTrue(switchAttachTarget(.55f, rtl, 24f, 0f))
            assertFalse(switchAttachTarget(.45f, rtl, 24f, 0f))
        }
        assertFalse(switchAttachTarget(.5f, false, 24f, 0f))
        assertTrue(switchAttachTarget(.5f, true, 24f, 0f))
    }

    @Test fun flingRequiresBothPhysicalThresholdsAndCanReverseDirection() {
        assertFalse(switchAttachTarget(.3f, false, 3.99f, 2000f))
        assertFalse(switchAttachTarget(.3f, false, 4f, 999f))
        assertTrue(switchAttachTarget(.3f, false, 4f, 1000f))
        assertFalse(switchAttachTarget(.8f, false, 8f, -1000f))
        assertFalse(switchAttachTarget(.8f, true, 8f, 1000f))
        assertTrue(switchAttachTarget(.3f, true, 8f, -1000f))
    }

    @Test fun switchCompressesOnBothSidesOfTheToggleRebound() {
        assertTrue(switchStretch(-.04f) < 0f)
        assertTrue(switchStretch(1.04f) < 0f)
        assertTrue(switchStretch(.5f) > 0f)
    }

    @Test fun onlyAnInitialGrabBeyondOneIntervalNeedsTheTransition() {
        assertFalse(needsSliderCatchUp(.5f, .55f, 19, 600f))
        assertTrue(needsSliderCatchUp(.5f, .551f, 19, 600f))
        assertFalse(needsSliderCatchUp(.55f, .5f, 19, 600f))
        assertTrue(needsSliderCatchUp(.7f, .2f, 99, 600f))
        assertFalse(needsSliderCatchUp(.5f, .502f, 0, 500f))
        assertTrue(needsSliderCatchUp(.5f, .503f, 0, 500f))
    }
}
