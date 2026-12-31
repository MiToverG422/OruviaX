package com.mi.couiopen17

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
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
class SliderMaterialTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun touchFlagControlsBothTextureAndLightAndRestoresTheHeldFinger() {
        val effects = mutableStateOf(CouiOpen17Effects())
        var calls = 0
        rule.setContent {
            CouiOpen17Theme(
                dark = true, options = CouiOpen17Options(overrideColor = Color(0xFF405080)),
                effects = effects.value,
            ) {
                Box(Modifier.fillMaxSize().background(Color.DarkGray), contentAlignment = Alignment.Center) {
                    CouiOpen17SettingsSlider(.5f, { calls++ }, Modifier.fillMaxWidth().testTag("materialSlider"))
                }
            }
        }
        val track = rule.onNodeWithTag("materialSlider")
        fun sample(fraction: Float): Float {
            val frame = track.captureToImage().toPixelMap()
            return frame[(frame.width * fraction).toInt(), frame.height / 2].red
        }
        val idle = sample(.36f)
        track.performTouchInput { down(center) }
        try {
            rule.waitUntil(3000) { sample(.36f) > idle + .035f }
            val textured = sample(.5f)
            rule.runOnIdle { effects.value = CouiOpen17Effects(spotlight = false) }
            assertTrue("The white cover replaces the texture", sample(.5f) > textured + .01f)
            assertEquals(idle, sample(.36f), .015f)
            rule.runOnIdle { effects.value = CouiOpen17Effects(backgroundBlur = false, spotlight = true) }
            rule.waitUntil(3000) { sample(.36f) > idle + .035f }
            assertEquals(textured, sample(.5f), .03f)
        } finally {
            track.performTouchInput { cancel() }
        }
        rule.waitUntil(3000) { kotlin.math.abs(sample(.36f) - idle) < .015f }
        rule.runOnIdle { effects.value = CouiOpen17Effects(spotlight = false) }
        rule.runOnIdle { effects.value = CouiOpen17Effects() }
        assertEquals(idle, sample(.36f), .015f)
        assertEquals(0, calls)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun switchOutlineIsVisibleOnlyOnFocusAndClearsOnDisable() {
        val enabled = mutableStateOf(true)
        lateinit var input: InputModeManager
        rule.setContent {
            input = LocalInputModeManager.current
            CouiOpen17Theme(dark = true, options = CouiOpen17Options(accent = CouiOpen17AccentPreset.Blue)) {
                Box(Modifier.fillMaxSize().background(Color.Black).testTag("page"), contentAlignment = Alignment.Center) {
                    CouiOpen17Switch(false, {}, Modifier.testTag("switch"), enabled.value)
                }
            }
        }
        val control = rule.onNodeWithTag("switch")
        val page = rule.onNodeWithTag("page")
        val inset = with(rule.density) { 13.dp.roundToPx() }
        fun above(): Color {
            val frame = page.captureToImage().toPixelMap()
            return frame[frame.width / 2, frame.height / 2 - inset]
        }
        assertEquals(0f, above().blue, .02f)
        // Switch Compose to keyboard mode first. Tab traversal itself depends on the
        // activity's initial focus, so target the control explicitly for this color probe.
        rule.runOnIdle { check(input.requestInputMode(InputMode.Keyboard)) }
        control.requestFocus().assertIsFocused()
        assertEquals(.4f, above().blue, .04f)
        rule.runOnIdle { enabled.value = false }
        assertEquals(0f, above().blue, .02f)
    }
}
