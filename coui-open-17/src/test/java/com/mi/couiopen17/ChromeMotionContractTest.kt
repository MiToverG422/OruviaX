package com.mi.couiopen17

import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class ChromeMotionContractTest {
    private val touch = NestedScrollSource.UserInput

    @Test fun searchSamplesTheVisiblePositionEvenWhenTheScrollTargetIsAlreadyPinned() {
        val position = mutableFloatStateOf(0f)
        val state = OpenBarState(exponentialDecay(), true, scroll = ScrollState(0))
        state.measure(406)
        val motion = SearchHeaderMotion(position, mutableFloatStateOf(0f))
        state.searchMotion = motion
        state.onPreScroll(Offset(0f, -450f), touch)
        assertEquals(.2f, motion.response, 0f)
        assertEquals(-406f, state.restingOffset, 0f)
        for ((fraction, radius) in listOf(0f to 25f, .5f to 12.5f, 1f to 0f)) {
            position.floatValue = fraction
            assertEquals((-406f * fraction).roundToInt(), state.materialOffsetPx(406))
            assertEquals(radius, searchBlurRadiusPx(state.heightOffset, state.expansionPx), 0f)
        }
        state.onPostScroll(Offset.Zero, Offset(0f, 100f), touch)
        assertEquals(.1f, motion.response, 0f)
        assertEquals(-306f, state.restingOffset, 0f)
        assertEquals(-406f, state.heightOffset, 0f)
    }

    @Test fun aHalfwayReleaseSettlesAndAnUpwardFlingHandsOffUnusedMomentum() {
        val clock = object : MonotonicFrameClock {
            var time = 0L
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                time += 16_000_000L
                return onFrame(time)
            }
        }
        runBlocking(clock) {
            val header = OpenBarState(exponentialDecay(), true)
            header.measure(200)
            header.onPreScroll(Offset(0f, -99f), touch)
            header.onPostFling(Velocity.Zero, Velocity.Zero)
            assertEquals(0f, header.heightOffset, 0f)
            header.onPreScroll(Offset(0f, -100f), touch)
            header.onPostFling(Velocity.Zero, Velocity.Zero)
            assertEquals(-200f, header.heightOffset, 0f)
            header.onPostScroll(Offset.Zero, Offset(0f, 50f), touch)
            val used = header.onPostFling(Velocity.Zero, Velocity(400f, -2000f))
            assertEquals(0f, used.x, 0f)
            assertTrue(used.y > -2000f && used.y < 0f)
            assertEquals(-200f, header.heightOffset, 0f)
        }
    }

    @Test fun fractionalDensitiesAndSmallWindowsKeepTheCorrectMeasurementOrder() {
        with(Density(3.25f)) {
            assertEquals(22, dockedLabelBottomPx())
            assertEquals(1170, dialogPanelWidthPx(1456))
            assertEquals(976, dialogPanelWidthPx(1080))
            assertEquals(0, dialogPanelWidthPx(100))
        }
    }

    @Test fun dialogReversalKeepsThePartialEntranceAndTheLastBackSample() {
        fun slide(enter: Float, exit: Float, back: Float = 0f) =
            dialogSlidePx(Offset(enter, exit), sheetHeight = 400f, windowHeight = 1800f, back = back)
        assertEquals(400f, slide(1f, 0f), 0f)
        assertEquals(200f, slide(.5f, 0f), 0f)
        assertEquals(1000f, slide(.25f, .5f), 0f)
        assertEquals(1800f, slide(0f, 1f), 0f)
        assertEquals(100f, slide(0f, 0f, .25f), 0f)
    }
}
