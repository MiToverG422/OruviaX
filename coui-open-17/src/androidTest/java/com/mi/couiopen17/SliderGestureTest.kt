package com.mi.couiopen17

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SliderGestureTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun horizontalReleaseCoastsButAHeldPositionCommitsWithoutDrifting() {
        val value = mutableStateOf(.25f)
        val commits = mutableStateOf(0)
        val changes = mutableListOf<Float>()
        rule.setContent {
            CouiOpen17Theme(dark = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    CouiOpen17SettingsSlider(
                        value.value, { value.value = it; changes.add(it) },
                        Modifier.fillMaxWidth().testTag("flingSlider"), steps = 99,
                        onValueChangeFinished = { commits.value++ },
                    )
                }
            }
        }
        val slider = rule.onNodeWithTag("flingSlider")
        fun drag(hold: Boolean) = slider.performTouchInput {
            down(Offset(width * .25f, centerY))
            for (step in 1..5) moveTo(Offset(width * (.25f + .05f * step), centerY), 16L)
            if (hold) advanceEventTime(180)
            up()
        }
        drag(false)
        rule.waitUntil(3000) { commits.value == 1 }
        rule.runOnIdle {
            assertTrue("no coast beyond the release point: $changes", value.value > .55f)
            assertTrue(changes.zipWithNext().all { (a, b) -> a < b })
        }
        drag(true)
        rule.runOnIdle {
            assertEquals(2, commits.value)
            assertEquals(.5f, value.value, .0001f)
        }
    }

    @Test fun rtlSelectionAndCancellation() {
        val changes = mutableListOf<Float>()
        var commits = 0
        rule.setContent {
            CouiOpen17Theme(dark = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CouiOpen17SettingsSlider(
                            value = 0f, valueRange = -20f..20f, steps = 3,
                            modifier = Modifier.fillMaxWidth().testTag("signedSlider"),
                            onValueChange = { changes.add(it) },
                            onValueChangeFinished = { commits++ },
                        )
                    }
                }
            }
        }
        val slider = rule.onNodeWithTag("signedSlider")
        slider.performTouchInput {
            down(center)
            moveTo(Offset(centerX, 1f))
            up()
        }
        slider.performTouchInput {
            down(center)
            cancel()
        }
        rule.runOnIdle {
            assertEquals(0, commits)
            assertEquals(emptyList<Float>(), changes)
        }
        slider.performTouchInput {
            down(center)
            moveTo(Offset(1f, centerY))
            up()
        }
        slider.performSemanticsAction(SemanticsActions.SetProgress) { check(it(-11f)) }
        rule.runOnIdle {
            assertEquals(listOf(20f, -10f), changes)
            assertEquals(2, commits)
        }
    }
}
