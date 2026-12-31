package com.mi.oruviax.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Velocity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskGesturePhysicsTest {
    private val grid = DeskMetrics(4, Size(100f, 120f), 60f, 20f, false, labelReach = 36f)
    private val icon = DeskItem("A", 0, 0)

    @Test fun holdUsesSystemSettingAndDragUsesAccumulatedPath() {
        assertEquals(300L, deskHoldTimeout(400L))
        assertEquals(750L, deskHoldTimeout(1000L))
        val normal = DeskDragThreshold(Offset.Zero, 56f)
        assertFalse(normal.crossed(Offset(28f, 0f), false))
        assertFalse(normal.crossed(Offset.Zero, false))
        assertTrue(normal.crossed(Offset(1f, 0f), false))
        val deep = DeskDragThreshold(Offset.Zero, 56f)
        assertFalse(deep.crossed(Offset(170f, 0f), true))
        assertTrue(deep.crossed(Offset(171f, 0f), true))
        val multiple = DeskDragThreshold(Offset.Zero, 11.2f, multiple = true)
        assertFalse(multiple.crossed(Offset(10f, 0f), false))
        assertFalse(multiple.crossed(Offset.Zero, false))
        assertTrue(multiple.crossed(Offset(12f, 0f), true))
        val slow = DeskDragThreshold(Offset.Zero, 56f)
        repeat(113) { assertFalse(slow.crossed(Offset(it * .5f, 0f), false)) }
        assertTrue(slow.crossed(Offset(57f, 0f), false))
    }

    @Test fun labelAndBadgeAreTouchableWithoutFillingTheWholeCell() {
        val layout = DeskLayout.initial(4, listOf("A"))
        assertEquals(Rect(14f, 14f, 86f, 120f), grid.touchBounds(icon))
        assertEquals("A", grid.hit(Offset(50f, 107f), layout)?.id)
        assertNull(grid.hit(Offset(4f, 55f), layout))
        val small = DeskMetrics(4, grid.cell, 40f, 20f, false)
        assertNull(small.hit(Offset(74f, 15f), layout))
        assertEquals("A", small.hit(Offset(74f, 15f), layout, 19f)?.id)
    }

    @Test fun handleUsesPaddedBottomEndInBothDirections() {
        val plate = Rect(100f, 200f, 296f, 396f)
        assertEquals(Rect(219f, 340f, 331f, 452f), deskResizeHandleBounds(plate, 1, 1, false, 3.5f))
        assertEquals(Rect(65f, 340f, 177f, 452f), deskResizeHandleBounds(plate, 1, 1, true, 3.5f))
        assertEquals(161f, deskResizeHandleBounds(plate, 2, 1, true, 3.5f).width, 0f)
    }

    @Test fun blockedAxisUsesPixelResistanceWithoutTriggeringAFlingOnTheOtherAxis() {
        assertEquals(50f, deskFingerDelta(101f, true), 0f)
        assertEquals(-50f, deskFingerDelta(-101f, true), 0f)
        assertEquals(60f, deskFingerDelta(1000f, false), 0f)
        assertEquals(-60f, deskFingerDelta(-1000f, false), 0f)
        assertTrue(deskFingerDelta(100000f, false) < 120f)
        val desk = DeskEditor(listOf("A", "B", "C", "D"), null, mutableStateOf(null))
        desk.attach(grid)
        val last = checkNotNull(desk.item("D"))
        desk.resize = DeskResize(last, Offset.Zero)
        desk.updateResize(Offset(200f, 42f), Velocity(1400f, 0f))
        assertNull(desk.preview)
        desk.updateResize(Offset(200f, 80f))
        assertEquals(1 to 2, desk.resize?.span)
        desk.finishResize()
        assertEquals(last.copy(h = 2), desk.item("D"))
    }

    @Test fun rtlDragReversesOnlyTheHorizontalInputAndCanBeCancelled() {
        val desk = DeskEditor(listOf("A"), null, mutableStateOf(null))
        desk.attach(DeskMetrics(4, grid.cell, 60f, 20f, true))
        desk.resize = DeskResize(icon, Offset(300f, 100f))
        desk.updateResize(Offset(220f, 180f))
        assertEquals(2 to 2, desk.resize?.span)
        desk.updateResize(Offset(300f, 100f))
        assertNull(desk.preview)
        desk.updateResize(Offset(220f, 100f))
        assertEquals(2 to 1, desk.resize?.span)
        desk.cancelGesture()
        assertEquals(icon, desk.item("A"))
        assertNull(desk.preview)
        assertNull(desk.resize)
    }

    @Test fun plateUsesIndependentMoveAndSettleSpringsAndCanReverse() {
        val size = Offset(60f, 60f)
        val motion = DeskResizeMotion(size)
        val resize = DeskResize(icon, Offset.Zero)
        val dt = 1f / 120
        val delta = Offset(40f, -40f)
        motion.step(grid, icon, resize, delta, dt)
        // First update splits the frame between the old and new targets.
        // The resulting half-pixel displacement still rounds to zero.
        assertEquals(size, motion.size)
        motion.step(grid, icon, resize, delta, dt)
        assertTrue(motion.size.x > size.x && motion.size.x < 80f)
        repeat(90) { motion.step(grid, icon, resize, delta, dt) }
        assertEquals(Offset(80f, 56f), motion.size)
        val wide = icon.copy(w = 2)
        motion.step(grid, wide, resize, Offset(80f, 0f), dt)
        assertTrue(motion.size.x > 80f && motion.size.x < grid.w2)
        repeat(10) { motion.step(grid, wide, resize, Offset(80f, 0f), dt) }
        repeat(180) { motion.step(grid, icon, resize, Offset.Zero, dt) }
        assertEquals(size, motion.size)
        val velocity = deskResizeVelocity(Velocity(-32000f, 1500f))
        assertEquals(Offset(10000f / 150f, 10f), velocity)
        resize.released = true
        resize.releaseVelocity = velocity
        repeat(180) { motion.step(grid, wide, null, Offset.Zero, dt) }
        assertEquals(Offset(grid.w2, grid.side), motion.size)
    }

    @Test fun filteredResizeDefersTheThresholdResistsOvershootAndDropsStaleFrames() {
        val desk = DeskEditor(listOf("A"), null, mutableStateOf(null)).apply { attach(grid) }
        val session = DeskResize(icon, Offset.Zero)
        desk.resize = session
        val motion = DeskResizeMotion(Offset(grid.side, grid.side))
        fun step() {
            motion.step(grid, icon, session, session.delta, 1f / 120) { delta ->
                desk.previewResize(session, delta)
                desk.preview?.items?.single() ?: icon
            }
        }
        desk.moveResize(Offset(80f, 0f))
        step()
        assertEquals(1 to 1, session.span)
        assertTrue(motion.size.x > grid.side)
        repeat(60) { step() }
        assertEquals(2 to 1, session.span)
        desk.moveResize(Offset(240f, 0f))
        repeat(90) { step() }
        assertTrue(motion.size.x > grid.w2 && motion.size.x < grid.w2 + 120f)
        assertEquals(grid.side, motion.size.y, .01f)
        desk.moveResize(Offset.Zero)
        repeat(15) { step() }
        assertEquals(1 to 1, session.span)
        assertTrue("reversal must animate after settling", motion.size.x > grid.side + 5f)
        repeat(170) { step() }
        assertEquals(1 to 1, session.span)
        assertEquals(Offset(grid.side, grid.side), motion.size)
        desk.cancelGesture()
        desk.previewResize(session, Offset(80f, 80f))
        assertNull(desk.preview)
    }

    @Test fun releasingAShortPullUsesTheCriticalReturnWithoutOvershoot() {
        val size = Offset(grid.side, grid.side)
        val motion = DeskResizeMotion(size)
        val session = DeskResize(icon, Offset.Zero)
        motion.step(grid, icon, session, Offset(40f, 0f), 0f)
        session.released = true
        val expected = DeskSpring(motion.size)
        repeat(130) {
            expected.advance(size, .01f, .45f, 0f)
            motion.step(grid, icon, null, Offset.Zero, .01f)
            if (motion.size == size) {
                assertTrue((expected.value - size).getDistance() < .75f)
                assertTrue(kotlin.math.abs(expected.velocity.x) < 46.875f)
            } else assertEquals(expected.value, motion.size)
            assertTrue(motion.size.x >= grid.side)
        }
        assertTrue(motion.restingAt(size))
    }

    @Test fun releaseKeepsTheFilteredStopAndDoesNotRestartItsSpring() {
        val desk = DeskEditor(listOf("A"), null, mutableStateOf(null)).apply { attach(grid) }
        val session = DeskResize(icon, Offset.Zero)
        desk.resize = session
        val motion = DeskResizeMotion(grid.extent(icon))
        val reference = DeskResizeMotion(grid.extent(icon))
        val other = DeskResize(icon, Offset.Zero)
        val dt = .016f
        val hand = Offset(90f, 0f)
        repeat(6) {
            motion.step(grid, icon, session, hand, dt) { filtered ->
                desk.previewResize(session, filtered)
                desk.candidate.items.single()
            }
            reference.step(grid, desk.candidate.items.single(), other, hand, dt)
        }
        assertTrue(session.switching)
        desk.updateResize(Offset(0f, 120f), Velocity(0f, 4000f))
        desk.finishResize()
        val wide = icon.copy(w = 2)
        assertEquals(wide, desk.layout.items.single())
        repeat(12) {
            motion.step(grid, wide, null, Offset.Zero, dt)
            reference.step(grid, wide, other, hand, dt)
            assertEquals(reference.size, motion.size)
        }
    }
}
