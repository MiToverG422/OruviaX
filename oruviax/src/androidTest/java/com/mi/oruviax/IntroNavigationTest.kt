package com.mi.oruviax

import androidx.activity.compose.setContent
import android.animation.ValueAnimator
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.couiopen17.CouiOpen17BottomBarAutoCollapse as Collapse
import com.mi.oruviax.ui.Appearance
import com.mi.oruviax.ui.BarMode
import com.mi.oruviax.ui.NavigationPreview
import com.mi.oruviax.ui.UiStyle
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IntroNavigationTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun automaticTourReversesAtTheEdgesAndStopsOffPage() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        assumeTrue(rule.activity.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled != true)
        val active = mutableStateOf(false)
        rule.runOnUiThread {
            rule.activity.setContent {
                NavigationPreview(Appearance(), true, Modifier.fillMaxWidth().height(184.dp), active.value)
            }
        }
        rule.waitForIdle()
        rule.waitUntil(5_000) { rule.runOnUiThread { rule.activity.hasWindowFocus() } }
        fun heading(id: Int) {
            val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
            rule.onNode(hasText(rule.activity.getString(id)) and tab.not()).assertIsDisplayed()
        }
        rule.mainClock.autoAdvance = false
        try {
            heading(R.string.tab_home)
            rule.runOnIdle { active.value = true }
            rule.mainClock.advanceTimeBy(2_600)
            heading(R.string.tab_features)
            rule.mainClock.advanceTimeBy(2_300)
            heading(R.string.tab_home)
            rule.mainClock.advanceTimeBy(2_300)
            heading(R.string.tab_about)
            rule.runOnIdle { active.value = false }
            rule.mainClock.advanceTimeBy(3_000)
            heading(R.string.tab_about)
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun automaticCollapseUsesRealSidesAndBottomAndResetsWhenSettingsChange() = verifyCollapse(Appearance())

    @Test fun oruviaCollapseWorksEvenWhenCouiIsHidden() =
        verifyCollapse(Appearance(style = UiStyle.ORUVIA, barMode = BarMode.Off))

    private fun verifyCollapse(initial: Appearance) {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        assumeTrue(rule.activity.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled != true)
        val sample = mutableStateOf(initial.copy(preferredCollapse = Collapse.Left))
        val active = mutableStateOf(false)
        rule.runOnUiThread {
            rule.activity.setContent {
                NavigationPreview(sample.value, false, Modifier.fillMaxWidth().height(184.dp)
                    .testTag("tourViewport"), active.value)
            }
        }
        rule.waitForIdle()
        rule.waitUntil(5_000) { rule.runOnUiThread { rule.activity.hasWindowFocus() } }
        val middle = rule.onNodeWithTag("tourViewport").fetchSemanticsNode().boundsInRoot.center.x
        val folder = rule.onNodeWithTag("bottomBarFolder", useUnmergedTree = true)
        val tabs = rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnIdle { active.value = true }
            rule.mainClock.advanceTimeBy(1_650)
            assertTrue(folder.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.center.x < middle)
            // Switch sides while folded. The previous surface must release the viewport first.
            rule.runOnIdle { sample.value = sample.value.copy(preferredCollapse = Collapse.Right) }
            rule.mainClock.advanceTimeBy(600)
            folder.assertDoesNotExist()
            rule.mainClock.advanceTimeBy(1_050)
            assertTrue(folder.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.center.x > middle)
            rule.mainClock.advanceTimeBy(1_250)
            folder.assertDoesNotExist()
            tabs.assertCountEquals(3)

            rule.runOnIdle { sample.value = Appearance(style = UiStyle.ORUVIA, preferredCollapse = Collapse.Bottom) }
            rule.mainClock.advanceTimeBy(1_650)
            tabs.assertCountEquals(0)
            rule.mainClock.advanceTimeBy(1_250)
            tabs.assertCountEquals(3)

            rule.runOnIdle { sample.value = Appearance(barMode = BarMode.Standard, preferredCollapse = Collapse.Bottom) }
            rule.mainClock.advanceTimeBy(1_650)
            tabs.assertCountEquals(0)
            rule.runOnIdle { active.value = false }
            rule.mainClock.advanceTimeBy(1_650)
            tabs.assertCountEquals(3)
            rule.runOnIdle {
                active.value = true
                sample.value = Appearance(barMode = BarMode.Off, preferredCollapse = Collapse.Right)
            }
            rule.mainClock.advanceTimeBy(1_650)
            folder.assertDoesNotExist()
            tabs.assertCountEquals(0)
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun realTapsSelectTabsInsideThePreviewOnly() {
        val options = listOf(Appearance(), Appearance(barMode = BarMode.Standard),
            Appearance(style = UiStyle.ORUVIA),
            Appearance(style = UiStyle.MD3E), Appearance(style = UiStyle.MD3E, materialFloating = true))
        val setting = mutableStateOf(options.first())
        rule.runOnUiThread {
            rule.activity.setContent {
                key(setting.value) {
                    NavigationPreview(setting.value, dark = true, Modifier.fillMaxWidth().height(184.dp))
                }
            }
        }
        val label = rule.activity.getString(R.string.tab_features)
        val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        for (sample in options) {
            rule.runOnIdle { setting.value = sample }
            val option = rule.onNode(tab and (hasText(label) or hasContentDescription(label)))
            option.assertIsDisplayed().performTouchInput { click() }
            rule.waitForIdle()
            // The pager's heading is separate from the tab's label.
            rule.onNode(hasText(label) and tab.not()).assertIsDisplayed()
        }
    }
}
