package com.mi.couiopen17

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.overscroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IndependentControlLayoutTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun settingsKeepLabelAndFooterSpacing() {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                CouiOpen17Theme(dark = false) {
                    BasicComponent(
                        "Title", Modifier.width(248.dp), summary = "Details", endActions = {},
                        bottomAction = { Box(Modifier.size(18.dp).testTag("below")) },
                    )
                }
            }
        }
        val title = rule.onNodeWithText("Title").fetchSemanticsNode().boundsInRoot
        val note = rule.onNodeWithText("Details").fetchSemanticsNode().boundsInRoot
        val footer = rule.onNodeWithTag("below").fetchSemanticsNode().boundsInRoot
        assertEquals(0f, note.top - title.bottom, .5f)
        assertEquals(16f, footer.top - note.bottom, .5f)
        assertEquals(title.left, footer.left, .5f)
    }

    @Test fun toggleDispatchesOnlyOnceAndExposesItsState() {
        var calls = 0
        val checked = mutableStateOf(false)
        val enabled = mutableStateOf(true)
        rule.setContent {
            CouiOpen17Theme(dark = true) {
                CouiOpen17Switch(
                    checked.value, { calls++; checked.value = it }, Modifier.testTag("switch"), enabled.value,
                )
            }
        }
        val toggle = rule.onNodeWithTag("switch")
        toggle.assertIsOff().performClick()
        toggle.assertIsOn()
        rule.runOnIdle { enabled.value = false }
        toggle.assertIsNotEnabled().assertIsOn()
        rule.runOnIdle { assertEquals(1, calls) }
    }

    @Test fun dropdownDisabledEntryCannotBeTappedAndUpdatesWhenEnabled() {
        var selected = -1
        val blocked = mutableStateOf(setOf(0))
        rule.setContent {
            CouiOpen17Theme(dark = true) {
                CouiOpen17DropdownPreference(
                    "Appearance", listOf("Preview only", "Current"), 1, disabledItems = blocked.value,
                ) { selected = it }
            }
        }
        rule.onNodeWithText("Appearance").performClick()
        val option = rule.onNodeWithText("Preview only")
        option.assertIsNotEnabled().performTouchInput { click() }
        rule.runOnIdle {
            assertEquals(-1, selected)
            blocked.value = emptySet()
        }
        option.assertIsEnabled().performClick()
        rule.runOnIdle { assertEquals(0, selected) }
    }

    @Test fun onlyUserOverscrollIsConsumedAndDetachClearsTheEffect() {
        val mounted = mutableStateOf(true)
        val effect = CouiOpen17OverscrollFactory.createOverscrollEffect()
        rule.setContent {
            if (mounted.value) Box(Modifier.size(128.dp).overscroll(effect))
        }
        val drag = Offset(20f, 60f)
        rule.runOnIdle {
            effect.applyToScroll(drag, NestedScrollSource.SideEffect) { Offset.Zero }
            assertFalse(effect.isInProgress)
            effect.applyToScroll(drag, NestedScrollSource.UserInput) { Offset.Zero }
            assertTrue(effect.isInProgress)
            effect.applyToScroll(Offset(-30f, -40f), NestedScrollSource.UserInput) { offered ->
                assertEquals(-10f, offered.x, .01f)
                assertEquals(0f, offered.y, .01f)
                offered
            }
            assertTrue(effect.isInProgress)
            // At the exact crossing, integer truncation of the reverse gain
            // must not leave a one-pixel stretch which steals the next tap.
            effect.applyToScroll(Offset(0f, -100f), NestedScrollSource.UserInput) { it }
            assertFalse(effect.isInProgress)
            effect.applyToScroll(Offset(20f, 0f), NestedScrollSource.UserInput) { Offset.Zero }
            effect.applyToScroll(Offset(-20f, 0f), NestedScrollSource.UserInput) { it }
            assertFalse(effect.isInProgress)
            effect.applyToScroll(drag, NestedScrollSource.UserInput) { Offset.Zero }
            assertTrue(effect.isInProgress)
            mounted.value = false
        }
        rule.runOnIdle { assertFalse(effect.isInProgress) }
    }
}
