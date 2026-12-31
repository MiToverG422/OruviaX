package com.mi.oruviax

import android.window.SplashScreenView
import androidx.activity.compose.setContent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.view.allViews
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.ui.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FloatingBarTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun coui() = verifyOverlay(Appearance(), "standardBottomBarSurface")

    @Test fun oruvia() = verifyOverlay(Appearance(style = UiStyle.ORUVIA, barMode = BarMode.Off), "oruviaBottomBarSurface")

    @Test fun liquidGlass() = verifyOverlay(Appearance(barMode = BarMode.LiquidGlass), "liquidBottomBarSurface")

    @Test fun md3e() = verifyOverlay(Appearance(style = UiStyle.MD3E, materialFloating = true), "materialFloatingBarSurface")

    private fun verifyOverlay(appearance: Appearance, tag: String) {
        val kit = appearance.style.kit
        val scroll = ScrollState(0)
        val requester = BringIntoViewRequester()
        lateinit var scope: CoroutineScope
        rule.runOnUiThread {
            rule.activity.setContent {
                scope = rememberCoroutineScope()
                CompositionLocalProvider(LocalAppearance provides appearance) {
                    kit.Theme(dark = true, accent = Accent.Default) {
                        kit.Frame(title = "Test", back = null, action = {}, bottom = {
                            kit.StyleBar(appearance.style) {}
                        }) { padding ->
                            kit.PageColumn(padding, scroll, drawBehindBottomBar = appearance.floatingBar) {
                                Box(Modifier.fillMaxWidth().height(1800.dp).background(Color.Magenta)
                                    .bringIntoViewRequester(requester).testTag("stripe"))
                                Box(Modifier.fillMaxWidth().height(48.dp).testTag("last"))
                            }
                        }
                    }
                }
            }
        }
        val bar = rule.onNodeWithTag(tag, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val stripe = rule.onNodeWithTag("stripe").fetchSemanticsNode().boundsInRoot
        // The launch view fades on the platform clock, independently of Compose idleness.
        rule.waitUntil(timeoutMillis = 5000) {
            rule.runOnUiThread { rule.activity.window.decorView.allViews.none { it is SplashScreenView } }
        }
        val image = rule.onRoot().captureToImage().toPixelMap()
        val pixel = image[((stripe.left + bar.left) / 2).toInt(), bar.center.y.toInt()]
        assertTrue("No page content beside $tag: $pixel", pixel.red > .9f && pixel.green < .1f && pixel.blue > .9f)

        // A focus request for a point under the capsule must scroll it into the safe viewport.
        val y = bar.center.y - stripe.top
        val focus = rule.runOnIdle { scope.launch { requester.bringIntoView(Rect(0f, y - 1, 2f, y + 1)) } }
        rule.waitUntil(5000) { focus.isCompleted }
        // Nested scroll can also collapse the title. Measure the actual destination in window space.
        val top = rule.onNodeWithTag("stripe").fetchSemanticsNode().positionInRoot.y
        assertTrue("Focus at ${top+y} obscured by $tag $bar (start=$stripe, scroll=${scroll.value})",
            top + y <= bar.top + 1)
        val end = rule.runOnIdle { scope.launch { scroll.scrollTo(scroll.maxValue) } }
        rule.waitUntil(5000) { end.isCompleted }
        val last = rule.onNodeWithTag("last").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("Last item overlaps $tag", last.bottom <= bar.top)
    }
}
