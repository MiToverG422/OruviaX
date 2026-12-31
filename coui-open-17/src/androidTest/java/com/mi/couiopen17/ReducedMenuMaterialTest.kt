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
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReducedMenuMaterialTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun heldLightFadesWithTheWholeMenuInBothThemes() {
        val dark = mutableStateOf(false)
        val opacity = mutableStateOf(1f)
        lateinit var material: CouiOpen17PopupMaterialView
        rule.setContent {
            val density = LocalDensity.current
            val shape = PopupContour(with(density) { 28.dp.toPx() }, null, MaterialContour.Menu)
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                AndroidView(
                    factory = {
                        CouiOpen17PopupMaterialView(it, false, false, true, BuiltinPreviewSession,
                            shape, density.density).also { view -> material = view }
                    },
                    update = {
                        it.updateTransition(opacity.value, 1f, 1f, shape, hdr = false, nativeGeneration = null,
                            darkTheme = dark.value, effects = CouiOpen17Effects(outline = false))
                    },
                    modifier = Modifier.size(168.dp, 96.dp).testTag("menuLight"),
                )
            }
        }
        val node = rule.onNodeWithTag("menuLight")
        fun centerRed(): Float {
            val map = node.captureToImage().toPixelMap()
            return map[map.width / 2, map.height / 2].red
        }
        for (night in listOf(false, true)) {
            rule.runOnIdle { dark.value = night }
            rule.runOnIdle { material.spotlightDown(material.width / 2f, material.height / 2f) }
            try {
                rule.waitUntil(3000) { centerRed() > if (night) .09f else .55f }
                val full = centerRed()
                rule.runOnIdle { opacity.value = .5f }
                rule.waitUntil(3000) { centerRed() in full * .42f..full * .60f }
                rule.runOnIdle { opacity.value = 0f }
                rule.waitUntil(3000) { centerRed() < .01f }
                rule.runOnIdle { opacity.value = 1f }
                rule.waitUntil(3000) { centerRed() > full * .9f }
                rule.runOnIdle {
                    material.releaseSpotlight()
                    material.releaseSpotlight()
                }
                rule.waitUntil(3000) { centerRed() < .01f }
            } finally {
                rule.runOnIdle { material.cancelSpotlight() }
            }
        }
    }

    @Test fun reducedRimFollowsTheNineteenDpClipAndRetainsTouchLight() {
        // Force the profile locally without changing the device animation setting.
        assertEquals(1.1f, MaterialContour.ReducedMenu.weight, 0f)
        val requested = mutableStateOf(CouiOpen17Effects())
        lateinit var material: CouiOpen17PopupMaterialView
        rule.setContent {
            val density = LocalDensity.current
            val shape = PopupContour(with(density) { 19.dp.toPx() }, null, MaterialContour.ReducedMenu)
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                Box(Modifier.size(168.dp, 176.dp).testTag("reducedMenu")) {
                    Box(Modifier.matchParentSize().background(Color.Blue, shape))
                    AndroidView(
                        factory = {
                            CouiOpen17PopupMaterialView(it, false, true, true, BuiltinPreviewSession,
                                shape, density.density).also { view -> material = view }
                        },
                        update = {
                            it.updateTransition(1f, 1f, 1f, shape, hdr = false, nativeGeneration = null,
                                darkTheme = false, effects = requested.value.forPopup())
                        },
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
        }
        val density = rule.density
        val menu = rule.onNodeWithTag("reducedMenu")
        val frame = menu.captureToImage().toPixelMap()
        // A 19 dp circular corner enters the diagonal at 5.56 dp. The old
        // 1.1-norm polygon entered at 8.88 dp and its rim swept across the interior.
        val outside = with(density) { 3.dp.roundToPx() }
        val inside = with(density) { 7.dp.roundToPx() }
        for (right in listOf(false, true)) for (bottom in listOf(false, true)) {
            fun diagonal(d: Int) = frame[
                if (right) frame.width - 1 - d else d,
                if (bottom) frame.height - 1 - d else d,
            ]
            assertTrue(diagonal(outside).blue < .05f)
            assertTrue(diagonal(inside).blue > .9f)
        }
        val x = with(density) { 19.dp.roundToPx() }
        val band = with(density) { 3.dp.roundToPx() }
        assertTrue("Rim should reach the top-left arc", (0 until band).maxOf { frame[x, it].red } > .10f)
        fun centerRed() = menu.captureToImage().toPixelMap()[frame.width / 2, frame.height / 2].red
        val idle = centerRed()
        rule.runOnIdle { material.spotlightDown(frame.width / 2f, frame.height / 2f) }
        try {
            rule.waitUntil(3000) { centerRed() > idle + .06f }
            rule.runOnIdle { requested.value = CouiOpen17Effects(backgroundBlur = false, spotlight = true) }
            rule.waitUntil(3000) { centerRed() < .01f }
            val flat = menu.captureToImage().toPixelMap()
            assertTrue("An opaque menu has no rim", (0 until band).maxOf { flat[x, it].red } < .01f)
            rule.runOnIdle { requested.value = CouiOpen17Effects(outline = false) }
            rule.waitUntil(3000) { centerRed() > idle + .06f }
            rule.runOnIdle { requested.value = CouiOpen17Effects(spotlight = false) }
            rule.waitUntil(3000) { kotlin.math.abs(centerRed() - idle) < .01f }
            val rimOnly = menu.captureToImage().toPixelMap()
            assertTrue((0 until band).maxOf { rimOnly[x, it].red } > .10f)
            rule.runOnIdle { requested.value = CouiOpen17Effects() }
            rule.waitUntil(3000) { centerRed() > idle + .06f }
        } finally {
            rule.runOnIdle { material.cancelSpotlight() }
        }
        rule.waitUntil(3000) { kotlin.math.abs(centerRed() - idle) < .01f }
    }
}
