package com.mi.couiopen17

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PopupRowInteractionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun draggingBetweenBottomRowsAndLeavingDoesNotSelectUntilAValidRelease() {
        val labels = listOf("Left", "Right", "Bottom", "Off")
        val selected = mutableListOf<Int>()
        rule.setContent {
            CouiOpen17Theme(dark = false) {
                Box(Modifier.fillMaxSize()) {
                    CouiOpen17ActionMenu(show = true, dismiss = {}, labels = labels) { selected.add(it) }
                }
            }
        }
        val last = rule.onNodeWithText(labels.last()).assertIsDisplayed()
        val third = rule.onNodeWithText(labels[2]).assertIsDisplayed()
        val step = last.fetchSemanticsNode().boundsInRoot.center.y -
            third.fetchSemanticsNode().boundsInRoot.center.y
        fun drag(reenter: Boolean) {
            last.performTouchInput {
                down(center)
                moveTo(center - Offset(0f, step), 64L)
                moveTo(center, 32L)
                moveTo(center + Offset(0f, step * 2), 48L)
                if (reenter) moveTo(center - Offset(0f, step), 60L)
                up()
            }
        }
        drag(false)
        rule.runOnIdle { assertTrue(selected.isEmpty()) }
        drag(true)
        rule.runOnIdle { assertEquals(listOf(2), selected) }
    }

    @Test fun largerTextAndWrappedRowsStillSelectTheReleaseItemInRtl() {
        val labels = listOf("First", "A line\nAnother line\nThird line", "Last")
        val selected = mutableListOf<Int>()
        rule.setContent {
            val scaled = Density(LocalDensity.current.density, fontScale = 1.3f)
            CompositionLocalProvider(LocalDensity provides scaled, LocalLayoutDirection provides LayoutDirection.Rtl) {
                CouiOpen17Theme(dark = false) {
                    Box(Modifier.fillMaxSize()) {
                        CouiOpen17ActionMenu(show = true, dismiss = {}, labels = labels) { selected.add(it) }
                    }
                }
            }
        }
        val first = rule.onNodeWithText(labels[0]).assertIsDisplayed().assertHeightIsAtLeast(40.dp)
        val wrapped = rule.onNodeWithText(labels[1]).assertIsDisplayed()
        val last = rule.onNodeWithText(labels[2]).assertIsDisplayed()
        val firstBounds = first.fetchSemanticsNode().boundsInRoot
        val wrappedBounds = wrapped.fetchSemanticsNode().boundsInRoot
        val lastBounds = last.fetchSemanticsNode().boundsInRoot
        assertTrue(wrappedBounds.height > firstBounds.height * 1.5f)
        first.performTouchInput {
            swipe(center, center + Offset(0f, lastBounds.center.y - firstBounds.center.y), durationMillis = 420L)
        }
        rule.runOnIdle { assertEquals(listOf(2), selected) }
        wrapped.performTouchInput { click() }
        rule.runOnIdle { assertEquals(listOf(2, 1), selected) }
    }
}
