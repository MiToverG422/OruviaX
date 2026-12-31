package com.mi.oruviax

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.couiopen17.CouiOpen17LoadingSwitchPreference
import com.mi.couiopen17.CouiOpen17SwitchPreference
import com.mi.couiopen17.CouiOpen17Theme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SwitchInteractionTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val checked = mutableStateOf(false)
    private val enabled = mutableStateOf(true)
    private val pending = mutableStateOf<Boolean?>(null)
    private val changes = mutableListOf<Boolean>()
    private var requests = 0

    private fun show() {
        rule.runOnUiThread {
            rule.activity.setContent {
                CouiOpen17Theme(dark = true) {
                    Column(Modifier.fillMaxSize().systemBarsPadding()) {
                        CouiOpen17SwitchPreference("普通开关", checked.value, enabled = enabled.value) {
                            changes.add(it)
                            checked.value = it
                        }
                        CouiOpen17LoadingSwitchPreference("加载开关", checked.value, loading = pending.value != null) {
                            requests++
                            pending.value = it
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    @Test fun loadingRejectsRepeatTapsAndLeavesCompletionToTheOwner() {
        show()
        val row = rule.onNodeWithText("加载开关")
        row.assertIsOff().performClick().assertIsNotEnabled().assertIsOff()
        row.performTouchInput { click() }
        rule.runOnIdle {
            assertEquals(1, requests)
            assertEquals(true, pending.value)
            pending.value = null // failed request
        }
        row.assertIsEnabled().assertIsOff().performClick()
        rule.runOnIdle {
            assertEquals(2, requests)
            checked.value = checkNotNull(pending.value)
            pending.value = null
        }
        row.assertIsEnabled().assertIsOn()
        rule.onNodeWithText("普通开关").performClick().assertIsOff()
        rule.runOnIdle { assertEquals(listOf(false), changes) }
    }

    private fun releasePastHalf() {
        rule.mainClock.autoAdvance = false
        val row = rule.onNodeWithText("普通开关")
        val inset = with(rule.density) { 46.dp.toPx() }
        val distance = with(rule.density) { 16.dp.toPx() }
        row.performTouchInput {
            val start = Offset(width - inset, center.y)
            down(start)
            moveTo(start + Offset(distance, 0f), 100L)
        }
        // Give the follow spring time to cross the midpoint, leaving 4dp of travel.
        rule.mainClock.advanceTimeBy(320)
        row.performTouchInput { up() }
        rule.mainClock.advanceTimeBy(32)
        rule.runOnIdle { assertEquals(emptyList<Boolean>(), changes) }
    }

    @Test fun dragCommitsExactlyOnceAfterSettling() {
        show()
        releasePastHalf()
        rule.mainClock.autoAdvance = true
        rule.onNodeWithText("普通开关").assertIsOn()
        rule.runOnIdle { assertEquals(listOf(true), changes) }
    }

    @Test fun disablingDuringAttachDiscardsThePendingChange() {
        show()
        releasePastHalf()
        rule.runOnIdle { enabled.value = false }
        rule.mainClock.autoAdvance = true
        rule.onNodeWithText("普通开关").assertIsNotEnabled().assertIsOff()
        rule.runOnIdle { assertEquals(emptyList<Boolean>(), changes) }
    }
}
