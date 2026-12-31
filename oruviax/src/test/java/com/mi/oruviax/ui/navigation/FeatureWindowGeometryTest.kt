package com.mi.oruviax.ui.navigation

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.navigationevent.NavigationEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureWindowGeometryTest {
    private val screen = Size(1200f, 2400f)
    private val icon = Rect(60f, 180f, 240f, 360f)

    @Test fun speedSettingUsesTheLeadingNumberAndDoesNotAssumePrivilegedAccess() {
        assertEquals(0, featureSpeedLevel("0-enhanced"))
        assertEquals(1, featureSpeedLevel("1"))
        assertEquals(1, featureSpeedLevel("2"))
        assertEquals(1, featureSpeedLevel("invalid"))
        assertEquals(1, featureSpeedLevel(null))
        assertEquals(1.04f, featureSprings(0, false).damping)
        assertEquals(1.12f, featureSprings(1, false).damping)
        assertEquals(250f, featureSprings(0, true).geometry)
        assertEquals(160f, featureSprings(1, true).geometry)
    }

    @Test fun pageUsesTheIconAspectAndNeverStretchesTheContentToTheFullHeight() {
        assertEquals(icon, featureFrame(icon, screen, 0f))
        val half = featureFrame(icon, screen, .5f)
        assertEquals(690f, half.width)
        assertEquals(1035f, half.height)
        assertEquals(375f, half.center.x)
        assertEquals(90f, half.top)
        assertEquals(Rect(0f, 0f, 1200f, 2400f), featureFrame(icon, screen, 1f))
        assertEquals(featureFrame(icon, screen, -.012f), featureFrame(icon, screen, -.25f))
        assertTrue(featureFrame(Rect(0f, 0f, 1f, 1f), screen, -.5f).width > 0f)
    }

    @Test fun landingKeepsTheBounceButNeverCrossesTheColumnCenter() {
        val viewport = Size(1272f, 2772f)
        for (left in listOf(86f, 390f, 694f)) {
            val plate = Rect(left, 780f, left + 189f, 969f)
            for (start in listOf(1f, .008f)) {
                assertEquals(featureFrame(plate, viewport, start), featureFrame(plate, viewport, start, start))
                var distance = Float.MAX_VALUE
                for (i in 300 downTo -120) {
                    val progress = i / 10000f
                    val frame = featureFrame(plate, viewport, progress, start)
                    val current = kotlin.math.abs(frame.center.x - plate.center.x)
                    assertTrue(current <= distance + .0002f)
                    distance = current
                    if (progress < 0f) {
                        assertEquals(plate.center.x, frame.center.x, .0002f)
                        assertTrue(frame.width < plate.width && frame.top > plate.top)
                    }
                }
            }
        }
    }

    @Test fun launchAndExitDoNotUseTheSameAlphaThresholds() {
        assertEquals(0f, featureAlpha(.2f, false))
        assertEquals(.5f, featureAlpha(.35f, false), .0001f)
        assertEquals(1f, featureAlpha(.5f, false))
        assertEquals(0f, featureAlpha(.3f, true))
        assertEquals(.5f, featureAlpha(.45f, true), .0001f)
        assertEquals(1f, featureAlpha(.6f, true))
    }

    @Test fun glowSurvivesTheBounceAndBothArtworkHandoffs() {
        assertEquals(1f, featureIconGlow(-.012f))
        assertEquals(1f, featureIconGlow(0f))
        assertEquals(.5f, featureIconGlow(.4f))
        assertTrue(featureIconGlow(.5f) > 0f && featureIconGlow(.6f) > 0f)
        assertEquals(0f, featureIconGlow(.8f))
        var last = 1f
        for (i in 0..1000) {
            val progress = i / 1000f
            val light = featureIconGlow(progress)
            assertTrue(light in 0f..last && last - light < .002f)
            last = light
        }
    }

    @Test fun firstZeroCrossingDoesNotTransferTheLightToTheGrid() {
        for (level in 0..1) {
            val spring = featureSprings(level, closing = true)
            assertEquals(0f, featureGridGlow(0f, -.22f, spring.geometry))
            assertEquals(0f, featureGridGlow(-.0077f, 0f, spring.geometry))
            val tail = featureGridGlow(-.002f, .02f, spring.geometry)
            assertTrue(tail in .5f.. .95f)
            assertEquals(1f, featureGridGlow(0f, 0f, spring.geometry))
        }
    }

    @Test fun predictiveBackUsesTwoIndependentNormalizedLauncherCurves() {
        fun at(edge: Int, y: Float) = featureBackFrame(screen, .5f, edge, y, 35f)
        // Expected values are from the normalized cosh/sinh form of the
        // launcher interpolator. The Compose implementation uses real roots.
        val left = at(NavigationEvent.EDGE_LEFT, 300f)
        val right = at(NavigationEvent.EDGE_RIGHT, -300f)
        assertEquals(.6125839f, left.scale, .00001f)
        assertEquals(left.scale, right.scale)
        assertEquals(619.8657f, left.left, .001f)
        assertEquals(-154.9664f, right.left, .001f)
        assertEquals(604.1075f, left.top, .001f)
        assertEquals(325.6911f, right.top, .001f)
        assertEquals(1200f, left.left + right.left + right.scale * 1200f, .001f)
        assertEquals(2400f, left.top + right.top + left.scale * 2400f, .001f)
        assertEquals(at(NavigationEvent.EDGE_LEFT, 1200f), at(NavigationEvent.EDGE_LEFT, 4000f))
    }

    @Test fun cancelledAndCommittedGestureEndpointsAreStable() {
        val restored = featureBackFrame(screen, 0f, NavigationEvent.EDGE_LEFT, 0f, 35f)
        assertEquals(FeatureBackFrame(1f, 0f, 0f), restored)
        assertEquals(.4f, featureBackScale(1f), .00001f)
        assertEquals(.4f, featureBackScale(1.1f), .00001f)
        assertEquals(1f, featureBackScale(-1f), .00001f)
    }
}
