package com.mi.couiopen17

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FloatingActionsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val events = mutableListOf<Int>()
    private val background = mutableStateOf(Color.Red)
    private val blur = mutableStateOf(true)
    private val bar get() = rule.onNodeWithTag("actions", useUnmergedTree = true)

    private fun mount() {
        rule.setContent {
            CouiOpen17Theme(dark = true, effects = CouiOpen17Effects(backgroundBlur = blur.value,
                outline = false), options = CouiOpen17Options(overrideColor = Color.Blue)) {
                CouiOpen17PreviewHost(Modifier.size(210.dp, 240.dp)) {
                    CouiOpen17FloatingActions(true, 0.dp, Modifier.testTag("actions"), content = {
                        Box(Modifier.fillMaxSize().background(background.value))
                    }) {
                        CouiOpen17FloatingAction("Deselect all  12", enabled = true) { events += 0 }
                        CouiOpen17FloatingAction("Create folder", enabled = true) { events += 1 }
                        CouiOpen17FloatingAction("Done", enabled = true, primary = true) { events += 2 }
                    }
                }
            }
        }
        bar.assertIsDisplayed()
    }

    @Test fun horizontalDragCancelsPressAndExposesDone() {
        mount()
        bar.performTouchInput { swipeLeft() }
        rule.runOnIdle { assertTrue(events.isEmpty()) }
        rule.onNodeWithText("Done").performScrollTo().assertIsDisplayed().performTouchInput { click() }
        rule.runOnIdle { assertEquals(listOf(2), events) }
    }

    @Test fun builtinGlassFollowsTheWorkspaceAndHonoursTheBlurSwitch() {
        mount()
        fun sample(): Color {
            val pixels = bar.captureToImage().toPixelMap()
            return pixels[pixels.width / 2, pixels.height / 5]
        }
        val red = sample()
        rule.runOnIdle { background.value = Color.Blue }
        val blue = sample()
        assertTrue("red=$red blue=$blue", red.red > red.blue && blue.blue > blue.red)
        rule.runOnIdle { blur.value = false }
        val plain = sample()
        rule.runOnIdle { background.value = Color.Red }
        assertEquals(plain, sample())
    }
}
