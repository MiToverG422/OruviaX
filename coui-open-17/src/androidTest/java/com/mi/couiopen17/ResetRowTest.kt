package com.mi.couiopen17

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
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

@RunWith(AndroidJUnit4::class)
class ResetRowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val reset get() = rule.onNodeWithContentDescription("Restore setting")
    private val noClick = SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick)

    @Test fun valueFollowsTitleWithEightDpGapAndResetStaysAtEnd() {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                CouiOpen17Theme(dark = false) {
                    CouiOpen17ResetRow(
                        "Size", "Restore setting", {}, isDefault = false, value = "56 dp",
                        modifier = Modifier.testTag("row"),
                    )
                }
            }
        }
        val title = rule.onNodeWithText("Size").fetchSemanticsNode().boundsInRoot
        val value = rule.onNodeWithText("56 dp").fetchSemanticsNode().boundsInRoot
        val row = rule.onNodeWithTag("row").fetchSemanticsNode().boundsInRoot
        val action = reset.fetchSemanticsNode().boundsInRoot
        assertEquals(with(rule.density) { 8.dp.toPx() }, value.left - title.right, 1f)
        assertEquals(title.center.y, value.center.y, 1f)
        assertEquals(with(rule.density) { 16.dp.toPx() }, row.right - action.right, 1f)
        assertTrue(action.left > value.right)
    }

    @Test fun longValueWrapsBelowTitleAndDisabledResetHasNoAction() {
        val title = "Icon label size and appearance"
        val value = "Rounded square"
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                CouiOpen17Theme(dark = true) {
                    CouiOpen17ResetRow(
                        title, "Restore setting", { error("Disabled reset") },
                        isDefault = false, value = value, enabled = false, modifier = Modifier.width(220.dp),
                    )
                }
            }
        }
        val heading = rule.onNodeWithText(title).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val display = rule.onNodeWithText(value).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val action = reset.assertIsNotEnabled().assert(noClick).fetchSemanticsNode().boundsInRoot
        assertTrue(display.top >= heading.bottom - 1f)
        assertEquals(heading.left, display.left, 1f)
        assertTrue(display.right < action.left)
    }

    @Test fun sliderResetUsesCallerDefaultAndSurvivesAnInterruptedFade() {
        val value = mutableStateOf(2)
        rule.setContent {
            CouiOpen17Theme(dark = false) {
                CouiOpen17ResetRow(
                    "Corner", "Restore setting", { value.value = 1 },
                    isDefault = value.value == 1, value = value.value.toString(),
                ) {
                    CouiOpen17SectionSlider(value.value, { value.value = it })
                }
            }
        }
        val default = rule.activity.getString(R.string.coui_open_17_default)
        val restore = rule.activity.getString(R.string.coui_open_17_restore)
        val initial = reset.assertHasClickAction().fetchSemanticsNode().boundsInRoot
        rule.mainClock.autoAdvance = false
        reset.performClick()
        rule.mainClock.advanceTimeBy(64)
        reset.assertIsNotEnabled().assert(noClick).assertTextEquals(default)
        rule.onNodeWithText("1").assertIsDisplayed()
        rule.runOnIdle { value.value = 0 }
        rule.mainClock.advanceTimeBy(48)
        reset.assertIsEnabled().assertHasClickAction().assertTextEquals(restore)
        rule.mainClock.advanceTimeBy(160)
        assertEquals(initial, reset.fetchSemanticsNode().boundsInRoot)
        rule.onNodeWithText(default).assertDoesNotExist()
    }
}
