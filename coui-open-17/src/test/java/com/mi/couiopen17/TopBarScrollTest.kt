package com.mi.couiopen17

import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Test

class TopBarScrollTest {
    private val drag = NestedScrollSource.UserInput
    private val phone = Density(3.5f)
    private fun bar(scroll: ScrollState) =
        OpenBarState(exponentialDecay(), collapsible = true, scroll = scroll)

    @Test fun homeMaskUsesTheFullSettingsTravelWhileTheTitleKeepsItsOwnLayout() {
        val scroll = ScrollState(0)
        val state = bar(scroll)
        state.measure(193)
        // PYB110 .301: status bar 143, title 375 -> 182, native travel 406.
        fun frame(height: Int) = phone.appBarBlurBounds(height, state)
        state.onPreScroll(Offset(0f, -52.5f), drag)
        assertEquals(.5f, state.blurAlpha(105f), 0f)
        assertEquals(AppBarBlurBounds(-52, 731), frame(466))
        state.onPreScroll(Offset(0f, -52.5f), drag)
        assertEquals(1f, state.blurAlpha(105f), 0f)
        assertEquals(AppBarBlurBounds(-105, 731), frame(413))
        state.onPreScroll(Offset(0f, -88f), drag)
        assertEquals(AppBarBlurBounds(-193, 731), frame(325))
        scroll.dispatchRawDelta(30f)
        assertEquals(AppBarBlurBounds(-223, 731), frame(325))
        scroll.dispatchRawDelta(1f)
        assertEquals(AppBarBlurBounds(-224, 780), frame(325))
        scroll.dispatchRawDelta(182f)
        assertEquals(AppBarBlurBounds(-406, 780), frame(325))
        scroll.dispatchRawDelta(99f)
        assertEquals(AppBarBlurBounds(-406, 780), frame(325))
        scroll.dispatchRawDelta(-282f)
        assertEquals(AppBarBlurBounds(-223, 731), frame(325))
        scroll.dispatchRawDelta(-30f)
        state.onPostScroll(Offset.Zero, Offset(0f, 1f), drag)
        assertEquals(AppBarBlurBounds(-192, 731), frame(326))
        state.onPostScroll(Offset.Zero, Offset(0f, 192f), drag)
        assertEquals(0f, state.blurAlpha(105f), 0f)
        assertEquals(AppBarBlurBounds(0, 731), frame(518))
    }

    @Test fun restoredAndResizedHeadersUseOnlyTheirConsumedTravel() {
        val state = bar(ScrollState(24))
        state.measure(193)
        assertEquals(AppBarBlurBounds(-217, 731), phone.appBarBlurBounds(325, state))
        state.measure(230)
        assertEquals(AppBarBlurBounds(-254, 780), phone.appBarBlurBounds(325, state))
        state.measure(480)
        assertEquals(AppBarBlurBounds(-406, 780), phone.appBarBlurBounds(325, state))
        val tall = bar(ScrollState(0))
        tall.measure(480)
        tall.onPreScroll(Offset(0f, -240f), drag)
        assertEquals(AppBarBlurBounds(-240, 780), phone.appBarBlurBounds(565, tall))
    }

    @Test fun unboundHomeUsesTheNestedChildOffsetAndDensitySpecificThreshold() {
        val state = OpenBarState(exponentialDecay(), collapsible = true)
        val density = Density(2f)
        state.measure(110)
        state.onPreScroll(Offset(0f, -110f), drag)
        state.onPostScroll(Offset(0f, -18f), Offset.Zero, drag)
        // 2x: status 65, toolbar 104, full travel 232, extension 28.
        assertEquals(AppBarBlurBounds(-128, 429), density.appBarBlurBounds(169, state))
        state.onPostScroll(Offset(0f, 1f), Offset.Zero, drag)
        assertEquals(AppBarBlurBounds(-127, 401), density.appBarBlurBounds(169, state))
        state.onPostScroll(Offset(0f, 17f), Offset(0f, 110f), drag)
        assertEquals(AppBarBlurBounds(0, 401), density.appBarBlurBounds(279, state))
        assertEquals(0f, state.blurAlpha(60f), 0f)
    }

