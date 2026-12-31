package com.mi.couiopen17

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.res.vectorResource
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
class BottomBarPressTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val bar get() = rule.onNodeWithTag("standardBottomBarSurface")
    private val first get() = rule.onNodeWithContentDescription("A")
    private val second get() = rule.onNodeWithContentDescription("B")
    private val events = mutableListOf<Int>()
    private val effects = mutableStateOf(CouiOpen17Effects())

    private fun show(blur: Boolean = true) {
        effects.value = CouiOpen17Effects(backgroundBlur = blur, outline = false)
        rule.setContent {
            CouiOpen17Theme(dark = true, effects = effects.value,
                options = CouiOpen17Options(overrideColor = Color.Blue)) {
                Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                    val icon = ImageVector.vectorResource(R.drawable.coui_open_17_folder)
                    CouiOpen17BottomNavigationBar(
                        items = listOf(CouiOpen17BottomBarItem("A", icon), CouiOpen17BottomBarItem("B", icon)),
                        selectedIndex = 0,
                        onItemSelected = { events.add(it) },
                    )
                }
            }
        }
        first.assertIsSelected()
    }

    @Test fun cancelOutsideAndMultiTouchDiscardSlidePreviewAndNormalUpCommitsOnce() {
        show()
        bar.performTouchInput {
            down(Offset(width * .27f, centerY))
            moveTo(Offset(width * .73f, centerY))
        }
        second.assertIsSelected()
        bar.performTouchInput { cancel() }
        first.assertIsSelected()
        bar.performTouchInput {
            down(Offset(width * .27f, centerY))
            moveTo(Offset(width * .73f, centerY))
            moveTo(Offset(width * .73f, -height.toFloat()))
            up()
        }
        first.assertIsSelected()
        bar.performTouchInput {
            down(0, Offset(width * .27f, centerY))
            moveTo(0, Offset(width * .73f, centerY))
            down(1, Offset(width * .27f, centerY))
            up(1)
            up(0)
        }
        first.assertIsSelected()
        bar.performTouchInput { click(Offset(width * .27f, centerY)) }
        rule.runOnIdle { assertTrue(events.isEmpty()) }
        bar.performTouchInput {
            down(Offset(width * .27f, centerY))
            moveTo(Offset(width * .73f, centerY))
            up()
        }
        rule.runOnIdle { assertEquals(listOf(1), events) }
    }

    @Test fun releasingBetweenTabsCommitsOnlyTheLastValidSlideOnce() {
        show()
        bar.performTouchInput { click(center) }
        rule.runOnIdle { assertTrue(events.isEmpty()) }
        bar.performTouchInput {
            down(Offset(width * .27f, centerY))
            moveTo(Offset(width * .73f, centerY))
            moveTo(center)
            up()
        }
        rule.runOnIdle { assertEquals(listOf(1), events) }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun hoverExtendsPastChildWithoutExtendingItsClickTarget() {
        show(blur = false)
        val original = bar.captureToImage().toPixelMap()
        val y = original.height / 2
        val x = with(rule.density) { 9.dp.roundToPx() } // mask starts at 4 dp, hit box at 12 dp
        first.performMouseInput { enter(center) }
        try {
            val held = bar.captureToImage().toPixelMap()
            assertTrue("Hover mask extends outside child", held[x, y].red > original[x, y].red + .06f)
            val other = held.width - x - 1
            assertEquals(original[other, y].red, held[other, y].red, .01f)
        } finally {
            first.performMouseInput { exit() }
        }
        assertEquals(original[x, y].red, bar.captureToImage().toPixelMap()[x, y].red, .01f)
        bar.performTouchInput { click(Offset(width - x.toFloat(), centerY)) }
        rule.runOnIdle { assertTrue(events.isEmpty()) }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun focusUsesThemeAndLosingFocusCancelsPendingKeyboardActivation() {
        show(blur = false)
        val original = bar.captureToImage().toPixelMap()
        val y = original.height / 2
        val x = with(rule.density) { 9.dp.roundToPx() }
        bar.performKeyInput { pressKey(Key.Tab) }
        first.assertIsFocused()
        val held = bar.captureToImage().toPixelMap()
        assertTrue("Blue focus mask extends outside the tab", held[x, y].blue > original[x, y].blue + .08f)
        first.performKeyInput { pressKey(Key.DirectionRight) }
        second.assertIsFocused()
        second.performKeyInput {
            keyDown(Key.Enter)
            pressKey(Key.DirectionLeft)
            keyUp(Key.Enter)
        }
        first.assertIsFocused()
        rule.runOnIdle { assertTrue(events.isEmpty()) }
        first.performKeyInput { pressKey(Key.DirectionRight) }
        second.performKeyInput { pressKey(Key.Enter) }
        rule.runOnIdle { assertEquals(listOf(1), events) }
    }

    @Test fun touchLightSurvivesMaterialRebindAndExtinguishesAfterCancel() {
        show()
        fun sample(): Float {
            val pixels = bar.captureToImage().toPixelMap()
            // Between the two labels, clear of glyphs and of the glass contour.
            return pixels[pixels.width / 2, pixels.height / 2].red
        }
        val rest = sample()
        bar.performTouchInput { down(center) }
        try {
            rule.waitUntil(3000) { sample() > rest + .025f }
            rule.runOnIdle { effects.value = CouiOpen17Effects(backgroundBlur = false, outline = false) }
            rule.waitForIdle()
            rule.runOnIdle { effects.value = CouiOpen17Effects(backgroundBlur = true, outline = false) }
            rule.waitUntil(3000) { sample() > rest + .025f }
        } finally {
            bar.performTouchInput { cancel() }
        }
        rule.waitUntil(3000) { kotlin.math.abs(sample() - rest) < .015f }
        rule.runOnIdle { assertTrue(events.isEmpty()) }
    }
}
