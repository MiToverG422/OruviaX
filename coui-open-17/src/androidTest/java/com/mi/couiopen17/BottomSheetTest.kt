package com.mi.couiopen17

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BottomSheetTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun cancelReboundsAndDragDismissesOnlyOnce() {
        val shown = mutableStateOf(true)
        var requests = 0
        var finished = 0
        rule.setContent {
            CouiOpen17Theme(dark = true) {
                CouiOpen17BottomSheet(
                    show = shown.value, onDismissRequest = { requests++; shown.value = false },
                    onDismissFinished = { finished++ }, titleForAccessibility = "面板",
                ) {
                    Box(Modifier.fillMaxWidth().height(260.dp).testTag("body"))
                }
            }
        }
        val body = rule.onNodeWithTag("body")
        val top = body.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        body.performTouchInput {
            down(Offset(centerX, height * .08f))
            moveTo(Offset(centerX, height * .85f))
            cancel()
        }
        assertEquals(top, body.fetchSemanticsNode().boundsInRoot.top, 1f)
        rule.runOnIdle { assertEquals(0, requests) }
        body.performTouchInput { swipeDown(startY = height * .08f, endY = height * .90f) }
        body.assertDoesNotExist()
        rule.runOnIdle {
            assertEquals(1, requests)
            assertEquals(1, finished)
        }
    }

    @Test fun scrollableChildConsumesBeforeSheetAndExitCanReverse() {
        val shown = mutableStateOf(true)
        var finished = 0
        var requests = 0
        rule.setContent {
            CouiOpen17Theme(dark = false) {
                CouiOpen17BottomSheet(
                    show = shown.value, onDismissRequest = { requests++; shown.value = false },
                    onDismissFinished = { finished++ },
                ) {
                    Column(Modifier.fillMaxWidth().height(260.dp).testTag("list")
                        .verticalScroll(rememberScrollState())) { Spacer(Modifier.height(1200.dp)) }
                }
            }
        }
        val list = rule.onNodeWithTag("list")
        list.assertIsDisplayed().performTouchInput { swipeUp() }
        rule.runOnIdle { assertEquals(0, requests) }
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnUiThread { shown.value = false }
            rule.mainClock.advanceTimeBy(48)
            rule.runOnUiThread { shown.value = true }
            rule.mainClock.advanceTimeBy(48)
        } finally {
            rule.mainClock.autoAdvance = true
        }
        list.assertIsDisplayed()
        rule.runOnIdle { assertEquals(0, finished) }
        rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
            .performSemanticsAction(SemanticsActions.Dismiss) { assertTrue(it()) }
        list.assertDoesNotExist()
        rule.runOnIdle {
            assertEquals(1, requests)
            assertEquals(1, finished)
        }
    }

    @Test fun listAtTopCanDismissAndDisabledDragStillAllowsBack() {
        val shown = mutableStateOf(true)
        val drag = mutableStateOf(true)
        var requests = 0
        rule.setContent {
            CouiOpen17Theme(dark = false) {
                CouiOpen17BottomSheet(
                    show = shown.value, onDismissRequest = { requests++; shown.value = false },
                    draggable = drag.value, dismissOnClickOutside = false,
                ) {
                    Column(Modifier.fillMaxWidth().height(260.dp).testTag("list")
                        .verticalScroll(rememberScrollState())) { Spacer(Modifier.height(1200.dp)) }
                }
            }
        }
        val list = rule.onNodeWithTag("list")
        list.assertIsDisplayed().performTouchInput { swipeDown() }
        list.assertDoesNotExist()
        rule.runOnIdle {
            assertEquals(1, requests)
            drag.value = false
            shown.value = true
        }
        list.assertIsDisplayed().performTouchInput { swipeDown() }
        list.assertIsDisplayed()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        list.assertDoesNotExist()
        rule.runOnIdle { assertEquals(2, requests) }
    }
}
