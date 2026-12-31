package com.mi.oruviax.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskResizeTest {
    private val pitch = Size(80f, 120f)

    private fun drag(
        x: Float, y: Float, w: Int = 1, h: Int = 1, vx: Float = 0f, vy: Float = 0f,
    ) = deskResizeSpan(w, h, Offset(x, y), pitch, Velocity(vx, vy))

    @Test fun spanPreviewUsesTheMeanPitchAndASeparateFlingGate() {
        assertEquals(1 to 1, drag(50f, 0f))
        assertEquals(2 to 1, drag(50.1f, 0f))
        assertEquals(1 to 1, drag(40f, 0f, vx = 1000f))
        assertEquals(2 to 1, drag(40f, 0f, vx = 1001f))
        assertEquals(1 to 1, drag(0f, 32f, vy = 2400f))
        assertEquals(1 to 1, drag(0f, -34f, h = 2, vy = -1001f))
        assertEquals(1 to 2, drag(0f, -34f, h = 2, vy = -999f))
        assertEquals(2 to 2, drag(36f, 36f))
    }

    @Test fun directionChangesAtTwentyTwoAndAHalfAndSixtySevenAndAHalfDegrees() {
        assertEquals(2 to 1, drag(100f, 41f))
        assertEquals(2 to 2, drag(100f, 42f))
        assertEquals(2 to 2, drag(42f, 100f))
        assertEquals(1 to 2, drag(41f, 100f))
        assertEquals(1 to 1, drag(-100f, -100f, 2, 2))
        assertEquals(2 to 1, drag(100f, -100f, 1, 2))
        assertEquals(1 to 2, drag(-100f, 100f, 2, 1))
    }

    @Test fun blockedDirectionsCannotTriggerOrMaskAnotherAxis() {
        assertEquals(1 to 1, drag(-500f, 40f))
        assertEquals(1 to 2, drag(-500f, 51f))
        assertEquals(2 to 2, drag(500f, 500f, 2, 2))
        assertEquals(2 to 1, drag(500f, -51f, 2, 2))
        assertEquals(2 to 1, deskResizeSpan(2, 1, Offset.Unspecified, pitch, Velocity.Zero))
        assertEquals(1 to 2, deskResizeSpan(1, 2, Offset(40f, 0f), Size.Zero, Velocity.Zero))
    }

    @Test fun allFourSpansShareTheSameCornerAndHandleMetricsAtRest() {
        val density = 3.5f
        val style = DeskStyle()
        val base = style.iconDp * density
        for (w in 1..2) for (h in 1..2) {
            val size = Size(base + 318f * (w - 1), base + 318f * (h - 1))
            val dp = if (w * h == 4) 28f else 20f
            assertEquals(dp, style.radiusFor(w, h), .0001f)
            assertEquals(dp * density, style.plateRadius(size, base), .0001f)
            assertEquals(base / 2, style.copy(corner = 2).plateRadius(size, base), .0001f)
            assertEquals(if (w * h == 1) 32.dp else 46.dp, deskHandleSize(w, h))
        }
        var previous = 0f
        for (px in 0..413) {
            val radius = style.plateRadius(Size(base + 318f, base + px), base)
            assertTrue(radius >= previous && (px == 0 || radius - previous < .16f))
            previous = radius
        }
    }

    @Test fun largeIconsUseTheSingleCellRadiusRegardlessOfSystemCorners() {
        for (corner in 0..2) for (columns in 3..5) for (progress in listOf(0, 80, 100)) {
            val style = DeskStyle(columns = columns, corner = corner, iconSize = progress)
            val base = style.iconDp * 3.5f
            assertEquals(DeskContour.Smooth, style.contourFor(2, 2))
            assertEquals(style.iconDp / 2, style.radiusFor(2, 2), .001f)
            assertEquals(base / 2, style.plateRadius(Size(base + 318, base + 318), base), .001f)
            if (corner == 2) {
                for ((w, h) in listOf(1 to 1, 1 to 2, 2 to 1))
                    assertEquals(DeskContour.Round, style.contourFor(w, h))
                for (px in 0..318) assertEquals(base / 2, style.plateRadius(Size(base + 318, base + px), base), .001f)
            }
        }
    }

    @Test fun gripUsesIndependentRadiusAndOnlyTheOuterPartOfTheQuarterCircle() {
        val style = DeskStyle(corner = 2)
        for (w in 1..2) for (h in 1..2) {
            val app = DeskItem("Update", 0, 0, w, h)
            val big = w == 2 && h == 2
            val small = w == 1 && h == 1
            for (item in listOf(app, app.copy(members = listOf("Display", "Update")))) {
                assertEquals(if (big) 90f else 50f, style.contourFor(w, h).gripSweep, 0f)
                assertEquals(98f, style.gripRadius(item, 98f, 3.5f), 0f)
                val oval = style.copy(corner = 1)
                assertEquals(if (small) 70f else 90f, oval.contourFor(w, h).gripSweep, 0f)
                val blueprint = if (big) 63f else 56f
                assertEquals(if (small) 65f else blueprint, oval.gripRadius(item, 61f, 3.5f), 0f)
                assertEquals(blueprint, style.copy(corner = 0).gripRadius(item, 70f, 3.5f), 0f)
            }
        }
    }

    @Test fun diagonalControlsGripWhileRadiusAndArtworkFollowSeparateSprings() {
        val grid = DeskMetrics(4, Size(290f, 318f), 196f, 0f, false, w2 = 514f)
        val app = DeskItem("Update", 0, 0)
        val big = app.copy(w = 2, h = 2)
        val visual = DeskResizeVisual(grid, DeskStyle(corner = 2), 3.5f, app)
        assertEquals(137f, deskSwitchRadius(98f, 3.5f, true), .001f)
        assertEquals(70f, deskSwitchRadius(98f, 3.5f, false), .001f)
        visual.step(big, Offset(355f, 355f), .016f)
        assertEquals(70f, visual.frame.sweep, .001f)
        assertTrue(visual.frame.radius in 99f..137f)
        assertTrue(visual.frame.blend in .001f..0.1f)
        repeat(65) { visual.step(big, grid.extent(big), .016f) }
        assertEquals(98f, visual.frame.radius, .001f)
        assertEquals(90f, visual.frame.sweep, .001f)
        assertEquals(1f, visual.frame.blend, 0f)
        visual.step(app, Offset(355f, 355f), .016f)
        assertEquals(70f, visual.frame.sweep, .001f)
        assertTrue(visual.frame.radius in 70f..97f)
    }
}
