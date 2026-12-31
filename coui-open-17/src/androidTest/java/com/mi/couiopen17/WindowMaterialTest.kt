package com.mi.couiopen17

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/** Shader readback against the independent compositor model. */
@RunWith(AndroidJUnit4::class)
class WindowMaterialTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val input = mutableStateOf(Color.Black)
    private val night = mutableStateOf(true)

    private fun show(contour: MaterialContour, hdr: Boolean = false) {
        rule.setContent {
            CouiOpen17BackdropRoot {
                Box(Modifier.fillMaxSize().background(input.value)) {
                    Popup(alignment = Alignment.Center, onDismissRequest = {}) {
                        CouiOpen17WindowBackdrop(
                            modifier = Modifier.size(152.dp).testTag("material"),
                            shape = RectangleShape, contour = contour, dark = night.value,
                            fallback = Color.Magenta, hdr = hdr,
                        )
                    }
                }
            }
        }
    }

    private fun match(source: Int, expected: Int, dark: Boolean) {
        rule.runOnIdle {
            input.value = Color(source or 0xff000000.toInt())
            night.value = dark
        }
        val node = rule.onNodeWithTag("material")
        var actual = 0
        try {
            rule.waitUntil(2400) {
                val sample = node.captureToImage().toPixelMap()
                actual = sample[sample.width / 2, sample.height / 2].toArgb()
                (0..16 step 8).all { abs(((actual shr it) and 255) - ((expected shr it) and 255)) <= 3 }
            }
        } catch (error: ComposeTimeoutException) {
            throw AssertionError("dark=$dark in=%06X expected=%06X actual=%08X".format(source, expected, actual), error)
        }
    }

    @Test fun menuUsesGlowMixThenOverlayInBothThemes() {
        show(MaterialContour.Menu)
        val inputs = intArrayOf(0, 0x1A1A1A, 0x669967, 0xFFFFFF, 0xF0F1F2, 0x808080, 0x0080FF, 0xEB3B2F)
        val dark = intArrayOf(0x0D0D0D, 0x131313, 0x1A381B, 0x484848, 0x444546, 0x2B2B2B, 0x002E75, 0x7A100B)
        val light = intArrayOf(0xCBCBCB, 0xD4D4D4, 0xD9EBD9, 0xF4F4F4, 0xF2F2F5, 0xE3E3E3, 0xA9E4FF, 0xFCD5D1)
        inputs.indices.forEach { match(inputs[it], dark[it], true) }
        inputs.indices.forEach { match(inputs[it], light[it], false) }
    }

    // Drive the same branch as a display reporting a ratio > 1. The test surface
    // remains SDR and verifies the recipe, not HDR output headroom.
    @Test fun menuWithHdrFlagUsesMixBeforeOverlayOrDodge() {
        show(MaterialContour.Menu, hdr = true)
        match(0x000000, 0x060606, true)
        match(0x669967, 0x273727, true)
        match(0xFFFFFF, 0x979797, true)
        match(0x000000, 0xC5C5C5, false)
        match(0x669967, 0xDFECDF, false)
        match(0xFFFFFF, 0xFFFFFF, false)
    }

    @Test fun regularPanelHasItsOwnMixAndDodge() {
        show(MaterialContour.Panel)
        match(0x000000, 0x222222, true)
        match(0x669967, 0x3B4D3B, true)
        match(0xFFFFFF, 0x919191, true)
        match(0x000000, 0xBDBDBD, false)
        match(0x669967, 0xD2DDD2, false)
        match(0xFFFFFF, 0xF2F2F2, false)
    }
}
