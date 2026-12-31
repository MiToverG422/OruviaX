package com.mi.couiopen17

import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class SegmentInteractionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val track get() = rule.onNodeWithTag("segments")
    private val model = mutableIntStateOf(0)
    private val enabled = mutableStateOf(true)
    private val effects = mutableStateOf(CouiOpen17Effects())
    private val events = mutableListOf<Int>()

    private fun show(labels: List<String> = listOf("A", "B", "C"), rtl: Boolean = false) {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                CouiOpen17Theme(dark = true, effects = effects.value) {
                    Box(Modifier.fillMaxSize().background(Color.DarkGray), contentAlignment = Alignment.Center) {
                        CouiOpen17SegmentedControl(
                            labels, model.intValue, { events.add(it); model.intValue = it },
                            Modifier.testTag("segments"), enabled.value,
                        )
                    }
                }
            }
        }
        track.assertHeightIsEqualTo(48.dp)
    }

    @Test fun tapActiveIsSilentAndMovingFromInactiveWaitsForRelease() {
        show()
        track.performTouchInput {
            click(Offset(width / 6f, centerY))
            down(center)
            moveTo(Offset(width * 5 / 6f, centerY))
        }
        rule.runOnIdle { assertTrue(events.isEmpty()) }
        track.performTouchInput { up() }
        rule.runOnIdle { assertEquals(listOf(2), events) }
        rule.onNodeWithText("C").assertIsSelected()
        rule.runOnIdle { enabled.value = false }
        track.performTouchInput { click(center) }
        rule.runOnIdle { assertEquals(listOf(2), events) }
    }

    @Test fun liveDragCanLeaveReenterAndReturnInOneGesture() {
        show()
        track.performTouchInput {
            val start = Offset(width / 6f, centerY)
            down(start)
            moveTo(Offset(-25f, centerY), 24)
            moveTo(center, 32)
            moveTo(Offset(width + 25f, centerY), 32)
            moveTo(Offset(width * 5 / 6f, centerY), 32)
            moveTo(start, 48)
            up()
        }
        rule.runOnIdle { assertEquals(listOf(1, 2, 0), events) }
        rule.onNodeWithText("A").assertIsSelected()
    }

    @Test fun multiTouchCancelAndVerticalScrollDoNotCommitAnInactiveTap() {
        show()
        track.performTouchInput {
            down(center)
            down(1, Offset(width * 5 / 6f, centerY))
            up(1)
            up(0)
            down(center)
            moveTo(Offset(centerX, height * 2f))
            up()
            down(center)
            cancel()
        }
        rule.runOnIdle { assertTrue(events.isEmpty()) }
        track.performTouchInput { click(center) }
        rule.runOnIdle { assertEquals(listOf(1), events) }
    }

    @Test fun rtlLongLabelGetsMoreSpaceAndSelectionTracksModelUpdates() {
        val long = "Long localized status label with more text than the available space"
        show(listOf("A", long, "C"), rtl = true)
        val first = rule.onNodeWithText("A").assertIsSelected()
        val middle = rule.onNodeWithText(long).assertIsDisplayed()
        val firstBounds = first.fetchSemanticsNode().boundsInRoot
        val middleBounds = middle.fetchSemanticsNode().boundsInRoot
        assertTrue(firstBounds.center.x > middleBounds.center.x)
        assertTrue(firstBounds.width < middleBounds.width)
        middle.performTouchInput { click() }
        rule.runOnIdle { assertEquals(listOf(1), events); model.intValue = 2 }
        rule.onNodeWithText("C").assertIsSelected()
        first.performClick()
        rule.runOnIdle { assertEquals(listOf(1, 0), events) }
    }

    @Test fun spotlightFollowsHeldTapAndFadesAfterCancel() {
        show()
        fun sample(): Float {
            val pixels = track.captureToImage().toPixelMap()
            return pixels[(pixels.width * .60f).toInt(), pixels.height / 2].green
        }
        // The OPlus glass uses a different base paint from the flat track. Compare
        // a released control against its own material, including after a live change.
        val glassRest = sample()
        rule.runOnIdle { effects.value = CouiOpen17Effects(backgroundBlur = false, spotlight = true) }
        val flatRest = sample()
        rule.runOnIdle { effects.value = CouiOpen17Effects() }
        rule.waitUntil(3000) { abs(sample() - glassRest) < .015f }
        track.performTouchInput { down(Offset(width * .60f, centerY)) }
        try {
            rule.waitUntil(3000) { sample() > glassRest + .025f }
            rule.runOnIdle { effects.value = CouiOpen17Effects(spotlight = false) }
            rule.waitUntil(3000) { abs(sample() - glassRest) < .015f }
            rule.runOnIdle { effects.value = CouiOpen17Effects(backgroundBlur = false, spotlight = true) }
            rule.waitUntil(3000) { sample() > flatRest + .025f }
        } finally {
            track.performTouchInput { cancel() }
        }
        rule.waitUntil(3000) { abs(sample() - flatRest) < .015f }
        rule.runOnIdle { effects.value = CouiOpen17Effects() }
        rule.waitUntil(3000) { abs(sample() - glassRest) < .015f }
        rule.runOnIdle { assertTrue(events.isEmpty()) }
    }

    @Test fun twoDpShadowDoesNotUseCanvasDensityDpiOrDarkenTheIndicator() {
        val image = createBitmap(300, 120)
        try {
            val canvas = Canvas(image).apply { density = 480 }
            val indicator = SegmentIndicator(3f, dark = true, outline = false)
            indicator.draw(canvas, Rect(12f, 12f, 288f, 108f), 120f)
            fun alpha(y: Int) = image[150, y] ushr 24
            assertEquals(0, alpha(8))
            assertEquals(0x33, alpha(60))
            assertEquals(0x14, alpha(114))
        } finally {
            image.recycle()
        }
    }
}
