package com.mi.couiopen17

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PreferenceLayoutTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun iconsReserveNativeMarginsAndStayByTheFirstTwoLines() {
        val caption = mutableStateOf("账号")
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                CouiOpen17Theme(dark = true) {
                    CouiOpen17Item(
                        title = "用户", summary = caption.value, modifier = Modifier.testTag("row"),
                        leading = { Box(Modifier.size(32.dp).testTag("avatar")) },
                    )
                }
            }
        }
        fun bounds(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val row = bounds("row")
        val avatar = bounds("avatar")
        assertEquals(128f, row.height, 1f)
        assertEquals(row.center.y, avatar.center.y, 1f)
        rule.runOnIdle { caption.value = "账号\n第二行" }
        val expanded = bounds("row")
        val anchored = bounds("avatar")
        assertTrue(anchored.center.y < expanded.center.y)
        rule.runOnIdle { caption.value = "账号\n第二行\n第三行" }
        assertTrue(bounds("row").height > expanded.height)
        assertEquals(anchored.center.y, bounds("avatar").center.y, 1f)
        rule.runOnIdle { caption.value = "账号" }
        assertEquals(avatar.center.y, bounds("avatar").center.y, 1f)
    }

    @Test fun cardCapsAreInsideTheRowAndDividersDoNotMoveTheNextRow() {
        val scale = mutableStateOf(1.3125f)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(scale.value)) {
                CouiOpen17Theme(dark = false) {
                    Column {
                        CouiOpen17Group(null, listOf(
                            { CouiOpen17Item("A", Modifier.testTag("first"), onClick = {}) },
                            { CouiOpen17Item("B", Modifier.testTag("middle"), onClick = {}) },
                            { CouiOpen17Item("C", Modifier.testTag("last"), onClick = {}) },
                        ))
                        CouiOpen17Group(null, listOf({
                            CouiOpen17Item("D", Modifier.testTag("only"), onClick = {})
                        }))
                    }
                }
            }
        }
        fun bounds(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        for (density in listOf(1.3125f, 2.625f, 2.75f)) {
            rule.runOnIdle { scale.value = density }
            val row = with(Density(density)) { 48.dp.roundToPx().toFloat() }
            val end = (2 * density).toInt().toFloat()
            assertEquals(row + end, bounds("first").height, .1f)
            assertEquals(row, bounds("middle").height, .1f)
            assertEquals(row + end, bounds("last").height, .1f)
            assertEquals(row + end * 2, bounds("only").height, .1f)
            assertEquals(bounds("first").bottom, bounds("middle").top, .1f)
            assertEquals(bounds("middle").bottom, bounds("last").top, .1f)
        }
    }

    @Test fun largeRtlAssignmentWrapsToTwoLinesWithoutLosingItsEndArrow() {
        val value = "软件版本号".repeat(20)
        rule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f, 1.3f),
                LocalLayoutDirection provides LayoutDirection.Rtl,
            ) {
                CouiOpen17Theme(dark = true) {
                    // This case fixes density at 1. Giving it all 1216 physical pixels
                    // of a 560 dpi phone lets the text fit and never exercises ellipsis.
                    Box(Modifier.width(360.dp).testTag("rtlHost")) {
                        CouiOpen17Group(null, listOf({
                            CouiOpen17JumpItem("更新", value) {}
                        }))
                    }
                }
            }
        }
        val node = rule.onNodeWithText(value, useUnmergedTree = true)
        val results = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(results)) }
        val layout = results.single()
        with(layout.layoutInput.density) {
            assertEquals(13.sp.toPx().roundToInt().toFloat(), layout.layoutInput.style.fontSize.toPx(), .01f)
        }
        assertEquals(2, layout.lineCount)
        assertTrue(layout.isLineEllipsized(1))
        val valueBounds = node.fetchSemanticsNode().boundsInRoot
        val labelBounds = rule.onNodeWithText("更新", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val host = rule.onNodeWithTag("rtlHost").fetchSemanticsNode().boundsInRoot
        assertEquals(32f + 12f + 4f, valueBounds.left - host.left, 1f)
        assertTrue(labelBounds.left - valueBounds.right >= 15f)
    }

    @Test fun holdingEmptyTrackExpandsBeforeDraggingAndCancelRestoresIt() {
        var callbacks = 0
        rule.setContent {
            CouiOpen17Theme(dark = false) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CouiOpen17PercentSlider(.25f, Modifier.fillMaxWidth().background(Color.Cyan).testTag("track")) {
                        callbacks++
                    }
                }
            }
        }
        val track = rule.onNodeWithTag("track")
        fun rows(): Int {
            val image = track.captureToImage().toPixelMap()
            val x = image.width * 7 / 8
            // A white spotlight can make an expanded grey track blend into a
            // white page. Use the cyan test surface to identify both states.
            return (0 until image.height).count {
                val pixel = image[x, it]
                pixel.red > .01f || pixel.green < .99f
            }
        }
        val resting = rows()
        track.performTouchInput { down(center) }
        try {
            rule.waitUntil(timeoutMillis = 3000) { rows() > resting + 2 }
        } finally {
            track.performTouchInput { cancel() }
        }
        rule.waitUntil(timeoutMillis = 3000) { rows() == resting }
        assertEquals(0, callbacks)
    }
}
