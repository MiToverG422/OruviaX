package com.mi.couiopen17

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PopupFrameTest {
    private val size = IntSize(588, 336)
    private val center = Offset(294f, 168f)

    private fun screenPoint(frame: PopupTransform, local: Offset): Offset {
        val delta = local - center
        return center + Offset(delta.x * frame.scaleX, delta.y * frame.scaleY) +
            frame.translation(size.width.toFloat(), size.height.toFloat())
    }

    @Test fun openingPathAndScaleReboundIndependentlyOfCriticalOpacity() {
        assertEquals(.87f, popupEnterPath.dampingRatio, .000001f)
        assertEquals(469.42f, popupEnterPath.stiffness, .02f)
        assertEquals(1f, popupExitPath.dampingRatio, 0f)
        assertEquals(584.00f, popupExitPath.stiffness, .02f)
        assertEquals(.8f, popupEnterScale.dampingRatio, 0f)
        assertEquals(246.74f, popupEnterScale.stiffness, .01f)
        assertEquals(1f, popupEnterOpacity.dampingRatio, 0f)
        assertEquals(541.54f, popupEnterOpacity.stiffness, .02f)
        assertEquals(1f, popupExitScale.dampingRatio, 0f)
        assertEquals(895.20f, popupExitScale.stiffness, .02f)
        assertEquals(1f, popupExitOpacity.dampingRatio, 0f)
        assertEquals(746.28f, popupExitOpacity.stiffness, .02f)
    }

    @Test fun onlyBlurredContentInheritsBothMenuAndRootAlpha() {
        assertEquals(0f, popupContentAlpha(-.01f, true), 0f)
        assertEquals(.25f, popupContentAlpha(.5f, true), 0f)
        assertEquals(.5f, popupContentAlpha(.5f, false), 0f)
        assertEquals(1f, popupContentAlpha(1.01f, true), 0f)
        assertEquals(1f, popupContentAlpha(1f, false), 0f)
    }

    @Test fun additiveFingerStretchNeverFlipsTheMenuAtZeroProgress() {
        val frame = PopupTransform(TransformOrigin.Center, .02f, 1.16f, 1f / 1.16f, Offset.Zero)
        assertEquals(.18f, frame.scaleX, .001f)
        assertEquals(0f, frame.scaleY, .001f)
        assertTrue(frame.localPosition(center, size).x.isFinite())
    }

    @Test fun gravityUsesUnexpandedAnchorAndMirrorsTheArcForTheOppositeEdge() {
        val menu = IntSize(640, 560)
        val left = popupGravityPath(menu, Offset(20f, -20f))
        val right = popupGravityPath(menu, Offset(620f, -20f))
        assertEquals(Offset(-300f, -300f), left.point(0f))
        assertEquals(Offset.Zero, left.point(1f))
        // 424 px diagonal saturates the 130 px gravity. Each cubic handle contributes 3/8.
        val mid = left.point(.5f)
        assertEquals(-218.943f, mid.x, .001f)
        assertEquals(-81.057f, mid.y, .001f)
        assertEquals(-mid.x, right.point(.5f).x, .001f)
        assertEquals(mid.y, right.point(.5f).y, .001f)
        val above = popupGravityPath(menu, Offset(20f, 580f))
        assertTrue(above.point(.5f).y > 150f)
        val vertical = popupGravityPath(menu, Offset(320f, -20f))
        assertEquals(0f, vertical.point(.5f).x, 0f)
        assertTrue(vertical.point(1.01f).y > 0f)
    }

    @Test fun movingMenuCentreAndSpotlightUseTheSamePathWithoutDoublingThePivot() {
        val path = popupGravityPath(size, Offset(51f, -28f))
        val pivot = TransformOrigin(51f / size.width, 0f)
        for (t in listOf(0f, .4f, 1f, 1.01f)) {
            val frame = PopupTransform(pivot, .65f, 1f, 1f, Offset.Zero, path.point(t))
            assertTrue((screenPoint(frame, center) - center - path.point(t)).getDistance() < .001f)
            val dragged = frame.copy(stretchX = 1.1f, stretchY = .9f, drag = Offset(5f, -7f))
            val local = Offset(522f, 170f)
            assertTrue((dragged.localPosition(screenPoint(dragged, local), size) - local).getDistance() < .001f)
        }
    }

    @Test fun reverseOpenRestartsOnlyForWideNearlyTransparentMenus() {
        assertTrue(popupReopenFromScratch(.60f, .15f))
        assertTrue(popupReopenFromScratch(1f, .01f))
        assertTrue(!popupReopenFromScratch(.599f, .15f))
        assertTrue(!popupReopenFromScratch(.60f, .151f))
    }

    @Test fun lightUsesTheSameInverseAsTheBlurredCardWhileDragging() {
        for (spring in listOf(.2f, .3f, .8f, 1.01f, 1f)) {
            val frame = PopupTransform(TransformOrigin(.87f, 1f), spring, 1.16f, 1f / 1.16f, Offset(23f, -14f))
            for (local in listOf(Offset.Zero, center, Offset(531f, 272f))) {
                val projected = screenPoint(frame, local)
                assertTrue((frame.localPosition(projected, size) - local).getDistance() < .005f)
            }
        }
    }

    @Test fun popupLightFollowsTheWholeFootprintAndStopsOutsideIt() {
        val radius = couiOpen17SpotlightRadius(100f, 800f, .5f, true)
        assertEquals(1250f, radius, .001f)
        fun outside(x: Float, y: Float) = popupLightOutside(x, y, radius, 588f, 616f)
        assertTrue(!outside(200f, 617f))
        assertTrue(!outside(200f, 616f + radius))
        assertTrue(outside(200f, 617f + radius))
        assertTrue(outside(-radius - 1f, 200f))
        assertTrue(outside(589f + radius, 200f))
        assertTrue(outside(55f, -radius - 1f))
    }

    @Test fun maskMovesBothEdgesOnWholePixelsAndClampsOvershoot() {
        val start = PopupRowBounds(40f, 41f, 20f, 1f)
        val end = PopupRowBounds(81f, 61f, 28f, 3f)
        assertEquals(PopupRowBounds(61f, 51f, 24f, 2f), start.toward(end, .5f))
        assertEquals(end, start.toward(end, 1.05f))
        assertEquals(start, start.toward(end, -.05f))
    }
}
