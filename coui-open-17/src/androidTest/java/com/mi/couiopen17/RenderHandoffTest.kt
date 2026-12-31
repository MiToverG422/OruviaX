package com.mi.couiopen17

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RenderHandoffTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    /** Simulate a successful preflight followed by a live window rejecting its material. */
    @Test fun menuKeepsHeldLightThroughFailedNativeBind() {
        val session = CouiOpen17RenderSession()
        var dismissed = 0
        rule.setContent {
            CouiOpen17Theme(dark = true, effects = CouiOpen17Effects(outline = false)) {
                CompositionLocalProvider(LocalCouiOpen17Render provides session) {
                    Box(Modifier.fillMaxSize().background(Color.Black)) {
                        CouiOpen17Popup(show = true, onDismissRequest = { dismissed++ }) {
                            Box(Modifier.height(160.dp).testTag("light").fillMaxSize())
                            // On a device with real OPlus support, explicitly trigger the same failure.
                            if (session.native) SideEffect {
                                session.fail(RenderCapability.POPUP, "test window rejected")
                            }
                        }
                    }
                }
            }
        }
        val panel = rule.onNodeWithTag("light")
        fun red(): Float {
            val pixels = panel.captureToImage().toPixelMap()
            return pixels[pixels.width / 2, pixels.height / 2].red
        }
        val resting = red()
        panel.performTouchInput { down(center) }
        try {
            rule.waitUntil(timeoutMillis = 3000) { red() > resting + .05f }
            rule.runOnIdle { session.select(RenderDecision(true, "simulated preflight")) }
            rule.waitUntil(timeoutMillis = 3000) { !session.native }
            panel.assertIsDisplayed()
            assertTrue("press light lost during fallback", red() > resting + .05f)
            assertEquals(0, dismissed)
        } finally {
            panel.performTouchInput { cancel() }
        }
        rule.waitUntil(timeoutMillis = 3000) { red() < resting + .01f }
        assertEquals(0, dismissed)
    }
}
