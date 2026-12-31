package com.mi.couiopen17

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CouiOpen17MotionTest {
    @Test fun defaultAndSmootherModesKeepTheirOwnCorners() {
        val options = CouiOpen17Options()
        assertTrue(options.shapedCards)
        assertFalse(options.copy(smoother = true).shapedCards)
    }

    @Test fun spotlightExpandsOnReleaseAndClampsSpringOvershoot() {
        fun radius(progress: Float, releasing: Boolean) =
            couiOpen17SpotlightRadius(100f, 800f, progress, releasing)

        assertEquals(100f, radius(-.1f, false), .001f)
        assertEquals(450f, radius(.5f, false), .001f)
        assertEquals(800f, radius(1.1f, false), .001f)
        assertEquals(800f, radius(1f, true), .001f)
        assertEquals(1250f, radius(.5f, true), .001f)
        assertEquals(1700f, radius(-.1f, true), .001f)
    }

    @Test fun scrollEntranceRunsOncePerEntryAndFollowsScrollDirection() {
        val entry = CouiOpen17ScrollEntranceEntry()
        fun update(top: Float, direction: Float, baseline: Boolean = false) =
            entry.update(top, top + 30f, 0f, 100f, direction, scrolling = true, baseline = baseline)

        assertEquals(360, CouiOpen17ScrollEntranceMotion.DurationMillis)
        assertEquals(0f, update(12f, -1f, baseline = true))
        assertNull(update(8f, -1f))
        assertEquals(0f, update(100f, -1f))
        assertEquals(400f, update(99f, -1f))
        assertNull(update(20f, 1f))
        entry.leave()
        assertEquals(-400f, update(-29f, 1f))
    }

    @Test fun topBarLightStaysUnderFingerDuringScaleAndTranslation() {
        val local = couiOpen17TopBarLocalPosition(
            position = Offset(121f, 59f), size = IntSize(200, 100),
            scaleX = .8f, scaleY = 1.2f, translationX = 5f, translationY = -3f,
        )
        assertEquals(120f, local.x, .001f)
        assertEquals(60f, local.y, .001f)
    }

    @Test fun switchThumbKeepsOriginalDisabledAndMonetColors() {
        fun thumb(monet: Boolean, checked: Boolean, enabled: Boolean, dark: Boolean) =
            couiOpen17SwitchThumbColor(monet, checked, enabled, dark, Color.Blue, Color.Red)

        assertEquals(Color.White, thumb(false, true, true, true))
        assertEquals(Color(0x29FFFFFF), thumb(false, true, false, true))
        assertEquals(Color(0x8AFFFFFF), thumb(false, false, false, false))
        assertEquals(Color.Blue, thumb(true, true, true, false))
        assertEquals(Color.Red.copy(alpha = .38f), thumb(true, false, false, false))
    }
}
