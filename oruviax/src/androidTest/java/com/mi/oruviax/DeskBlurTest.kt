package com.mi.oruviax

import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.couiopen17.CouiOpen17Effects
import com.mi.couiopen17.LocalCouiOpen17Effects
import com.mi.couiopen17.couiOpen17ShortcutBlur
import com.mi.couiopen17.rememberCouiOpen17FolderBlur
import com.mi.couiopen17.rememberCouiOpen17WorkspaceBlur
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeskBlurTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun bothCapturesBlurAnEdgeAndRestoreItWithMotionBlurDisabled() {
        val progress = mutableFloatStateOf(0f)
        val wallpaper = mutableStateOf(false)
        val inverted = mutableStateOf(false)
        rule.runOnUiThread {
            rule.activity.setContent {
                CompositionLocalProvider(LocalCouiOpen17Effects provides CouiOpen17Effects(animationBlur = false)) {
                    check(rememberCouiOpen17WorkspaceBlur()(1f) == null)
                    check(rememberCouiOpen17FolderBlur()(1f) != null)
                    Canvas(Modifier.size(180.dp).testTag("sample")
                        .couiOpen17ShortcutBlur(true, wallpaper.value) { progress.floatValue }) {
                        drawRect(if (inverted.value) Color.White else Color.Black)
                        drawRect(if (inverted.value) Color.Black else Color.White, size = Size(size.width / 2, size.height))
                    }
                }
            }
        }
        fun contrast(): Float {
            val pixels = rule.onNodeWithTag("sample").captureToImage().toPixelMap()
            val x = pixels.width / 2
            val y = pixels.height / 2
            return pixels[x - 3, y].red - pixels[x + 3, y].red
        }
        assertTrue(contrast() > .95f)
        rule.runOnIdle { progress.floatValue = 1f }
        val drag = contrast()
        rule.runOnIdle { inverted.value = true }
        assertTrue("Blur must sample the new content", contrast() < 0f)
        rule.runOnIdle { inverted.value = false }
        rule.runOnIdle { wallpaper.value = true }
        val background = contrast()
        assertTrue("drag=$drag wallpaper=$background", drag < background && background < .85f)
        rule.runOnIdle { progress.floatValue = .5f }
        val halfway = contrast()
        assertTrue(halfway > background && halfway < .99f)
        rule.runOnIdle { inverted.value = true }
        assertTrue("Both passes must stay live", contrast() < -background)
        rule.runOnIdle { progress.floatValue = 0f; inverted.value = false }
        assertTrue(contrast() > .95f)
    }
}
