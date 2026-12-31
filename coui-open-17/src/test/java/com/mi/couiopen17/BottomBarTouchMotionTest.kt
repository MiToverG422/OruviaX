package com.mi.couiopen17

import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomBarTouchMotionTest {
    @Test fun threeItemsUseDensityForBothSquaredPressThresholds() {
        for (density in listOf(1f, 2f, 3.5f)) {
            val pressed = couiOpen17PressedScale(250f * density, 56f * density, density)
            assertEquals(.952195f, pressed, .000001f)
        }
        // 20 × 1.125 = 22.5 px. C17 rounds to even (22), then squares the result.
        assertEquals(.9086673f, couiOpen17PressedScale(60f, 64f, 1.125f), .000001f)
    }

    @Test fun returnResponseUsesMeasuredAreaAndTheVelocityOfEachAxis() {
        val density = 3.5f
        assertEquals(.42f, handUpResponse(IntSize(196, 196), density), .000001f)
        assertTrue(handUpResponse(IntSize(420, 196), density) in 0.42001f..0.44999f)
        assertEquals(.45f, handUpResponse(IntSize(875, 196), density), .000001f)
        // Both translation and stretch use the 28 dp rubber travel but have different rest deltas.
        assertEquals(-.3f, handUpVelocity(-2000f, -49f, density), .000001f)
        assertEquals(.0003f, handUpVelocity(2000f, .049f, density), .000001f)
        assertEquals(.35f, handUpDamping(0f), .000001f)
        assertEquals(.20f, handUpDamping(-800f), .000001f)
    }
}
