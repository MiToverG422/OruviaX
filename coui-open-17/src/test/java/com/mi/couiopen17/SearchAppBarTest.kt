package com.mi.couiopen17

import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Density
import org.junit.Assert.*
import org.junit.Test

class SearchAppBarTest {
    private val phone = Density(3.5f)
    private val position = mutableFloatStateOf(0f)
    private val edit = mutableFloatStateOf(0f)
    private val state = OpenBarState(exponentialDecay(), true, scroll = ScrollState(0)).apply {
        measure(224)
        searchMotion = SearchHeaderMotion(position, edit)
    }

    @Test fun overlayExtendsAtTheTitleMinimumAndFollowsTheFullSearchTravel() {
        fun frame(distance: Int, hidden: Int = 0): AppBarBlurBounds {
            position.floatValue = distance / 224f
            edit.floatValue = hidden / 182f
            return phone.appBarBlurBounds(731 - distance - hidden, state,
                pinnedSearch = true, searchEditing = hidden > 0)
        }
        assertEquals(AppBarBlurBounds(0, 731), frame(0))
        assertEquals(AppBarBlurBounds(-105, 731), frame(105))
        assertEquals(1f, state.blurAlpha(105f), .0001f)
        assertEquals(AppBarBlurBounds(-223, 731), frame(223))
        assertEquals(AppBarBlurBounds(-224, 780), frame(224))
        assertEquals(AppBarBlurBounds(-315, 780), frame(224, 91))
        assertEquals(AppBarBlurBounds(-406, 780), frame(224, 182))
        assertEquals(AppBarBlurBounds(-120, 731), frame(120))
    }

    @Test fun editingDoesNotLetResultsMoveTheHeaderOrOverwriteTheRestoreTarget() {
        for (distance in listOf(0, 112, 113, 224)) {
            state.restoreCollapse(distance / 224f)
            position.floatValue = distance / 224f
            state.setSearchEditing(true)
            position.floatValue = 1f
            edit.floatValue = 1f
            val drag = NestedScrollSource.UserInput
            assertEquals(Offset.Zero, state.onPostScroll(Offset.Zero, Offset(0f, 300f), drag))
            assertEquals(Offset.Zero, state.onPreScroll(Offset(0f, -50f), drag))
            assertEquals(-224f, state.heightOffset, 0f)
            assertEquals(-182, state.searchEditOffset(182))
            state.setSearchEditing(false)
            edit.floatValue = 0f
            assertEquals(if (distance <= 112) 0f else -224f, state.restingOffset, 0f)
        }
    }

    @Test fun aSingleRowCanHoldBothTitlePositions() = kotlinx.coroutines.runBlocking {
        for (fraction in listOf(.5f, .501f, 1f, 0f)) {
            state.restoreCollapse(fraction)
            state.onPostFling(androidx.compose.ui.unit.Velocity.Zero, androidx.compose.ui.unit.Velocity.Zero)
            assertEquals(if (fraction > .5f) 1f else 0f, state.collapsedFraction, 0f)
        }
    }

    @Test fun searchContentUsesSeparateEntranceAndExitCurves() {
        assertEquals(.125f, searchContentOpacity(.5f, true), 0f)
        assertEquals(.5f, searchContentOpacity(.5f, false), 0f)
    }

    @Test fun interruptedCancelKeepsTheInitialAnchorAndContinuousOpacity() {
        val motion = checkNotNull(state.searchMotion)
        state.setSearchEditing(true)
        edit.floatValue = .5f
        position.floatValue = .8f
        assertEquals(.125f, motion.contentAlpha, .0001f)
        state.setSearchEditing(false)
        assertEquals(.125f, motion.contentAlpha, .0001f)
        assertEquals(731, phone.appBarBlurBounds(461, state, pinnedSearch = true).height)
        edit.floatValue = .4f
        val before = motion.contentAlpha
        state.setSearchEditing(true)
        assertEquals(before, motion.contentAlpha, .0001f)
        assertEquals(0f, state.restingOffset, 0f)
        edit.floatValue = 1f
        assertEquals(0f, motion.contentAlpha, 0f)
        state.setSearchEditing(false)
        edit.floatValue = 0f
        assertEquals(1f, motion.contentAlpha, 0f)
    }
}