    @Test fun aResidualChildOffsetAtTheExpandedEdgeOnlyDrivesTheFade() {
        val state = OpenBarState(exponentialDecay(), collapsible = true)
        state.measure(193)
        state.onPostScroll(Offset(0f, -24f), Offset.Zero, drag)
        assertEquals(AppBarBlurBounds(0, 731), phone.appBarBlurBounds(518, state))
        assertEquals(24f / 105f, state.blurAlpha(105f), 0f)
        state.onPostScroll(Offset(0f, 24f), Offset.Zero, drag)
        assertEquals(0f, state.blurAlpha(105f), 0f)
    }

    @Test fun fixedDetailHasNoExtension() {
        assertEquals(AppBarBlurBounds(0, 325), phone.appBarBlurBounds(325, null))
    }

    @Test fun restoredListPinsBothTitleAndBlurFromFirstMeasure() {
        val scroll = ScrollState(380)
        val state = bar(scroll)
        assertEquals(1f, state.blurAlpha(105f), 0f)
        state.measure(193)
        assertEquals(-193f, state.heightOffset, 0f)
        assertEquals(1f, state.collapsedFraction, 0f)
        state.measure(150)
        assertEquals(-150f, state.heightOffset, 0f)
        assertEquals(380, scroll.value)
    }

    @Test fun directScrollAndResidualMotionCannotRevealTitleWhileAwayFromTop() {
        val scroll = ScrollState(0)
        val state = bar(scroll)
        state.measure(120)
        assertEquals(0f, state.blurAlpha(60f), 0f)
        scroll.dispatchRawDelta(50f)
        assertEquals(-120f, state.heightOffset, 0f)
        assertEquals(1f, state.blurAlpha(60f), 0f)
        assertEquals(Offset.Zero, state.onPostScroll(Offset.Zero, Offset(0f, 200f), drag))
        scroll.dispatchRawDelta(-49f)
        assertEquals(1f, state.collapsedFraction, 0f)
        scroll.dispatchRawDelta(-1f)
        state.onPostScroll(Offset(0f, 1f), Offset(0f, 90f), drag)
        assertEquals(-30f, state.heightOffset, 0f)
        assertEquals(.5f, state.blurAlpha(60f), 0f)
        assertEquals(30f, state.onPostScroll(Offset.Zero, Offset(0f, 100f), drag).y, 0f)
        assertEquals(0f, state.blurAlpha(60f), 0f)
    }

    @Test fun titleConsumesOnlyItsRemainingHeightAndKeepsItsOwnTabPosition() {
        val first = bar(ScrollState(0))
        val second = bar(ScrollState(0))
        first.measure(120)
        second.measure(120)
        first.onPreScroll(Offset(0f, -50f), drag)
        assertEquals(-70f, first.onPreScroll(Offset(0f, -180f), drag).y, 0f)
        assertEquals(0f, first.onPreScroll(Offset(0f, -1f), drag).y, 0f)
        assertEquals(1f, first.collapsedFraction, 0f)
        assertEquals(0f, second.collapsedFraction, 0f)
        assertEquals(0f, second.blurAlpha(60f), 0f)
    }

    @Test fun fixedDetailBarStillTracksItsContent() {
        val detail = OpenBarState(exponentialDecay(), collapsible = false)
        detail.measure(120)
        assertEquals(Offset.Zero, detail.onPreScroll(Offset(0f, -200f), drag))
        detail.onPostScroll(Offset(0f, -200f), Offset.Zero, drag)
        assertEquals(-200f, detail.contentOffset, 0f)
        assertEquals(0f, detail.heightOffset, 0f)
    }
}
