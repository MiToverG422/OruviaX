package com.mi.couiopen17

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchMotionTest {
    @Test fun optionalHybridGlassTracksTheDisplayedPositionInBothDirections() {
        assertEquals(25f, searchBlurRadiusPx(-12f, 0), 0f)
        assertEquals(25f, searchBlurRadiusPx(16f, 406), 0f)
        assertEquals(0f, searchBlurRadiusPx(-420f, 406), 0f)
        for (travel in listOf(406, 512)) {
            val samples = (0..travel).map { searchBlurRadiusPx(-it.toFloat(), travel) }
            assertTrue(samples.zipWithNext().all { (a, b) -> a >= b })
            assertEquals(25f, samples.first(), 0f)
            assertEquals(12.5f, samples[travel / 2], 0f)
            assertEquals(0f, samples.last(), 0f)
            assertEquals(21.09375f, searchBlurRadiusPx(-travel * .25f, travel), .0001f)
            assertEquals(3.90625f, searchBlurRadiusPx(-travel * .75f, travel), .0001f)
        }
    }

    @Test fun pinningKeepsONextBoxTintsAndOnlyRemovesTheSearchBlur() {
        val preset = CouiOpen17ToolbarMaterial.BottomBar
        for (dark in listOf(false, true)) {
            val bottom = chromeGlass(ChromeSurface.FloatingBar, dark)
            for (r in listOf(25f, 12.5f, 1f, 0f)) {
                assertEquals(bottom.copy(radiusPx = r),
                    chromeGlass(ChromeSurface.SearchCapsule, dark, preset, searchRadiusPx = r))
                assertEquals(bottom, chromeGlass(ChromeSurface.FloatingBar, dark, searchRadiusPx = r))
                assertEquals(chromeGlass(ChromeSurface.ToolbarButton, dark),
                    chromeGlass(ChromeSurface.SearchCapsule, dark, searchRadiusPx = r))
            }
        }
    }

    @Test fun responsivePaddingFollowsMeasuredWidthAndWindowHeight() {
        assertEquals(16, searchInsetDp(599f, 1200f))
        assertEquals(24, searchInsetDp(600f, 1400f))
        assertEquals(24, searchInsetDp(840f, 479f))
        assertEquals(40, searchInsetDp(840f, 480f))
        assertEquals(24, searchInsetDp(920f, 1200f))
        assertEquals(40, searchInsetDp(960f, 1200f))
    }

    @Test fun editorAndCancelUseIndependentLowTierRelease() {
        val high = searchStateSpring(low = false)
        assertEquals(.75f, high.dampingRatio, 0f)
        assertEquals(157.91367f, high.stiffness, .001f)
        val low = searchStateSpring(low = true)
        assertEquals(.8f, low.dampingRatio, 0f)
        assertEquals(194.955f, low.stiffness, .01f)
        val cancel = searchStateSpring(low = true, closingButton = true)
        assertEquals(1f, cancel.dampingRatio, 0f)
        assertEquals(986.96f, cancel.stiffness, .01f)
    }

    @Test fun pressUsesAreaAndAspectChannelsWithoutConfusingPxAndDp() {
        assertEquals(.85f, couiOpen17PressedScale(20f, 20f, 1f), .00001f)
        assertEquals(.88859f, couiOpen17PressedScale(40f, 40f, 1f), .0001f)
        assertEquals(.97f, couiOpen17PressedScale(150f, 150f, 1f), .00001f)
        assertEquals(.985f, couiOpen17PressedScale(600f, 40f, 1f), .00001f)
        val field = couiOpen17PressedScale(320f, 40f, 1f)
        assertTrue(field > couiOpen17PressedScale(60f, 40f, 1f))
        assertEquals(field, couiOpen17PressedScale(1120f, 140f, 3.5f), .00001f)
    }

    @Test fun capsuleUsesToolbarMaterialButHasItsOwnEdge() {
        val surface = ChromeSurface.SearchCapsule
        for (dark in listOf(false, true)) {
            assertEquals(chromeGlass(ChromeSurface.ToolbarButton, dark), chromeGlass(surface, dark))
        }
        assertEquals(ChromeStroke(2.2f, .2f, .1f, 1f, 1.15f), surface.stroke(false, false, false))
        assertEquals(ChromeStroke(2.2f, .6f, .01f, 1f), surface.stroke(true, false, false))
        assertEquals(ChromeStroke(1.8f, .8f, .1f, 0f), surface.stroke(false, true, false))
        assertEquals(ChromeStroke(1.8f, .15f, .01f, 0f), surface.stroke(true, true, false))
    }

    @Test fun homepageLiftsTheCapsulesOnlyOnCollapseOrAtTheEndOfEditing() {
        assertEquals(0f, searchShadowProgress(0f, 0f), 0f)
        assertEquals(0f, searchShadowProgress(.5f, .8f), 0f)
        assertEquals(.5f, searchShadowProgress(0f, .9f), .00001f)
        assertEquals(1f, searchShadowProgress(0f, 1.12f), 0f)
        assertEquals(0f, searchShadowProgress(0f, -.1f), 0f)
        assertEquals(.75f, searchShadowProgress(.75f, 0f), 0f)
        assertEquals(1f, searchShadowProgress(1f, 0f), 0f)
        for (caustic in listOf(true, false)) {
            val shadow = chromeShadow(floating = false, dark = true, density = 3.5f, caustic = caustic)
            assertEquals(0f, shadow.atProgress(0f).elevationPx, 0f)
            assertEquals(0, shadow.atProgress(0f).causticColor)
            assertEquals(shadow.copy(elevationPx = shadow.elevationPx / 2, whiteAlpha = shadow.whiteAlpha / 2),
                shadow.atProgress(.5f))
            assertEquals(shadow, shadow.atProgress(1f))
        }
    }

    @Test fun firstOffsetAboveHalfStillUsesThePreviousNoShadowFlag() {
        assertEquals(0f, searchShadowProgress(113f / 224, 0f, firstLift = true), 0f)
        assertEquals(114f / 224, searchShadowProgress(114f / 224, 0f), 0f)
        assertEquals(.5f, searchShadowProgress(.9f, 0f, firstLift = true), .00001f)
        assertEquals(1f, searchShadowProgress(1f, 0f, firstLift = true), 0f)
        assertEquals(0f, searchShadowProgress(.5f, 0f), 0f)
    }
}
