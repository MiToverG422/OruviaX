package com.mi.couiopen17

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class PopupUnderlayTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val margin = 12 // extra physical pixels for motion beyond the resting bounds

    @Composable
    private fun LightMenu(ready: AtomicBoolean, frame: PopupTransform, modifier: Modifier = Modifier) {
        CouiOpen17BackdropRoot {
            Box(Modifier.fillMaxSize().background(Color.White).then(modifier)) {
                Popup(alignment = Alignment.Center) {
                    val radius = with(LocalDensity.current) { 28.dp.toPx() }
                    val contour = remember(radius) { PopupContour(radius, null) }
                    val space = with(LocalDensity.current) { margin.toDp() }
                    Box(Modifier.testTag("lightSample").padding(space)) {
                        CouiOpen17PopupUnderlay(
                            Modifier.size(168.dp, 176.dp), contour, false, false, frame, 1f,
                        ) { ready.set(true) }
                    }
                }
            }
        }
    }

    @Test fun lightMenuKeepsAllFourInnerEdgesUniformWhileMoving() {
        val ready = AtomicBoolean()
        fun transform(scale: Float, dx: Float) =
            PopupTransform(TransformOrigin.Center, scale, 1f, 1f, Offset(dx, dx))
        var frame by mutableStateOf(transform(1f, 0f))
        rule.setContent { LightMenu(ready, frame) }
        rule.waitUntil(3000) { ready.get() }
        val menu = rule.onNodeWithTag("lightSample")
        // Exercise the entrance and sub-texel motion across an 8 px grid line.
        val frames = listOf(transform(.65f, 0f), transform(.941f, 0f)) +
            listOf(0f, 1f, 3f, 5f, 7f, 7.5f, 8.5f).map { transform(1f, it) }
        for (motion in frames) {
            rule.runOnIdle { frame = motion }
            val map = menu.captureToImage().toPixelMap()
            val midX = map.width / 2
            val midY = map.height / 2
            val center = map[midX, midY].green * 255
            assertEquals("SDR menu over white", 244f, center, 2f)
            val xInset = margin + (map.width - 2 * margin) * (1f - motion.scaleX) / 2
            val yInset = margin + (map.height - 2 * margin) * (1f - motion.scaleY) / 2
            val shift = motion.drag
            for (d in listOf(2, 8, 12, 20, 32, 48)) {
                val left = (shift.x + xInset).roundToInt() + d
                val right = (shift.x - xInset).roundToInt() + map.width - d - 1
                val top = (shift.y + yInset).roundToInt() + d
                val bottom = (shift.y - yInset).roundToInt() + map.height - d - 1
                val samples = listOf(map[left, midY], map[right, midY], map[midX, top], map[midX, bottom])
                    .map { (it.green * 255).roundToInt() }
                assertTrue(
                    "motion=$motion depth=$d center=$center edges=$samples",
                    samples.all { abs(it - center) <= 1 },
                )
            }
        }
    }

    @Test fun lightMenuSamplesLiveBackgroundOutsideItsMovingContour() {
        val ready = AtomicBoolean()
        var stripe by mutableStateOf(false)
        var shift by mutableFloatStateOf(0f)
        rule.setContent {
            val motion = PopupTransform(TransformOrigin.Center, 1f, 1f, 1f, Offset(shift, 0f))
            LightMenu(ready, motion, Modifier.drawBehind {
                // End the black area 4 physical pixels outside the resting
                // menu. It should influence only the left edge via the blur.
                val right = center.x - 84.dp.toPx() - 4f
                if (stripe) drawRect(Color.Black, size = Size(right, size.height))
            })
        }
        rule.waitUntil(3000) { ready.get() }
        val menu = rule.onNodeWithTag("lightSample")
        fun sample(): List<Int> {
            val map = menu.captureToImage().toPixelMap()
            return listOf(margin + 10, margin + 28, margin + 84, map.width - margin - 10)
                .map { (map[it, map.height / 2].green * 255).roundToInt() }
        }
        val white = sample()
        rule.runOnIdle { stripe = true }
        rule.waitUntil(3000) { sample().first() < white.first() - 5 }
        val gradient = sample()
        assertTrue("Expected falloff from outside: $gradient", gradient[0] < gradient[1] && gradient[1] < gradient[2])
        assertEquals(white.last(), gradient.last())
        // The mask moves, the background stays anchored to the host.
        for (dx in listOf(2.5f, 6.5f, -1.5f, 0f)) {
            rule.runOnIdle { shift = dx }
            val actual = sample()
            assertTrue(
                "shift=$dx expected=$gradient actual=$actual",
                actual.indices.all { abs(actual[it] - gradient[it]) <= 1 },
            )
        }
        rule.runOnIdle { stripe = false }
        rule.waitUntil(3000) { sample() == white }
    }

    @Test fun hiddenWindowPreparesItsBlurAndFadesWithoutSwitchingToASolid() {
        val ready = AtomicBoolean()
        var progress by mutableFloatStateOf(0f)
        var dark by mutableStateOf(false)
        rule.setContent {
            CouiOpen17BackdropRoot {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    Popup(alignment = Alignment.Center) {
                        val radius = with(LocalDensity.current) { 28.dp.toPx() }
                        val contour = remember(radius) { PopupContour(radius, null) }
                        // Opaque black behind the material gives a deterministic
                        // composite even if the test runner captures only this window.
                        Box(Modifier.size(168.dp, 136.dp).testTag("sample").background(Color.Black)) {
                            CouiOpen17PopupUnderlay(
                                Modifier.matchParentSize(), contour, dark, false,
                                PopupTransform(TransformOrigin.Center, progress, 1f, 1f, Offset.Zero),
                                progress,
                            ) { ready.set(true) }
                        }
                    }
                }
            }
        }
        rule.waitUntil(3000) { ready.get() }
        val menu = rule.onNodeWithTag("sample")
        fun center(): Float {
            val map = menu.captureToImage().toPixelMap()
            return map[map.width / 2, map.height / 2].green * 255
        }
        for (night in listOf(false, true)) {
            rule.runOnIdle { dark = night }
            assertEquals(0f, center(), 1f)
            val full = if (night) 13f else 203f
            for (alpha in listOf(.25f, .5f, .9f, .995f, 1f, .995f, .5f, 0f)) {
                rule.runOnIdle { progress = alpha }
                val actual = center()
                assertTrue("night=$night alpha=$alpha green=$actual", abs(actual - alpha * full) <= 3f)
            }
        }
    }
}
