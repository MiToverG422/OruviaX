package com.mi.couiopen17

import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class DialogMaterialPressTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun bothStandaloneButtonsSampleTheSeparateBackgroundAndBlurItsSeam() {
        rule.setContent {
            CouiOpen17Theme(
                dark = true, options = CouiOpen17Options(overrideColor = Color(0xFF507060)),
                effects = CouiOpen17Effects(outline = false),
            ) {
                CompositionLocalProvider(LocalCouiOpen17Render provides BuiltinPreviewSession) {
                    CouiOpen17ButtonBackdrop(
                        modifier = Modifier.fillMaxSize(),
                        background = {
                            Canvas(Modifier.fillMaxSize()) {
                                drawRect(Color.Black)
                                drawRect(Color.White, Offset(size.width / 2f, 0f), Size(size.width / 2f, size.height))
                            }
                        },
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(Modifier.width(216.dp)) {
                                CouiOpen17Button("", true, {}, Modifier.testTag("primary"))
                                CouiOpen17Button("", false, {}, Modifier.testTag("secondary"))
                            }
                        }
                    }
                }
            }
        }
        for (tag in listOf("primary", "secondary")) {
            val button = rule.onNodeWithTag(tag)
            rule.waitUntil(3000) {
                val map = button.captureToImage().toPixelMap()
                fun sample(x: Int) = map[x, map.height / 2].red
                val left = sample(map.width / 4)
                val right = sample(map.width * 3 / 4)
                val seam = sample(map.width / 2)
                // A flat accent has no contrast. A translucent fill alone leaves a sharp seam.
                right - left > .05f && (seam - left) / (right - left) in 0.15f..0.85f
            }
        }
    }

    @Test fun secondaryButtonLightReachesTheLabelOnAWhitePanel() {
        rule.setContent {
            CouiOpen17Theme(dark = false, effects = CouiOpen17Effects(outline = false)) {
                CompositionLocalProvider(LocalCouiOpen17DialogContent provides true) {
                    Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) {
                        CouiOpen17Button("HH", false, {}, Modifier.width(216.dp))
                    }
                }
            }
        }
        val node = rule.onNodeWithText("HH")
        fun darkestInk(): Float {
            val image = node.captureToImage().toPixelMap()
            val xs = image.width / 4 until 3 * image.width / 4
            val ys = image.height / 4 until 3 * image.height / 4
            return ys.minOf { y -> xs.minOf { x -> image[x, y].red } }
        }
        val idle = darkestInk()
        assertTrue(idle < .2f)
        node.performTouchInput { down(center) }
        try {
            // OVERLAY cannot brighten the pure white background behind a later label.
            rule.waitUntil(3000) { darkestInk() > idle + .025f }
        } finally {
            node.performTouchInput { cancel() }
        }
        rule.waitUntil(3000) { abs(darkestInk() - idle) < .02f }
    }

    @Test fun bothButtonsKeepTouchLightAcrossOutlineChangesAndCancelWithoutClick() {
        val effects = mutableStateOf(CouiOpen17Effects(outline = false))
        var clicks = 0
        rule.setContent {
            CouiOpen17Theme(dark = true, options = CouiOpen17Options(overrideColor = Color(0xFF507060)),
                effects = effects.value) {
                CompositionLocalProvider(LocalCouiOpen17DialogContent provides true) {
                    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                        Column(Modifier.width(240.dp)) {
                            CouiOpen17Button("A", primary = true, onClick = { clicks++ })
                            CouiOpen17Button("B", primary = false, onClick = { clicks++ })
                        }
                    }
                }
            }
        }
        for (label in listOf("A", "B")) {
            val button = rule.onNodeWithText(label)
            fun red(): Float {
                val pixels = button.captureToImage().toPixelMap()
                return pixels[pixels.width / 4, pixels.height / 2].red
            }
            val rest = red()
            // The secondary uses 0x33FFFFFF on the dialog panel, not opaque grey.
            if (label == "B") assertEquals(.20f, rest, .015f)
            button.performTouchInput { down(Offset(width / 4f, centerY)) }
            try {
                rule.waitUntil(3000) { red() > rest + .035f }
                rule.runOnIdle { effects.value = CouiOpen17Effects(outline = true) }
                rule.waitUntil(3000) { red() > rest + .035f }
                rule.runOnIdle { effects.value = CouiOpen17Effects(outline = false) }
                rule.waitUntil(3000) { red() > rest + .035f }
                rule.runOnIdle { effects.value = CouiOpen17Effects(outline = false, spotlight = false) }
                rule.waitUntil(3000) { abs(red() - rest) < .015f }
                rule.runOnIdle { effects.value = CouiOpen17Effects(outline = false, spotlight = true) }
                rule.waitUntil(3000) { red() > rest + .035f }
            } finally {
                button.performTouchInput { cancel() }
            }
            rule.waitUntil(3000) { abs(red() - rest) < .015f }
            rule.runOnIdle { assertEquals(0, clicks) }
        }
    }

    @Test fun unblurredPanelUsesThePlainMaskAboveTheFillEvenWhenTouchLightIsRequested() {
        val dark = mutableStateOf(true)
        rule.setContent {
            CouiOpen17Theme(dark = false, options = CouiOpen17Options(overrideColor = Color(0xFF507060)),
                effects = CouiOpen17Effects(backgroundBlur = false, spotlight = true)) {
                // Deliberately keep the light palette while changing the explicit COUI night attribute.
                CompositionLocalProvider(LocalCouiOpen17DialogContent provides true, LocalCouiOpen17Dark provides dark.value) {
                    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                        CouiOpen17Button("Primary", primary = true, onClick = {}, modifier = Modifier.width(240.dp))
                    }
                }
            }
        }
        val button = rule.onNodeWithText("Primary")
        fun red(): Float {
            val pixels = button.captureToImage().toPixelMap()
            return pixels[pixels.width / 5, pixels.height / 2].red
        }
        val rest = red()
        button.performTouchInput { down(Offset(width / 5f, centerY)) }
        try {
            rule.waitUntil(3000) { abs(red() - (rest + (1f - rest) * .2f)) < .015f }
            rule.runOnIdle { dark.value = false }
            rule.waitUntil(3000) { abs(red() - rest * (1f - 31f / 255)) < .015f }
        } finally {
            button.performTouchInput { cancel() }
        }
        rule.waitUntil(3000) { abs(red() - rest) < .015f }
    }
}
