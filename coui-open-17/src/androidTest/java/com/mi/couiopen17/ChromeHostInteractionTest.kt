package com.mi.couiopen17

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChromeHostInteractionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun dockedTabsKeepTheWholeCellClickableAndNeverCommitOnCancel() {
        val iconsOnly = mutableStateOf(false)
        val selection = mutableIntStateOf(0)
        val events = mutableListOf<Int>()
        rule.setContent {
            CouiOpen17Theme(dark = false) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val icon = ImageVector.vectorResource(R.drawable.coui_open_17_folder)
                    CouiOpen17BottomBar(
                        items = listOf(CouiOpen17BottomBarItem("Left", icon), CouiOpen17BottomBarItem("Right", icon)),
                        selectedIndex = selection.intValue,
                        onItemSelected = {
                            events.add(it)
                            selection.intValue = it
                        },
                        floating = false,
                        animateStartup = false,
                        hideLabels = iconsOnly.value,
                    )
                }
            }
        }
        val second = rule.onNodeWithText("Right")
        second.assertHeightIsEqualTo(56.dp).performTouchInput {
            down(center)
            cancel()
        }
        rule.onNodeWithText("Left").assertIsSelected()
        second.performTouchInput { click(center) }
        second.assertIsSelected()
        rule.runOnIdle { iconsOnly.value = true }
        rule.onNodeWithContentDescription("Right").assertIsSelected().assertHeightIsEqualTo(56.dp)
        rule.onNodeWithContentDescription("Left").performTouchInput { click(center) }
        rule.runOnIdle { assertEquals(listOf(1, 0), events) }
    }

    @Test fun reversingDialogExitKeepsTheSameWindowUntilACompletedDismissal() {
        val open = mutableStateOf(true)
        var finished = 0
        rule.setContent {
            CouiOpen17Theme(dark = true) {
                CouiOpen17DialogWindow(open.value, { open.value = false }, { finished++ }) {
                    Box(Modifier.fillMaxWidth().height(80.dp).testTag("panel"))
                }
            }
        }
        val panel = rule.onNodeWithTag("panel", useUnmergedTree = true)
        panel.assertIsDisplayed()
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnIdle { open.value = false }
            rule.mainClock.advanceTimeBy(64)
            panel.assertExists()
            rule.runOnIdle { open.value = true }
            rule.mainClock.advanceTimeBy(384)
        } finally {
            rule.mainClock.autoAdvance = true
        }
        panel.assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(0, finished)
            open.value = false
        }
        panel.assertDoesNotExist()
        rule.runOnIdle { assertEquals(1, finished) }
    }
}
