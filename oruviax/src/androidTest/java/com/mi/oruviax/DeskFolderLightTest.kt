package com.mi.oruviax

import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.couiopen17.couiOpen17AnimationLevel
import com.mi.oruviax.ui.DeskDepth
import com.mi.oruviax.ui.DeskItem
import com.mi.oruviax.ui.DeskStyle
import com.mi.oruviax.ui.FolderPlate
import com.mi.oruviax.ui.LocalDeskDepth
import com.mi.oruviax.ui.LocalDeskStyle
import com.mi.oruviax.ui.deskOutline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeskFolderLightTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val depth = DeskDepth()
    private val style = mutableStateOf(DeskStyle(corner = 2))
    private val folder = mutableStateOf(DeskItem("folder:1", 0, 0, 2, 2, members = listOf("Display", "Update")))
    private val top = mutableStateOf(Color(0xff383838))
    private val moved = mutableStateOf(false)

    // Change only the source layer or the parent transform. Neither requires
    // recomposing the plate, so a cached image or stale sampler fails this test.
    private fun show() {
        rule.runOnUiThread {
            rule.activity.setContent {
                val wallpaper = rememberGraphicsLayer()
                DisposableEffect(wallpaper) {
                    depth.wallpaper = wallpaper
                    onDispose { depth.wallpaper = null }
                }
                CompositionLocalProvider(LocalDeskDepth provides depth, LocalDeskStyle provides style.value) {
                    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                        Spacer(Modifier.fillMaxSize().onGloballyPositioned { depth.wallpaperBounds = it }.drawBehind {
                            val tint = top.value
                            wallpaper.record {
                                drawRect(tint)
                                drawRect(Color(0xffaaaaaa), Offset(0f, size.height / 2f), Size(size.width, size.height / 2f))
                            }
                        })
                        val item = folder.value
                        Box(Modifier.fillMaxSize().graphicsLayer {
                            translationY = size.height * (if (moved.value) .23f else -.23f)
                        }, contentAlignment = Alignment.Center) {
                            FolderPlate(item, style.value.deskOutline(item), Modifier.size(
                                if (item.w == 1) 56.dp else 140.dp,
                                if (item.h == 1) 56.dp else 140.dp,
                            ).testTag("glass"))
                        }
                    }
                }
            }
        }
    }

    private fun sample(): Pair<Float, Float> {
        rule.mainClock.advanceTimeBy(96)
        val pixels = rule.onNodeWithTag("glass").captureToImage().toPixelMap()
        val x = pixels.width / 2
        return pixels[x, pixels.height / 2].red to pixels[x, 1].red
    }

    @Test fun glassTracksBothAnAnimatedWallpaperAndLayerOnlyTranslation() {
        show()
        val dark = sample()
        rule.runOnIdle { top.value = Color(0xff777777) }
        val changed = sample()
        rule.runOnIdle { moved.value = true }
        val lower = sample()
        assertTrue("wallpaper did not update: $dark $changed", changed.first > dark.first + .1f)
        assertTrue("edge did not update: $dark $changed", changed.second > dark.second + .1f)
        if (couiOpen17AnimationLevel in 1..2) {
            // B+ blends a fixed white line. A+ increases the light contribution
            // as this sample moves from dark grey to medium grey.
            assertTrue("static gradient on A+: $dark $changed",
                changed.second - changed.first > dark.second - dark.first + .012f)
        }
        assertTrue("translation kept the previous sample: $changed $lower", lower.first > changed.first + .08f)
        rule.runOnIdle { moved.value = false }
        val back = sample()
        assertEquals(changed.first, back.first, .02f)
        assertEquals(changed.second, back.second, .02f)
    }

    @Test fun changingSpanMovesTheHighlightAndTurningItOffLeavesTheFillAlone() {
        show()
        for (corner in listOf(2, 1, 0)) {
            rule.runOnIdle { style.value = style.value.copy(corner = corner, folderLight = true) }
            for ((w, h) in listOf(2 to 2, 1 to 2, 1 to 1, 2 to 1, 2 to 2)) {
                rule.runOnIdle { folder.value = folder.value.copy(w = w, h = h) }
                val lit = sample()
                assertTrue("missing edge at $w x $h, corner $corner: $lit", lit.second > lit.first + .03f)
            }
            val lit = sample()
            rule.runOnIdle { style.value = style.value.copy(folderLight = false) }
            val unlit = sample()
            assertEquals(unlit.first, unlit.second, .02f)
            assertEquals(lit.first, unlit.first, .02f)
        }
    }
}
