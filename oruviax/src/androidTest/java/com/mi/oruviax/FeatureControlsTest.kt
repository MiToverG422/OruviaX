package com.mi.oruviax

import androidx.activity.BackEventCompat
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FeatureControlsTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Before fun openSamples() {
        rule.openGallery()
        rule.onNode(hasText("COUI") or hasContentDescription("COUI")).performClick()
        rule.waitUntil(8000) { rule.onAllNodesWithTag("featureSearch").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun segmentOwnsHorizontalDragInsideSwipeableGallery() {
        val bar = rule.onNodeWithTag("featureFilter").scrollAboveBar(rule)
        bar.performTouchInput {
            swipe(Offset(width * .18f, centerY), Offset(width * .83f, centerY), 480)
        }
        rule.onNodeWithText("未注册").assertIsSelected()
        rule.onNodeWithTag("featureCheck").scrollAboveBar(rule)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Indeterminate))
            .performClick().assertIsOn().performClick().assertIsOff()
        rule.onNodeWithTag("featureFilter").assertExists()
    }

    @Test fun localSearchDoesNotEditOrClearThePreference() {
        val input = rule.onNodeWithTag("featureInput").scrollAboveBar(rule)
        input.performClick()
        input.performTextInput("AB")
        input.performImeAction()
        val search = rule.onNode(hasSetTextAction() and hasContentDescription("搜索功能"), useUnmergedTree = true)
        search.scrollAboveBar(rule).performClick()
        search.performTextInput("更新")
        rule.onNodeWithTag("mainFeature-Update").assertExists()
        rule.onNodeWithTag("mainFeature-Display").assertDoesNotExist()
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.feature_clear)).performClick()
        rule.onNodeWithTag("mainFeature-Display").assertExists()
        rule.onNodeWithText(rule.activity.getString(android.R.string.cancel)).performClick()
        input.assertTextContains("AB")
    }

    @Test fun pickerOnlyCommitsOnConfirmation() {
        val tile = rule.onNodeWithTag("feature-Color").scrollAboveBar(rule)
        fun opacity() = rule.onNodeWithContentDescription("不透明度")
        fun value() = opacity().fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        tile.performClick()
        val initial = value()
        fun change() {
            opacity().performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(.45f)) }
            assertTrue("draft=${value()}", kotlin.math.abs(value() - .45f) < .01f)
        }
        change()
        rule.onNodeWithText("取消").performClick()
        tile.performClick()
        assertTrue("reset=${value()}", kotlin.math.abs(value() - initial) < .01f)
        change()
        rule.onNodeWithText("确定").performClick()
        tile.performClick()
        assertTrue("reopened=${value()}", kotlin.math.abs(value() - .45f) < .01f)
        rule.onNodeWithText("取消").performClick()
    }

    @Test fun settingsOpenedFromAnIconReturnToTheOriginalTileAfterNestedNavigation() {
        val tile = rule.onNodeWithTag("mainFeature-AppSettings").scrollAboveBar(rule)
        tile.performClick()
        val display = rule.onNode(hasText("显示与主题") and hasClickAction())
        display.performScrollTo().performClick()
        rule.onNodeWithText("界面样式").assertIsDisplayed()
        val dispatcher = rule.activity.onBackPressedDispatcher
        rule.runOnIdle { dispatcher.onBackPressed() }
        display.assertIsDisplayed()
        rule.onNodeWithText("界面样式").assertDoesNotExist()
        rule.onNodeWithContentDescription("返回").performClick()
        tile.assertIsDisplayed()
        rule.onNodeWithText("常规").assertDoesNotExist()
    }

    @Test fun pickerDoesNotTransferADragToTheSecondFinger() {
        rule.onNodeWithTag("feature-Color").scrollAboveBar(rule).performClick()
        val opacity = rule.onNodeWithContentDescription("不透明度")
        opacity.performTouchInput {
            down(0, Offset(width * .25f, centerY))
            moveTo(0, Offset(width * .35f, centerY))
            down(1, Offset(width * .85f, centerY))
            up(0)
            moveTo(1, Offset(width * .9f, centerY))
            up(1)
        }
        val value = opacity.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        assertTrue("second finger stole the slider: $value", value in 0.25f..0.4f)
        rule.onNodeWithText("取消").performClick()
    }

    @Test fun iconHandlesPredictiveCancellationAndReturnsToItsSource() {
        val tile = rule.onNodeWithTag("mainFeature-Display").scrollAboveBar(rule)
        val before = tile.fetchSemanticsNode().boundsInRoot
        tile.performClick()
        val destination = rule.onNodeWithText("界面样式").assertIsDisplayed()
        val start = destination.fetchSemanticsNode().boundsInRoot
        val dispatcher = rule.activity.onBackPressedDispatcher
        fun startGesture(edge: Int) {
            rule.runOnIdle { dispatcher.dispatchOnBackStarted(BackEventCompat(10f, 800f, 0f, edge)) }
            rule.runOnIdle { dispatcher.dispatchOnBackProgressed(BackEventCompat(330f, 910f, .42f, edge)) }
        }
        startGesture(BackEventCompat.EDGE_LEFT)
        val during = destination.fetchSemanticsNode().boundsInRoot
        assertTrue("before=$start during=$during", during.width < start.width && during.left > start.left)
        rule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        destination.assertIsDisplayed()
        assertTrue((destination.fetchSemanticsNode().boundsInRoot.center - start.center).getDistance() < 2f)
        startGesture(BackEventCompat.EDGE_RIGHT)
        rule.runOnIdle { dispatcher.onBackPressed() }
        tile.assertIsDisplayed()
        assertTrue((tile.fetchSemanticsNode().boundsInRoot.center - before.center).getDistance() < 2f)
        destination.assertDoesNotExist()
    }
}
