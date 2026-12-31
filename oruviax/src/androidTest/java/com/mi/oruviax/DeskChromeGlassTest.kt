package com.mi.oruviax

import android.util.Log
import android.window.SplashScreenView
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.core.view.allViews
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.couiopen17.*
import com.mi.oruviax.ui.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeskChromeGlassTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun automatic() = checkGlass(false)
    @Test fun builtin() = checkGlass(true)

    private fun checkGlass(builtin: Boolean) {
        val depth = DeskDepth()
        val field = TextFieldState()
        val raisedSearch = mutableStateOf(false)
        val background = mutableStateOf(Color(0xFF246AD8))
        rule.runOnUiThread {
            rule.activity.setContent {
                CompositionLocalProvider(LocalInspectionMode provides builtin, LocalDeskDepth provides depth) {
                    CouiOpen17Theme(dark = true) {
                        val scroll = rememberCouiOpen17PageScroll()
                        CompositionLocalProvider(
                            LocalCouiOpen17ChromeFocus provides depth.chromeFocus,
                            LocalCouiOpen17ChromeShadowProgress provides depth.chromeVisibility,
                        ) {
                            CouiOpen17Scaffold("功能", null, "", pageScroll = scroll,
                                searchChromeModifier = Modifier.deskChrome(),
                                search = {
                                    CouiOpen17SearchBar(field, "", "", Modifier.testTag("search"),
                                        homeScroll = if (raisedSearch.value) null else scroll,
                                        material = CouiOpen17ToolbarMaterial.BottomBar)
                                },
                                action = { CouiOpen17TopBarButton({}, Modifier.testTag("button")) {} },
                                bottom = {
                                    CouiOpen17BottomBar(MainTab.entries.map {
                                        CouiOpen17BottomBarItem(it.name, ImageVector.vectorResource(it.icon))
                                    }, 0, {}, Modifier.deskChrome(), animateStartup = false)
                                },
                            ) {
                                Box(Modifier.fillMaxSize().drawBehind {
                                    // Constant blue-red bias for tint. Green stripes distinguish
                                    // real blur from a transparent, unfiltered capsule.
                                    val tint = background.value
                                    drawRect(tint.copy(green = .1f))
                                    for (x in 0 until size.width.toInt() step 8) {
                                        drawRect(tint.copy(green = .75f), Offset(x.toFloat(), 0f), Size(4f, size.height))
                                    }
                                })
                            }
                        }
                    }
                }
            }
        }
        rule.waitUntil(5000) {
            rule.runOnUiThread { rule.activity.window.decorView.allViews.none { it is SplashScreenView } }
        }
        // Read the composited window, never re-record a native glass view onto a blank layer.
        // Use the empty button center, unused search area and gap between the first two tabs.
        val positions = mapOf("button" to .5f, "search" to .5f, "standardBottomBarSurface" to .344f)
        fun samples(checkBlur: Boolean = true, checkEdges: Boolean = false, resting: Boolean = false): Map<String, Float> {
            rule.waitForIdle()
            val image = rule.onRoot().captureToImage().toPixelMap()
            return positions.mapValues { (tag, fraction) ->
                val bounds = rule.onNodeWithTag(tag, true).fetchSemanticsNode().boundsInRoot
                val x = (bounds.left + bounds.width * fraction).toInt()
                val y = bounds.center.y.toInt()
                // Only the explicit BottomBar search and the dock blur their own backdrop.
                // The 0px toolbar button preserves the tinted stripes until a parent defocuses it.
                if (tag == "button" && resting) {
                    val stripe = (x - 4 until x + 4).map { image[it, y].green }
                    assertTrue("button should tint the stripes without blurring (builtin=$builtin, green=$stripe)",
                        stripe.max() - stripe.min() in 0.04f..0.30f)
                } else if (checkBlur && (tag != "button" || checkEdges)) {
                    val stripe = (x - 4 until x + 4).map { image[it, y].green }
                    assertTrue("$tag shows sharp stripes (builtin=$builtin, green=$stripe)",
                        stripe.max() - stripe.min() < .08f)
                }
                if (checkEdges) {
                    // The background varies only horizontally. A hard step across either rim
                    // means the glass is still drawn over the defocused text and icons.
                    val pad = (bounds.height * .12f).toInt()
                    val start = (bounds.top.toInt() - pad).coerceAtLeast(0)
                    val end = (bounds.bottom.toInt() + pad).coerceAtMost(image.height - 1)
                    val step = (start until end).maxOf { kotlin.math.abs(image[x, it].blue - image[x, it + 1].blue) }
                    assertTrue("$tag has a sharp glass edge during focus (builtin=$builtin, step=$step)", step < .05f)
                }
                val pixel = image[x, y]
                pixel.blue - pixel.red
            }
        }
        val rest = samples(resting = true)
        val nativeCount = rule.runOnIdle {
            rule.activity.window.decorView.allViews.count { it.javaClass.simpleName == "ChromeNativeGlassView" }
        }
        if (builtin) assertTrue(nativeCount == 0)
        rule.runOnIdle {
            depth.id = "folder"
            depth.progress = 1f
        }
        val held = samples(checkEdges = true)
        rule.runOnIdle { depth.progress = .5f }
        val transitioning = samples()
        rule.runOnIdle { depth.progress = .08f }
        val releasing = samples()
        val motion = DeskFolderMotion()
        rule.runOnIdle {
            depth.id = null
            depth.progress = 0f
            runBlocking {
                motion.fade.snapTo(.5f)
                motion.workspace.snapTo(.2f)
            }
            depth.folderMotion = motion
        }
        // The page itself is visible through a partially faded control.
        val halfway = samples(checkBlur = false)
        // Folder close restores chrome opacity at 400 ms. The wallpaper filter lasts
        // 800 ms, so a test after all animations settle cannot catch a lost backdrop.
        rule.runOnIdle {
            runBlocking {
                motion.fade.snapTo(0f)
                motion.workspace.snapTo(.15f)
            }
        }
        val returning = samples()
        // A frozen pre-transition texture would pass the blue-only check.
        rule.runOnIdle { background.value = Color(0xFFD86A24) }
        val warm = samples()
        Log.i("DeskChromeGlass", "builtin=$builtin native=$nativeCount rest=$rest held=$held " +
            "releasing=$releasing half=$halfway return=$returning warm=$warm")
        for ((tag, blue) in rest) {
            assertTrue("$tag has no background sample ($rest)", blue > .03f)
            for ((state, sample) in mapOf("held" to held, "transition" to transitioning, "releasing" to releasing,
                "halfway" to halfway, "returning" to returning)) {
                assertTrue("$tag lost its backdrop at $state (builtin=$builtin, rest=$blue, current=${sample[tag]})",
                    sample.getValue(tag) >= blue * .65f)
            }
            assertTrue("$tag stopped sampling the background ($warm)", warm.getValue(tag) < -.03f)
        }

        // The resting, unpinned field normally has zero lift. Enable its full
        // shadow here so we exercise all three external shadows during return.
        rule.runOnIdle { raisedSearch.value = true }
        data class Shadow(val height: Float, val ambient: Int, val spot: Int)
        fun shadows() = rule.runOnIdle {
            rule.activity.window.decorView.allViews.filter {
                it.javaClass.simpleName in setOf("ChromeNativeGlassView", "ChromeBuiltinMaterialView")
            }.sortedBy { it.width }.map {
                Shadow(it.elevation, it.outlineAmbientShadowColor ushr 24, it.outlineSpotShadowColor ushr 24)
            }.toList()
        }
        val full = shadows()
        assertTrue("expected three raised surfaces: $full", full.size == 3 && full.all { it.height > 0f })
        // Exercise the very first frame after the controls have been unplaced
        // and reverse once before the wallpaper blur has had time to finish.
        rule.runOnIdle { runBlocking { motion.fade.snapTo(1f) } }
        rule.waitForIdle()
        for (visibility in listOf(.025f, .5f, .25f, 1f)) {
            rule.runOnIdle { runBlocking { motion.fade.snapTo(1f - visibility) } }
            val actual = shadows()
            assertEquals(full.size, actual.size)
            full.forEachIndexed { index, shadow ->
                val message = "shadow $index flashed at $visibility, builtin=$builtin"
                assertEquals(message, shadow.height * visibility, actual[index].height, .01f)
                assertEquals(message, shadow.ambient * visibility, actual[index].ambient.toFloat(), 1f)
                assertEquals(message, shadow.spot * visibility, actual[index].spot.toFloat(), 1f)
            }
        }
        // On .301 HWUI can omit the outside light until an ancestor becomes
        // opaque, even when all three Views report the right outline values.
        rule.runOnIdle { background.value = Color(0xFF101010) }
        fun outside(fade: Float): Map<String, Float> {
            rule.runOnIdle { runBlocking { motion.fade.snapTo(fade) } }
            val pixels = rule.onRoot().captureToImage().toPixelMap()
            return positions.mapValues { (tag, _) ->
                val box = rule.onNodeWithTag(tag, true).fetchSemanticsNode().boundsInRoot
                val x = box.center.x.toInt()
                val y = (box.bottom + rule.density.density * if (tag == "search") -5f else 1f)
                    .toInt().coerceIn(0, pixels.height - 1)
                (-8..8).map { pixels[x + it, y].red }.average().toFloat()
            }
        }
        val before = outside(.003f)
        val after = outside(0f)
        for ((tag, value) in before) {
            assertEquals("outside light flashed at $tag, builtin=$builtin", value, after.getValue(tag), .035f)
        }
    }
}
