package com.mi.oruviax

import androidx.activity.compose.setContent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.ui.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OverscrollTouchTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val scroll = ScrollState(0)
    private var clicks = 0
    private val clock get() = rule.mainClock
    private val root get() = rule.onRoot()

    private fun mount(horizontal: Boolean, test: () -> Unit) {
        val appearance = Appearance()
        val kit = UiStyle.COUI.kit
        rule.runOnUiThread {
            rule.activity.setContent {
                CompositionLocalProvider(
                    LocalAppearance provides appearance, LocalLayoutDirection provides LayoutDirection.Ltr,
                ) {
                    kit.Theme(dark = true, accent = appearance.accent) {
                        val target = Modifier.testTag("stretchTarget").clickable { clicks++ }
                        if (horizontal) {
                            Row(Modifier.fillMaxSize().horizontalScroll(scroll),
                                verticalAlignment = Alignment.CenterVertically) {
                                Spacer(Modifier.width(40.dp))
                                Box(target.size(80.dp))
                                Spacer(Modifier.width(1800.dp))
                            }
                        } else {
                            kit.PageColumn(PaddingValues(top = 100.dp), scroll) {
                                Box(target.fillMaxWidth().height(64.dp))
                                Box(Modifier.fillMaxWidth().height(2400.dp).clickable { clicks++ })
                            }
                        }
                    }
                }
            }
        }
        rule.onNodeWithTag("stretchTarget").assertIsDisplayed()
        clock.autoAdvance = false
        try {
            test()
        } finally {
            clock.autoAdvance = true
        }
    }

    private fun center() = rule.onNodeWithTag("stretchTarget")
        .assertIsDisplayed().fetchSemanticsNode().boundsInRoot.center

    private fun pull(horizontal: Boolean) {
        root.performTouchInput {
            down(center)
            val axis = if (horizontal) Offset(width.toFloat(), 0f) else Offset(0f, height.toFloat())
            moveBy(axis * .15f, 80)
            moveBy(axis * .10f, 80)
        }
        clock.advanceTimeBy(64)
        root.performTouchInput { advanceEventTime(150); up() }
        clock.advanceTimeBy(304)
    }

    private fun tapDuringReturn(horizontal: Boolean) = mount(horizontal) {
        val rest = center()
        pull(horizontal)
        var previous = Float.MAX_VALUE
        repeat(5) { i ->
            // Touch the visible target, never its resting position or semantics action.
            val point = center()
            val distance = (point - rest).getDistance()
            if (i == 0) assertTrue("Missing visible stretch", distance > 5f)
            assertTrue("Return jumped from $previous to $distance", distance <= previous + .5f)
            previous = distance
            rule.runOnIdle { assertFalse(scroll.isScrollInProgress) }
            root.performTouchInput { click(point) }
            clock.advanceTimeBy(48)
            rule.runOnIdle { assertEquals("Lost tap $i at displacement $distance", i + 1, clicks) }
            clock.advanceTimeBy(144)
        }
        clock.advanceTimeBy(2400)
        assertEquals(rest, center())
    }

    @Test fun verticalReboundKeepsTaps() = tapDuringReturn(false)

    @Test fun horizontalReboundKeepsTaps() = tapDuringReturn(true)

    @Test fun reverseDragCanTakeOverAVisibleRebound() = mount(false) {
        val rest = center()
        pull(false)
        assertTrue(center().y > rest.y + 5f)
        root.performTouchInput {
            down(center)
            moveBy(Offset(0f, -height * .16f), 90)
            moveBy(Offset(0f, -height * .18f), 90)
        }
        clock.advanceTimeBy(64)
        rule.runOnIdle { assertTrue(scroll.value > 0) }
        root.performTouchInput { up() }
        clock.advanceTimeBy(48)
        rule.runOnIdle { assertEquals(0, clicks) }
    }

    @Test fun firstTapStillStopsARealContentFling() = mount(false) {
        root.performTouchInput {
            swipe(Offset(center.x, height * .78f), Offset(center.x, height * .44f), 150)
        }
        clock.advanceTimeBy(64)
        rule.runOnIdle { assertTrue(scroll.value > 0 && scroll.isScrollInProgress) }
        root.performTouchInput { click(center) }
        clock.advanceTimeBy(160)
        rule.runOnIdle {
            assertFalse(scroll.isScrollInProgress)
            assertEquals(0, clicks)
        }
        root.performTouchInput { click(center) }
        clock.advanceTimeBy(48)
        rule.runOnIdle { assertEquals(1, clicks) }
    }
}
