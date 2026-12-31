package com.mi.couiopen17

import android.graphics.RenderNode
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class SearchInteractionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun cancelGlassKeepsItsBackgroundDuringRevealAndRebound() {
        val field = TextFieldState()
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                CouiOpen17Theme(dark = true) {
                    CouiOpen17ButtonBackdrop(
                        Modifier.fillMaxWidth().height(96.dp),
                        background = { Box(Modifier.fillMaxWidth().height(96.dp).background(Color(0xFFF0E5B0))) },
                    ) {
                        CouiOpen17SearchBar(
                            field, "", "Clear", Modifier.testTag("glass"),
                            homeScroll = rememberCouiOpen17PageScroll(),
                            material = CouiOpen17ToolbarMaterial.BottomBar,
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        val content = rule.activity.findViewById<View>(android.R.id.content)
        val row = rule.onNodeWithTag("glass", true).fetchSemanticsNode()
        // Inside the end padding, away from the text and rim.
        val x = with(rule.density) {
            val inset = searchInsetDp(row.size.width / density, content.height / density)
            row.size.width - (inset + 10).dp.roundToPx()
        }
        val y = row.positionInRoot.y.roundToInt() + row.size.height / 2
        val samples = mutableListOf<Int>()
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnUiThread { field.setTextAndPlaceCursorAtEnd("a") }
            // Only render the synthetic test content. A parent blur used to
            // isolate the native glass twice as the reveal spring crossed 1.
            for (step in listOf(240L, 560L, 400L)) {
                rule.mainClock.advanceTimeBy(step)
                rule.waitForIdle()
                rule.runOnUiThread {
                    val root = RenderNode("CancelGlass").apply { setPosition(0, 0, content.width, content.height) }
                    content.draw(root.beginRecording())
                    root.endRecording()
                    val frame = renderSdr(root)
                    samples.add(frame.getPixel(x, y))
                    frame.recycle()
                    root.discardDisplayList()
                }
            }
        } finally {
            rule.mainClock.autoAdvance = true
        }
        for (shift in listOf(16, 8, 0)) {
            val channels = samples.map { (it ushr shift) and 255 }
            assertTrue("cancel glass channel $shift changed $channels", channels.all { abs(it - channels.last()) <= 6 })
        }
        assertTrue("Expected tinted glass over the test background", (samples.last() ushr 16 and 255) in 70..140)
    }

    @Test fun inputSearchClearAndCancelHaveDistinctOutcomes() {
        val state = TextFieldState()
        val submitted = mutableListOf<String>()
        var cancelled = 0
        val cancel = rule.activity.getString(android.R.string.cancel)
        rule.setContent {
            CouiOpen17Theme(dark = false) {
                CouiOpen17SearchBar(
                    state, "Find", "Clear", Modifier.testTag("search"),
                    onSearch = { submitted.add(it) }, onCancel = { cancelled++ },
                )
            }
        }
        rule.onNodeWithTag("search").assertHeightIsEqualTo(52.dp)
        rule.onNodeWithText(cancel).assertDoesNotExist()
        val field = rule.onNode(hasSetTextAction(), useUnmergedTree = true)
        field.performClick()
        field.performTextInput("Wi-Fi")
        field.performImeAction()
        rule.runOnIdle { assertEquals(listOf("Wi-Fi"), submitted) }
        rule.onNodeWithContentDescription("Clear").performClick()
        field.assertIsFocused()
        rule.runOnIdle {
            assertEquals("", state.text.toString())
            assertEquals(0, cancelled)
        }
        field.performTextInput("Back")
        rule.onNodeWithText(cancel).performClick()
        field.assertIsNotFocused()
        rule.onNodeWithText(cancel).assertDoesNotExist()
        rule.runOnIdle {
            assertEquals("", state.text.toString())
            assertEquals(1, cancelled)
        }
    }

    @Test fun rtlRestoredQueryCanBeClearedOrCancelledWithoutStealingFocus() {
        val state = TextFieldState("Saved")
        var cancelled = 0
        val cancel = rule.activity.getString(android.R.string.cancel)
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                CouiOpen17Theme(dark = true) {
                    Box(Modifier.fillMaxWidth()) {
                        CouiOpen17SearchBar(state, "Find", "Clear", onCancel = { cancelled++ })
                    }
                }
            }
        }
        val field = rule.onNode(hasSetTextAction(), useUnmergedTree = true)
        field.assertIsNotFocused()
        rule.onNodeWithText(cancel).performTouchInput { swipeRight() }
        rule.runOnIdle {
            assertEquals("Saved", state.text.toString())
            assertEquals(0, cancelled)
        }
        rule.onNodeWithContentDescription("Clear").performClick()
        field.assertIsNotFocused()
        rule.onNodeWithText(cancel).assertDoesNotExist()
        rule.runOnIdle { assertEquals("", state.text.toString()) }
    }
}
