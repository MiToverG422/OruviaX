package com.mi.couiopen17

import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolbarMotionTest {
    @Test fun buttonAndCapsuleShareAreaThresholdsAcrossDensities() {
        for (d in listOf(1, 2, 3, 4)) {
            fun response(w: Int, h: Int) = handUpResponse(IntSize(w * d, h * d), d.toFloat())
            assertEquals(.42f, response(40, 40), .00001f)
            assertEquals(.42f, response(56, 56), .00001f)
            assertTrue(response(80, 80) > .42f && response(80, 80) < .45f)
            assertEquals(.45f, response(100, 100), .00001f)
            assertEquals(.45f, response(250, 56), .00001f)
        }
    }

    @Test fun releaseConvertsComposeVelocityToPixelsPerMillisecondBeforeNormalizing() {
        assertEquals(.3f, handUpVelocity(2000f, 49f, 3.5f), .00001f)
        assertEquals(-.3f, handUpVelocity(-2000f, -49f, 3.5f), .00001f)
        assertEquals(0f, handUpVelocity(12000f, 0f, 3.5f), 0f)
        assertEquals(.35f, handUpDamping(.3f), .00001f)
        assertEquals(.2f, handUpDamping(-800f), .00001f)
        assertEquals(1000f, handUpVelocity(1e9f, 98f, 3.5f), 0f)
        assertTrue(handUpDamping(1000f) > 0f)
    }
}
