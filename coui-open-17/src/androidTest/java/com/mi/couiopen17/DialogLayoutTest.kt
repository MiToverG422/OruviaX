package com.mi.couiopen17

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DialogLayoutTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun longTitleUsesHeightQualifierAndWindowTracksTheLivePalette() {
        val night = mutableStateOf(false)
        val title = "很长的标题".repeat(70)
        var window: android.view.Window? = null
        var expectedPx = 0
        rule.setContent {
            CouiOpen17Theme(dark = night.value) {
                CouiOpen17ConfirmDialog(
                    show = true, title = title, summary = "说明",
                    negativeText = "取消", positiveText = "确认",
                    onDismissRequest = {}, onNegative = {}, onPositive = {}, onDismissFinished = null,
                ) {
                    val view = androidx.compose.ui.platform.LocalView.current
                    val height = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
                    expectedPx = with(LocalDensity.current) { dialogTitleLimit(height).roundToPx() }
                    window = generateSequence(view.parent) { it.parent }
                        .filterIsInstance<androidx.compose.ui.window.DialogWindowProvider>().first().window
                    Spacer(Modifier.height(1.dp))
                }
            }
        }
        for (dark in listOf(false, true, false)) {
            rule.runOnIdle { night.value = dark }
            val bounds = rule.onNodeWithText(title).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            rule.onNodeWithText("确认").assertIsDisplayed()
            rule.runOnIdle {
                assertEquals(if (dark) .6f else .2f, checkNotNull(window).attributes.dimAmount, .002f)
                assertEquals(expectedPx.toFloat(), bounds.height, 2f)
            }
        }
    }

    @Test fun visiblePanelRespectsOuterCapAndButtonsReflow() {
        val positive = mutableStateOf("确认")
        rule.setContent {
            CouiOpen17Theme(dark = false) {
                val safeSides = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Horizontal)
                Box(Modifier.fillMaxSize().windowInsetsPadding(safeSides)) {
                    Box(Modifier.fillMaxSize().testTag("available"))
                }
                CouiOpen17ConfirmDialog(
                    show = true, title = "提示", summary = "内容",
                    negativeText = "取消", positiveText = positive.value,
                    onDismissRequest = {}, onNegative = {}, onPositive = {}, onDismissFinished = null,
                ) {
                    Box(Modifier.fillMaxWidth().height(24.dp).testTag("custom"))
                }
            }
        }
        val available = rule.onNodeWithTag("available").fetchSemanticsNode().size.width
        val custom = rule.onNodeWithTag("custom").assertIsDisplayed().fetchSemanticsNode().size.width
        with(rule.density) {
            val expected = minOf(available, 392.dp.roundToPx()) - 2 * 16.dp.roundToPx()
            assertEquals(expected, custom + 2 * 24.dp.roundToPx())
        }
        fun bounds(label: String) = rule.onNodeWithText(label).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(bounds("确认").center.y, bounds("取消").center.y, 1f)
        val long = "确认并保存所有更改后重新打开当前应用".repeat(3)
        rule.runOnIdle { positive.value = long }
        assertTrue(bounds(long).bottom <= bounds("取消").top)
    }

    @Test fun largeTextChoiceListScrollsWithoutPushingTheActionOffscreen() {
        var selected = -1
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.6f)) {
                CouiOpen17Theme(dark = true) {
                    CouiOpen17ConfirmDialog(
                        show = true, title = "选择显示样式", summary = "说明文字".repeat(20),
                        negativeText = "", positiveText = "关闭",
                        onDismissRequest = {}, onNegative = {}, onPositive = {}, onDismissFinished = null,
                    ) {
                        repeat(18) { index ->
                            CouiOpen17DialogChoice("选项 $index", selected = index == 0) { selected = index }
                        }
                    }
                }
            }
        }
        rule.onNodeWithText("关闭").assertIsDisplayed()
        rule.onNodeWithText("选项 17").performScrollTo().assertIsDisplayed().performClick()
        rule.onNodeWithText("关闭").assertIsDisplayed()
        rule.runOnIdle { assertEquals(17, selected) }
    }
}
