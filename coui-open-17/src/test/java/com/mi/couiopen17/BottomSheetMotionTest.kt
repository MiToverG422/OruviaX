package com.mi.couiopen17

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class BottomSheetMotionTest {
    @Test fun responseInterpolatesFromThePeekHeightToTheWindow() {
        assertEquals(.25f, sheetResponse(true, 60f, 900f, 82f), .0001f)
        assertEquals(.35f, sheetResponse(true, 491f, 900f, 82f), .0001f)
        assertEquals(.45f, sheetResponse(true, 900f, 900f, 82f), .0001f)
        assertEquals(.18f, sheetResponse(false, 66f, 900f, 66f), .0001f)
        assertEquals(.37f, sheetResponse(false, 66f, 66f, 66f), .0001f)
    }

    @Test fun directAndNestedReleasesUseDifferentRules() {
        assertFalse(sheetShouldHide(.5f, Velocity(0f, 500f), false, 1f))
        assertTrue(sheetShouldHide(.5001f, Velocity.Zero, false, 1f))
        assertTrue(sheetShouldHide(.1f, Velocity(0f, 501f), false, 1f))
        assertFalse(sheetShouldHide(.1f, Velocity(600f, 501f), false, 1f))
        assertFalse(sheetShouldHide(.8f, Velocity(0f, -600f), false, -1f))
        assertFalse(sheetShouldHide(.8f, Velocity.Zero, true, -1f))
        assertTrue(sheetShouldHide(.1f, Velocity.Zero, true, 1f))
    }

    @Test fun onlyUserOverscrollMovesThePanelAndRemainderGoesBackToTheList() {
        val clock = object : MonotonicFrameClock {
            var time = 0L
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                time += 16_000_000L
                return onFrame(time)
            }
        }
        runBlocking(clock) {
            var requests = 0
            val motion = BottomSheetMotion(this) { requests++ }
            motion.travel = 400f
            motion.parent = 1000f
            motion.peek = 82f
            motion.settle(true)
            yield()
            assertEquals(0f, motion.fraction, .0001f)
            val down = Offset(0f, 100f)
            val touch = NestedScrollSource.UserInput
            assertEquals(Offset.Zero, motion.onPreScroll(down, touch))
            assertEquals(Offset.Zero, motion.onPostScroll(Offset.Zero, down, NestedScrollSource.SideEffect))
            assertEquals(down, motion.onPostScroll(Offset.Zero, down, touch))
            assertEquals(.9f, motion.dim, .0001f)
            assertEquals(Offset(0f, -100f), motion.onPreScroll(Offset(0f, -160f), touch))
            motion.release(Velocity.Zero)
            yield()
            assertEquals(0, requests)
            motion.beginPointer()
            motion.drag(240f)
            motion.release(Velocity.Zero, cancel = true)
            yield()
            assertEquals(0, requests)
            assertEquals(0f, motion.fraction, .0001f)
            motion.beginPointer()
            motion.onPostScroll(Offset.Zero, down, touch)
            motion.release(Velocity.Zero)
            assertEquals(Offset.Zero, motion.onPostScroll(Offset.Zero, down, touch))
            motion.onPreFling(Velocity(0f, 650f))
            assertEquals(1, requests)
        }
    }
}
