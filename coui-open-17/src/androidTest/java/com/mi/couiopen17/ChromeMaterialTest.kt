package com.mi.couiopen17

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChromeMaterialTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun builtInRimReadsTheMaterialAndRemapsItOnResize() {
        val background = mutableStateOf(Color(0xFF202020))
        val width = mutableStateOf(140)
        rule.setContent {
            val floating = width.value > 140
            val dark = background.value.red < .5f
            val frame = remember(floating, dark) {
                ChromeFrameworkEdge(floating, 3.5f, chromeStroke(floating, dark, false, false))
            }
            val density = LocalDensity.current
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                Box(Modifier.size(with(density) { width.value.toDp() }, with(density) { 140.toDp() })
                    .testTag("rim")
                    .graphicsLayer { renderEffect = frame.effect(size.width, size.height) }
                    .background(background.value))
            }
        }
        val node = rule.onNodeWithTag("rim")
        fun pixels() = node.captureToImage().toPixelMap()
        // The measured line-only reference is 66/255 on this base. Include inner light
        // and allow a small colour conversion tolerance, but reject the old 151/255 rim.
        assertTrue(pixels()[70, 1].red in 0.22f..0.34f)
        rule.runOnIdle { background.value = Color(0xFFE9E9E9) }
        assertTrue(pixels()[70, 1].red > .98f)
        rule.runOnIdle { background.value = Color(0xFF264774) }
        for (w in listOf(280, 208, 280)) {
            rule.runOnIdle { width.value = w }
            val map = pixels()
            assertEquals(w, map.width)
            assertTrue(map[0, 0].blue < .02f)
            assertTrue(map[w - 1, 0].blue < .02f)
            assertTrue(map[w / 2, 1].blue > map[w / 2, 1].red)
        }
    }

    @Test fun unblurredPresetFiltersAtFullResolutionAndOuterLightSurvivesOutlineToggle() {
        val material = mutableStateOf(CouiOpen17ToolbarMaterial.Default)
        val outline = mutableStateOf(true)
        val caustic = mutableStateOf(true)
        rule.setContent {
            CouiOpen17Theme(dark = true, effects = CouiOpen17Effects(outline = outline.value, caustic = caustic.value)) {
                CompositionLocalProvider(LocalCouiOpen17Render provides BuiltinPreviewSession) {
                    val source = rememberLayerBackdrop { drawContent() }
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(96.dp).testTag("stage"), contentAlignment = Alignment.Center) {
                            Box(Modifier.matchParentSize().layerBackdrop(source).background(Color.Black)
                                .drawBehind {
                                    drawRect(Color.White, Offset(center.x - 2f, center.y - 10f), Size(4f, 20f))
                                })
                            CompositionLocalProvider(LocalBottomBarBackdrop provides source) {
                                ChromeGlassSurface(ChromeSurface.ToolbarButton, true,
                                    Modifier.size(40.dp), material.value)
                            }
                        }
                    }
                }
            }
        }
        val stage = rule.onNodeWithTag("stage")
        fun sample(): Pair<Float, Float> {
            val image = stage.captureToImage().toPixelMap()
            val x = image.width / 2
            val y = image.height / 2
            val stripe = image[x, y].red - image[x + 8, y].red
            val glow = image[x, y + with(rule.density) { 21.dp.roundToPx() }].red
            // 4.9 dp is the end of the field, not the center of a translated bright rim.
            assertTrue(image[x, y + with(rule.density) { 26.dp.roundToPx() }].red < .01f)
            return stripe to glow
        }
        rule.waitUntil(3000) { sample().first > .10f }
        val (sharp, glow) = sample()
        assertTrue("Both filters should reduce the original white stripe", sharp < .4f)
        assertTrue("Lower caustic is drawn outside the 40 dp circle", glow > .025f)
        rule.runOnIdle { outline.value = false }
        val (noEdge, noEdgeGlow) = sample()
        assertEquals(sharp, noEdge, .025f)
        assertEquals(glow, noEdgeGlow, .02f)
        rule.runOnIdle { caustic.value = false }
        rule.waitUntil(3000) { sample().second < .01f }
        assertEquals(sharp, sample().first, .025f)
        rule.runOnIdle { caustic.value = true }
        rule.waitUntil(3000) { sample().second > .025f }
        rule.runOnIdle { material.value = CouiOpen17ToolbarMaterial.Blurred }
        rule.waitUntil(3000) { sample().first < sharp * .6f }
    }

    @Test fun topButtonPreservesThePressMaskAndRestoresLightAtTheHeldContact() {
        val spotlight = mutableStateOf(true)
        var clicks = 0
        rule.setContent {
            CouiOpen17Theme(dark = true, effects = CouiOpen17Effects(outline = false, spotlight = spotlight.value)) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CouiOpen17TopBarButton(
                        onClick = { clicks++ },
                        modifier = Modifier.testTag("top"),
                        background = { Box(Modifier.matchParentSize().background(Color.Black)) },
                    ) {}
                }
            }
        }
        val button = rule.onNodeWithTag("top")
        fun sample(): Float {
            val map = button.captureToImage().toPixelMap()
            return map[map.width / 2, map.height / 2].red
        }
        button.performTouchInput { down(center) }
        try {
            rule.waitUntil(3000) { sample() > .23f }
            rule.runOnIdle { spotlight.value = false }
            rule.waitUntil(3000) { sample() in 0.15f..0.22f }
            rule.runOnIdle { spotlight.value = true }
            rule.waitUntil(3000) { sample() > .23f }
        } finally {
            button.performTouchInput { cancel() }
        }
        rule.waitUntil(3000) { sample() < .01f }
        rule.runOnIdle { assertEquals(0, clicks) }
    }
}
