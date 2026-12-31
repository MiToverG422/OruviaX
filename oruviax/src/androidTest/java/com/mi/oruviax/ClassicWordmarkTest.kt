package com.mi.oruviax

import android.window.SplashScreenView
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.core.view.allViews
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.ui.OruviaXWordmark
import com.mi.oruviax.ui.rememberClassicLogoFrame
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ClassicWordmarkTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun offerOnlyAnimatesOnEntryOrResumeAndStopsAfterThreeRounds() {
        val page = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        val available = mutableStateOf(false)
        val active = mutableStateOf(true)
        lateinit var frame: () -> Int
        rule.runOnUiThread {
            page.lifecycle.currentState = Lifecycle.State.RESUMED
            rule.activity.setContent {
                CompositionLocalProvider(LocalLifecycleOwner provides page) {
                    val clock = rememberClassicLogoFrame(active.value, available.value)
                    SideEffect { frame = clock }
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        try {
            fun advance(ms: Long) = rule.mainClock.advanceTimeBy(ms)
            rule.runOnUiThread { available.value = true }
            advance(416)
            assertEquals(-1, frame())
            rule.runOnUiThread { page.lifecycle.currentState = Lifecycle.State.STARTED }
            advance(64)
            rule.runOnUiThread { page.lifecycle.currentState = Lifecycle.State.RESUMED }
            advance(416)
            repeat(3) { round ->
                check(frame() in 8..14) { "Expected a moving letter in round $round, got frame ${frame()}" }
                advance(960)
                assertEquals(34, frame())
                advance(1904)
                assertEquals(34, frame())
                advance(768)
            }
            assertEquals(34, frame())
            rule.runOnUiThread { active.value = false }
            advance(64)
            assertEquals(-1, frame())
            rule.runOnUiThread { active.value = true }
            advance(416)
            check(frame() in 8..14)
            rule.runOnUiThread { available.value = false }
            advance(64)
            assertEquals(-1, frame())
        } finally {
            rule.mainClock.autoAdvance = true
            rule.runOnUiThread { page.lifecycle.currentState = Lifecycle.State.DESTROYED }
        }
    }

    @Test fun wordmarkKeepsOpenCountersAndDimsEachGlyphIndependently() {
        val frame = mutableIntStateOf(-1)
        rule.runOnUiThread {
            rule.activity.setContent {
                Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                    OruviaXWordmark(Color.White, Modifier.size(154.dp, 32.dp)) { frame.intValue }
                }
            }
        }
        rule.waitUntil(5000) {
            rule.runOnUiThread { rule.activity.window.decorView.allViews.none { it is SplashScreenView } }
        }
        val mark = rule.onNodeWithText("OruviaX").assertIsDisplayed()
        val centers = listOf(10 to 48, 108 to 65, 152 to 48, 227 to 55, 292 to 50, 316 to 62, 421 to 47)
        fun check(index: Int, vararg expected: Int) {
            rule.runOnIdle { frame.intValue = index }
            val pixels = mark.captureToImage().toPixelMap()
            fun sample(x: Int, y: Int) = pixels[x * pixels.width / 462, y * pixels.height / 96].red
            assertEquals("O counter", 0f, sample(47, 48), .025f)
            assertEquals("a counter", 0f, sample(343, 62), .025f)
            assertEquals("v opening", 0f, sample(244, 52), .025f)
            assertEquals("i dot", expected[4] / 255f, sample(292, 10), .035f)
            assertEquals("X upper arms", 0f, sample(421, 16), .025f)
            centers.forEachIndexed { i, (x, y) ->
                val ink = pixels[x * pixels.width / 462, y * pixels.height / 96]
                val alpha = expected[i] / 255f
                val base = if (i == centers.lastIndex) Color(0xFFF50514) else Color.White
                assertEquals("frame $index, glyph $i red", base.red * alpha, ink.red, .035f)
                assertEquals("frame $index, glyph $i green", base.green * alpha, ink.green, .035f)
                assertEquals("frame $index, glyph $i blue", base.blue * alpha, ink.blue, .035f)
            }
        }
        check(-1, 255, 255, 255, 255, 255, 255, 255)
        check(11, 102, 116, 157, 199, 238, 255, 255)
        check(24, 255, 255, 238, 201, 157, 116, 102)
        check(34, 255, 255, 255, 255, 255, 255, 251)
    }
}
