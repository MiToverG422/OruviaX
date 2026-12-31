package com.mi.oruviax.launcher.motion

import com.mi.oruviax.diagnostics.ConfigValuesPolicy
import com.mi.oruviax.diagnostics.configFeatureLabels
import com.mi.oruviax.launcher.LAUNCHER_GROUP
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class MotionUpgradeTest {
    @Test fun settingsRoundTripWidgetsAndWallpaperAndDiagnosticsAcceptThem() {
        val defaults = MotionSettings()
        assertFalse(defaults.enabled)
        assertTrue(defaults[MotionSwitch.Widgets])
        assertTrue(defaults[MotionSwitch.Wallpaper])

        val raw = mapOf(
            MotionSwitch.Enabled.key to true,
            MotionSwitch.Widgets.key to false,
            MotionSwitch.Wallpaper.key to false,
            MotionAmount.Bend.key to 140,
        )
        val parsed = MotionSettings.read(raw)
        assertTrue(parsed.enabled)
        assertFalse(parsed[MotionSwitch.Widgets])
        assertFalse(parsed[MotionSwitch.Wallpaper])
        assertEquals(140, parsed[MotionAmount.Bend])

        val captured = ConfigValuesPolicy.capture(LAUNCHER_GROUP, raw)
        assertEquals(raw, captured)
        val labels = configFeatureLabels()
        assertTrue(MotionSwitch.Widgets.key in labels)
        assertTrue(MotionSwitch.Wallpaper.key in labels)
    }

    @Test fun timingDifferentiatesWidgetsCloseBounceAndCornerWeight() {
        val settings = MotionSettings().with(MotionSwitch.Enabled, true)

        assertEquals(TargetSize.Icon, TargetSize.of(0.14, 0.14, false))
        assertEquals(TargetSize.SmallWidget, TargetSize.of(0.36, 0.36, true))
        assertEquals(TargetSize.LargeWidget, TargetSize.of(0.85, 0.38, true))

        val iconSwipe = Timing(settings, Trip.Swipe, 0.8, true, TargetSize.Icon, false)
        val iconClose = Timing(settings, Trip.Close, 0.8, true, TargetSize.Icon, false)
        val iconLaunch = Timing(settings, Trip.Launch, 0.8, true, TargetSize.Icon, false)
        val widgetSwipe = Timing(settings, Trip.Swipe, 0.8, true, TargetSize.SmallWidget, true)

        assertTrue("Swipe warpSpring should be underdamped", iconSwipe.warpSpring.damping < 1.0)
        assertTrue("Close warpSpring should have subtle bounce", iconClose.warpSpring.damping < 1.0)
        assertTrue("Swipe should bounce stronger than regular close",
            iconSwipe.position.damping < iconClose.position.damping)
        assertEquals(1.0, iconLaunch.warpSpring.damping, 1e-6)

        assertTrue(iconSwipe.corners)
        assertFalse(widgetSwipe.corners)
        assertEquals(0f, widgetSwipe.cornerWeight(0.05, 0.5), 0f)
        assertEquals(0f, iconLaunch.cornerWeight(0.02, 0.0), 1e-6f)
        assertTrue(iconLaunch.cornerWeight(0.04, 0.5) > 0.8f)
        assertEquals(0f, iconSwipe.cornerWeight(0.05, 1.0), 1e-6f)

        assertEquals(1f, iconClose.closingSnapshotAlpha(0.1), 1e-5f)
        assertEquals(0f, iconClose.closingSnapshotAlpha(0.9), 1e-5f)
        assertTrue(iconClose.closingSnapshotAlpha(0.68) > iconClose.closingSnapshotAlpha(0.735))
        assertTrue(iconClose.closingSnapshotAlpha(0.735) > iconClose.closingSnapshotAlpha(0.76))
    }

    @Test fun windowMotionProducesThreeRowCurvedBendAndConvergesCleanly() {
        val settings = MotionSettings().with(MotionSwitch.Enabled, true)
        val timing = Timing(settings, Trip.Launch, 0.82, false, TargetSize.Icon, false)
        val model = WindowMotion()
        val startNs = 1_000_000_000L
        var maxMiddleNonlinearity = 0.0
        var lastWarp: Warp? = null

        for (i in 0..45) {
            val t = i / 45.0
            val measured = (1.0 - t) * (1.0 - t)
            val warp = model.sample(timing, measured, startNs + i * 8_333_333L, 0.85, 0.64, 0.14, 0.14)
            if (warp != null) {
                val linearMidW = 0.5 * (warp.topWidth + warp.bottomWidth)
                val linearMidX = 0.5 * (warp.topX + warp.bottomX)
                val dev = maxOf(abs(warp.middleWidth - linearMidW), abs(warp.middleX - linearMidX))
                if (dev > maxMiddleNonlinearity) maxMiddleNonlinearity = dev
            }
            lastWarp = warp
        }

        assertTrue("Middle row must curve nonlinearly relative to top/bottom ($maxMiddleNonlinearity)",
            maxMiddleNonlinearity > 0.003)
        assertNull("Settled transition must drop warp cleanly to null", lastWarp)
    }

    @Test fun midScreenSwipePreSeedingIsSmoothAndReversalRemainsFinite() {
        val settings = MotionSettings().with(MotionSwitch.Enabled, true)
        val swipe = Timing(settings, Trip.Swipe, 0.85, true, TargetSize.Icon, false)
        val launch = Timing(settings, Trip.Launch, 0.85, false, TargetSize.Icon, false)
        val model = WindowMotion()
        var now = 2_000_000_000L

        val first = model.sample(swipe, 0.45, now, 0.12, 0.70, 0.14, 0.14)
        assertNotNull(first)
        assertTrue(first!!.topWidth in 0.15f..2.5f)
        assertTrue(first.middleWidth in 0.15f..2.5f)
        assertTrue(first.bottomWidth in 0.15f..2.5f)

        // Advance swipe for 10 frames then reverse into Launch mid-flight.
        var measured = 0.45
        repeat(10) {
            now += 8_333_333L
            measured = (measured + 0.04).coerceAtMost(0.95)
            model.sample(swipe, measured, now, 0.12, 0.70, 0.14, 0.14)
        }
        repeat(35) { i ->
            now += 8_333_333L
            measured = (measured - 0.03).coerceAtLeast(0.0)
            val w = model.sample(launch, measured, now, 0.12, 0.70, 0.14, 0.14)
            if (w != null) {
                assertTrue(w.topX.isFinite() && w.middleX.isFinite() && w.bottomX.isFinite())
                assertTrue(w.topWidth > 0f && w.middleWidth > 0f && w.bottomWidth > 0f)
            }
            if (i == 34) assertNull("Reversed launch must settle to null", w)
        }
    }
}
