package com.mi.oruviax.ui.navigation

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.navigationevent.NavigationEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureBackCommitTest {
    private val viewport = Size(1272f, 2772f)
    private val icon = Rect(85f, 780f, 274f, 969f)

    private fun assertFrame(expected: Rect, actual: Rect) {
        assertEquals(expected.left, actual.left, .001f)
        assertEquals(expected.top, actual.top, .001f)
        assertEquals(expected.right, actual.right, .001f)
        assertEquals(expected.bottom, actual.bottom, .001f)
    }

    @Test fun releaseUsesTheDisplayedWidthAndNeverExpandsBeforeLanding() {
        for (edge in listOf(NavigationEvent.EDGE_LEFT, NavigationEvent.EDGE_RIGHT)) {
            for (progress in listOf(.72f, 1f)) {
                val hand = featureBackFrame(viewport, progress, edge, 600f, 35f)
                val start = hand.transform(featureFrame(icon, viewport, 1f))
                val commit = FeatureBackCommit(start, viewport, 1f)
                var last = start
                for (i in 100 downTo 0) {
                    val geometry = i / 100f
                    val crop = featureFrame(icon, viewport, geometry)
                    val next = commit.transform(viewport, crop, icon, geometry).transform(crop)
                    if (i == 100) assertFrame(start, next)
                    assertTrue(next.width <= last.width + .001f)
                    last = next
                }
                assertFrame(icon, last)
            }
        }
    }

    @Test fun interruptedRevealCarriesTheActualClippedWindowAndFollowsTheMovedIcon() {
        val geometry = .25f
        val crop = featureFrame(icon, viewport, geometry)
        val min = featureBackMinimum(crop.width, viewport.width)
        assertEquals(.7f, min)
        assertEquals(.4f, featureBackMinimum(.4f * viewport.width, viewport.width))
        val start = featureBackFrame(viewport, .65f, NavigationEvent.EDGE_RIGHT, -180f, 35f, min)
            .transform(crop)
        val commit = FeatureBackCommit(start, viewport, geometry)
        assertFrame(start, commit.transform(viewport, crop, icon, geometry).transform(crop))
        val moved = Rect(389f, 450f, 578f, 639f)
        assertFrame(moved, commit.transform(viewport, moved, moved, 0f).transform(moved))
    }

    @Test fun shortGestureKeepsItsReleasePositionThenSettlesWithoutCrossingTheIcon() {
        val start = .012f
        val crop = featureFrame(icon, viewport, start)
        for (edge in listOf(NavigationEvent.EDGE_LEFT, NavigationEvent.EDGE_RIGHT)) {
            val released = featureBackFrame(viewport, .6f, edge, 0f, 35f).transform(crop)
            val commit = FeatureBackCommit(released, viewport, start)
            fun at(t: Float): Rect {
                val current = featureFrame(icon, viewport, t, start)
                return commit.transform(viewport, current, icon, t).transform(current)
            }
            assertFrame(released, at(start))
            val halfway = at(start / 2f).center.x
            assertEquals(icon.center.x + .375f * (released.center.x - icon.center.x), halfway, .001f)
            assertEquals(icon.center.x, at(-.007f).center.x, .001f)
        }
    }

    @Test fun swappingEdgesStartsFromThePreviousVisibleFrame() {
        val left = featureBackFrame(viewport, .8f, NavigationEvent.EDGE_LEFT, 200f, 35f)
        val right = featureBackFrame(viewport, .5f, NavigationEvent.EDGE_RIGHT, -260f, 35f)
        val cancelling = left.towards(FeatureBackFrame.Identity, .2f)
        val full = featureFrame(icon, viewport, 1f)
        assertFrame(cancelling.transform(full), right.towards(cancelling, 1f).transform(full))
        assertFrame(right.transform(full), right.towards(cancelling, 0f).transform(full))
    }
}
