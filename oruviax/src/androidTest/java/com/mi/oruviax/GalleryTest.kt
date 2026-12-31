package com.mi.oruviax

import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.descendants
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.couiopen17.CouiOpen17Theme
import com.mi.couiopen17.CouiOpen17Effects
import com.mi.couiopen17.CouiOpen17Options
import com.mi.couiopen17.CouiOpen17DropdownPreference
import com.mi.couiopen17.CouiOpen17Popup
import com.mi.couiopen17.CouiOpen17CardSubtitle
import com.mi.couiopen17.CouiOpen17Group
import com.mi.couiopen17.CouiOpen17Slot
import com.mi.couiopen17.CouiOpen17SwitchPreference
import com.mi.couiopen17.isCouiOpen17DialogMaterialView
import com.mi.oruviax.ui.Accent
import com.mi.oruviax.ui.UiStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GalleryTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun choose(style: String) {
        if (rule.onAllNodesWithTag("hero").fetchSemanticsNodes().isEmpty()) rule.openGallery()
        rule.onNode(hasText(style) or hasContentDescription(style)).performClick()
        val label = if (style == "COUI") rule.activity.getString(R.string.coui_label) else style
        rule.waitUntil(timeoutMillis = 8000) {
            rule.onAllNodes(hasText(label, substring = true) and hasText(BuildConfig.VERSION_NAME, substring = true))
                .fetchSemanticsNodes().isNotEmpty()
        }
        rule.waitForIdle()
        checkDensity(style, rule.onNodeWithTag("hero"))
    }

    private fun checkDensity(style: String, node: SemanticsNodeInteraction) {
        val actual = node.fetchSemanticsNode().layoutInfo.density
        val config = rule.activity.resources.configuration
        val scale = when (style) {
            "MD3E" -> .95f
            "COUI" -> 1f
            else -> error(style)
        }
        assertEquals(config.densityDpi / 160f * scale, actual.density, .0001f)
        assertEquals(config.fontScale, actual.fontScale, .0001f)
    }

    @Test fun couiPreviewDrawsWithToolbarAndBottomBarAndReturnsToGallery() {
        choose("COUI")
        rule.onNodeWithContentDescription("显示与主题").performClick()
        val preview = rule.onNodeWithContentDescription(rule.activity.getString(R.string.appearance_preview)).assertIsDisplayed()
        // Force the nested toolbar and bottom bar to complete a hardware draw.
        assertTrue(preview.captureToImage().width > 0)
        rule.onNodeWithText("界面样式").assertIsDisplayed()
        rule.onNodeWithContentDescription("返回").performClick()
        rule.onNodeWithTag("hero").assertIsDisplayed()
    }

    @Test fun couiOpen17LibraryRendersWithoutAppThemeAndKeepsVersionTypography() {
        val checked = mutableStateOf(false)
        var changes = 0
        rule.runOnUiThread {
            rule.activity.setContent {
                CouiOpen17Theme(dark = true) {
                    CouiOpen17Group(
                        title = null,
                        items = listOf<CouiOpen17Slot>(
                            { CouiOpen17CardSubtitle(BuildConfig.VERSION_NAME) },
                            {
                                CouiOpen17SwitchPreference("显示星点", checked.value) {
                                    changes++
                                    checked.value = it
                                }
                            },
                        ),
                    )
                }
            }
        }
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(BuildConfig.VERSION_NAME, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        val style = layouts.single().layoutInput.style
        assertEquals(15.sp, style.fontSize)
        assertEquals(FontWeight.Normal, style.fontWeight)
        rule.onNodeWithText("显示星点").assertIsOff().performClick().assertIsOn()
        rule.runOnIdle { assertEquals(1, changes) }
    }

    @Test fun smootherCardsRoundShortRowsWithoutTurningTallGroupsIntoPills() {
        val options = mutableStateOf(CouiOpen17Options(smoother = true))
        lateinit var shape: Shape
        rule.runOnUiThread {
            rule.activity.setContent {
                CouiOpen17Theme(dark = true, options = options.value) {
                    val card = CouiOpen17Theme.cardShape
                    SideEffect { shape = card }
                }
            }
        }
        fun outline(height: Float, scale: Float = 1f) = shape.createOutline(
            Size(320f * scale, height * scale), LayoutDirection.Ltr, Density(scale),
        )
        rule.runOnIdle {
            for (scale in listOf(1f, 2.625f, 3.45f)) {
                val rect = (outline(48f, scale) as Outline.Rounded).roundRect
                for (corner in listOf(rect.topLeftCornerRadius, rect.topRightCornerRadius,
                    rect.bottomLeftCornerRadius, rect.bottomRightCornerRadius)) {
                    assertEquals(rect.height / 2f, corner.x, .001f)
                    assertEquals(corner.x, corner.y, .001f)
                }
            }
            // In the blend range the diagonal should sit further in than on a tall group.
            fun diagonal(height: Float): Float {
                val points = (outline(height) as Outline.Generic).path.asAndroidPath().approximate(.01f)
                return (points.indices step 3).minOf { points[it + 1] + points[it + 2] }
            }
            assertTrue(diagonal(56f) > diagonal(96f) + .5f)
            assertEquals(diagonal(96f), diagonal(192f), .01f)
            options.value = CouiOpen17Options()
        }
        rule.runOnIdle { assertTrue(outline(48f) is Outline.Generic) }
    }

    @Test fun switchingStylesKeepsValuesAndDoesNotDuplicateToggles() {
        val fixture = rule.openGallery()
        val stars = rule.onNodeWithText("显示星点")
        stars.assertIsOn().performClick()
        stars.assertIsOff()
        for (style in UiStyle.entries) {
            choose(style.name)
            stars.assertIsOff()
            stars.performClick()
            stars.assertIsOn()
            stars.performClick()
            stars.assertIsOff()
        }
        fixture.recreate()
        stars.assertIsOff()
        rule.onNodeWithText("恢复默认").scrollAboveBar(rule).performClick()
        rule.onNodeWithText("确定").performClick()
        stars.assertIsOn()
    }

    @Test fun couiOpen17DropdownSliderAndDialogs() = checkControls("COUI")
    @Test fun md3eDropdownSliderAndDialogs() = checkControls("MD3E")

    private fun checkControls(style: String) {
        choose(style)
        val stars = rule.onNodeWithText("显示星点")
        stars.scrollAboveBar(rule).performTouchInput {
            down(center)
            advanceEventTime(170)
            cancel()
        }
        stars.assertIsOn()
        // Exercise pointer dispatch to the thumb, not just the accessibility action on the row.
        stars.performTouchInput {
            down(Offset(width - 38.dp.toPx(), centerY))
            advanceEventTime(130)
            up()
        }
        stars.assertIsOff().performTouchInput { click(center) }
        stars.assertIsOn()
        rule.onNodeWithTag("hero").performScrollTo().performTouchInput { longClick(center, 1100L) }
        rule.onNodeWithText("关闭").performClick()
        rule.onNodeWithContentDescription("外观").performClick()
        rule.onNodeWithText("跟随系统").assertExists()
        rule.onNodeWithText("取消").performClick()
        val newAccent = "松石绿"
        rule.onNodeWithText("主题色").performScrollTo().performClick()
        rule.onNodeWithText(newAccent).performClick()
        rule.onNodeWithText(newAccent).assertExists()
        rule.onNodeWithTag("speed").scrollAboveBar(rule)
            .performSemanticsAction(SemanticsActions.SetProgress) { check(it(.27f)) }
        rule.onNodeWithText("27%").assertExists()
        rule.onNodeWithContentDescription("重置动画速度").performClick()
        rule.onNodeWithText("60%").assertExists()
        val speed = rule.onNodeWithTag("speed")
        speed.performTouchInput {
            swipe(Offset(width * .60f, centerY), Offset(width * .83f, centerY), durationMillis = 360L)
        }
        rule.onNodeWithText("60%").assertDoesNotExist()
        rule.onNodeWithText("轨道动画").performClick()
        speed.assertIsNotEnabled()
        rule.onNodeWithText("轨道动画").performClick()
        speed.assertIsEnabled()
        rule.onNodeWithContentDescription("重置动画速度").performClick()
        rule.onNodeWithText("60%").assertExists()
        val details = rule.onNodeWithText("组件信息").scrollAboveBar(rule)
        details.performTouchInput {
            down(center)
            advanceEventTime(190)
            cancel()
        }
        rule.onNodeWithText("关闭").assertDoesNotExist()
        details.performTouchInput { click(center) }
        rule.onNodeWithText("关闭").performClick()
        rule.onNodeWithText("恢复默认").performClick()
        rule.onNodeWithText("确定").performClick()
        rule.onNodeWithText("默认").assertExists()
    }

    @Test fun progressButtonRetainsItsMaterialWhenBusyStateChanges() {
        val busy = mutableStateOf(false)
        rule.runOnUiThread {
            rule.activity.setContent {
                val kit = UiStyle.COUI.kit
                kit.Theme(dark = false, accent = Accent.Default) {
                    kit.Frame("", null, {}, bottom = {
                        Box(Modifier.navigationBarsPadding()) {
                            kit.ProgressButton(
                                label = if (busy.value) "50%" else "开始",
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                                progress = if (busy.value) ({ .5f }) else null,
                            ) {}
                        }
                    }) {}
                }
            }
        }
        fun material() = rule.runOnIdle {
            (rule.activity.window.decorView as ViewGroup).descendants
                .filter { it.isCouiOpen17DialogMaterialView() }.single()
        }
        val size = rule.onNodeWithText("开始").fetchSemanticsNode().size
        val initial = material()
        val surfaceSize = initial.width to initial.height
        for (active in listOf(true, false)) {
            rule.runOnIdle { busy.value = active }
            val next = rule.onNodeWithText(if (active) "50%" else "开始")
            assertEquals(size, next.fetchSemanticsNode().size)
            assertSame(initial, material())
            assertEquals(surfaceSize, initial.width to initial.height)
        }
    }

    @Test fun couiOpen17ProgressTrackKeepsContrastAndFollowsDirection() {
        val dark = mutableStateOf(false)
        rule.runOnUiThread {
            rule.activity.setContent {
                val kit = UiStyle.COUI.kit
                val direction = if (dark.value) LayoutDirection.Rtl else LayoutDirection.Ltr
                kit.Theme(dark = dark.value, accent = Accent.Mint) {
                    CompositionLocalProvider(LocalLayoutDirection provides direction) {
                        kit.Frame("", null, {}, bottom = {
                            Box(Modifier.navigationBarsPadding()) {
                                kit.ProgressButton("50%", Modifier, progress = { .5f }) {}
                            }
                        }) {}
                    }
                }
            }
        }
        for (night in listOf(false, true)) {
            rule.runOnIdle { dark.value = night }
            val pixels = rule.onNodeWithText("50%").captureToImage().toPixelMap()
            val left = pixels[pixels.width / 5, pixels.height / 2]
            val right = pixels[4 * pixels.width / 5, pixels.height / 2]
            val fill = if (night) right else left
            val track = if (night) left else right
            assertTrue("Expected mint fill, got $fill", fill.green > fill.red + .2f)
            assertTrue("Low contrast track $track", if (night) track.luminance() < .12f else track.luminance() > .6f)
        }
    }

    @Test fun couiOpen17MenuTracksTheReleaseRowAndCancelsOutside() {
        val labels = listOf("第一项", "第二项", "第三项")
        var selected = -1
        rule.runOnUiThread {
            rule.activity.setContent {
                val kit = UiStyle.COUI.kit
                kit.Theme(dark = false, accent = Accent.Default) {
                    kit.ActionMenu(true, {}, labels) { selected = it }
                }
            }
        }
        val first = rule.onNodeWithText(labels.first())
        val last = rule.onNodeWithText(labels.last())
        first.performTouchInput {
            swipe(center, center + Offset(0f, height * 3.5f), durationMillis = 350L)
        }
        last.assertIsDisplayed()
        rule.runOnIdle { assertEquals(-1, selected) }
        first.performTouchInput {
            swipe(center, center + Offset(0f, height * 2f), durationMillis = 400L)
        }
        rule.runOnIdle { assertEquals(labels.lastIndex, selected) }
        last.performTouchInput {
            swipe(center, center - Offset(0f, height * 2f), durationMillis = 400L)
        }
        rule.runOnIdle { assertEquals(0, selected) }
    }

    @Test fun menuBlursTheBackdropWithoutWashingOutSwitchSizedDetails() {
        val dark = mutableStateOf(true)
        val blur = mutableStateOf(true)
        rule.runOnUiThread {
            rule.activity.setContent {
                CouiOpen17Theme(dark = dark.value, effects = CouiOpen17Effects(backgroundBlur = blur.value)) {
                    // A 20 dp stripe behind an empty menu isolates the actual cross-window material.
                    Box(Modifier.fillMaxSize().drawBehind {
                        drawRect(Color.Black)
                        drawRect(Color.White, Offset(center.x - 10.dp.toPx(), 0f), Size(20.dp.toPx(), size.height))
                    }) {
                        CouiOpen17Popup(show = true, onDismissRequest = {}) {
                            Box(Modifier.height(160.dp).testTag("menuMaterial").fillMaxSize())
                        }
                    }
                }
            }
        }

        // Independent 1-D reference for the .301 compositor's vertical stripe.
        // One center + four diagonals means .2 at center and .4 on either side.
        // Integrate the stripe over the 8-pixel grid and linearly interpolate each tap.
        fun expected(offsetDp: Int): Float {
            val density = rule.density.density
            val center = offsetDp * density / 8f
            val halfWidth = 10f * density / 8f
            val data = FloatArray(41) { index ->
                (halfWidth + .5f - kotlin.math.abs(index - 20 + center)).coerceIn(0f, 1f)
            }
            for (i in 1..9) {
                val previous = data.copyOf()
                fun at(x: Float): Float {
                    val left = kotlin.math.floor(x).toInt()
                    val f = x - left
                    return (previous.getOrNull(left) ?: 0f) * (1f - f) +
                        (previous.getOrNull(left + 1) ?: 0f) * f
                }
                val delta = i * 5f / 24f
                for (x in data.indices) data[x] = .2f * previous[x] + .4f * (at(x - delta) + at(x + delta))
            }
            val b = (if (dark.value) 38f else 238f) / 255f
            val a = (if (dark.value) 153f else 191f) / 255f
            val t = data[20] * .4f + .6f * (if (dark.value) 38f else 205f) / 255f
            val overlay = if (t < .5f) 2f * b * t else 1f - 2f * (1f - b) * (1f - t)
            return t + (overlay - t) * a
        }
        fun checkStripe(visible: Boolean) {
            val menu = rule.onNodeWithTag("menuMaterial")
            val pixels = menu.captureToImage().toPixelMap()
            fun red(offset: Int): Float {
                val x = pixels.width / 2 + with(rule.density) { offset.dp.roundToPx() }
                return pixels[x, pixels.height / 2].red
            }
            val base = red(60)
            val center = red(0) - base
            val halo = red(16) - base
            if (visible) {
                // Allow sub-texel alignment and RGBA8 rounding, while checking both
                // the base level and the spread instead of assuming the old tint's contrast.
                val referenceBase = expected(60)
                assertEquals("Gray background", referenceBase, base, .026f)
                assertEquals("Stripe center", expected(0) - referenceBase, center, .025f)
                assertEquals("Soft edge", expected(16) - referenceBase, halo, .025f)
                assertTrue("Missing stripe or blur ($halo, $center)", halo > 0f && halo < center)
            } else {
                assertEquals(0f, center, .01f)
                assertEquals(0f, halo, .01f)
            }
        }
        checkStripe(true)
        rule.runOnIdle { dark.value = false }
        checkStripe(true)
        rule.runOnIdle { blur.value = false }
        checkStripe(false)
    }

    @Test fun menuOutlineFadesInAndFollowsTheOutlineSetting() {
        val outline = mutableStateOf(true)
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread {
            rule.activity.setContent {
                CouiOpen17Theme(dark = true, effects = CouiOpen17Effects(outline = outline.value)) {
                    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black) }) {
                        CouiOpen17Popup(show = true, onDismissRequest = {}) {
                            Box(Modifier.height(160.dp).testTag("edgeSample").fillMaxSize())
                        }
                    }
                }
            }
        }
        // Attach the material at alpha zero before advancing the enter animation.
        rule.waitForIdle()
        rule.mainClock.advanceTimeByFrame()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = true
        fun edgeContrast(): Float {
            val pixels = rule.onNodeWithTag("edgeSample").captureToImage().toPixelMap()
            val x = pixels.width / 2
            val depth = with(rule.density) { 3.dp.roundToPx() }
            val peak = (0 until depth).maxOf { y ->
                maxOf(pixels[x, y].red, pixels[x, pixels.height - 1 - y].red)
            }
            return peak - pixels[x, pixels.height / 2].red
        }
        assertTrue("No highlight after entering", edgeContrast() > .08f)
        rule.runOnIdle { outline.value = false }
        assertEquals(0f, edgeContrast(), .015f)
        rule.runOnIdle { outline.value = true }
        assertTrue("No highlight after re-enabling", edgeContrast() > .08f)
    }

    @Test fun pressingAnEmptyDarkMenuLightsTheSurfaceWithoutARowMask() {
        val blur = mutableStateOf(true)
        rule.runOnUiThread {
            rule.activity.setContent {
                CouiOpen17Theme(dark = true, effects = CouiOpen17Effects(outline = false, backgroundBlur = blur.value)) {
                    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black) }) {
                        CouiOpen17Popup(show = true, onDismissRequest = {}) {
                            Box(Modifier.height(160.dp).testTag("spotlight").fillMaxSize())
                        }
                    }
                }
            }
        }
        val panel = rule.onNodeWithTag("spotlight")
        fun centerRed(): Float {
            val pixels = panel.captureToImage().toPixelMap()
            return pixels[pixels.width / 2, pixels.height / 2].red
        }
        // The first frame may still show the solid fallback while the new window attaches.
        // Start measuring the press only once the black SDR background is actually sampled.
        rule.waitUntil(3000) { centerRed() in 0.035f..0.078f }
        val resting = centerRed()
        // AndroidView uses a real-time SpringAnimation independent of the Compose clock.
        panel.performTouchInput { down(center) }
        try {
            rule.waitUntil(timeoutMillis = 3000) { centerRed() - resting > .05f }
            rule.runOnIdle { blur.value = false }
            // Settings .301 uses #333333 for an unblurred dark menu.
            val solid = 0x33 / 255f
            rule.waitUntil(3000) { kotlin.math.abs(centerRed() - solid) < .01f }
            rule.runOnIdle { blur.value = true }
            // Do not mistake the solid frame for the restored press light.
            rule.waitUntil(3000) {
                val lit = centerRed()
                lit > .135f && kotlin.math.abs(lit - solid) > .01f
            }
        } finally {
            panel.performTouchInput { cancel() }
        }
        rule.waitUntil(timeoutMillis = 3000) { centerRed() - resting < .01f }
    }

    @Test fun openMenuSurvivesEffectChangesAndCancellationWithLargeText() {
        val effects = mutableStateOf(CouiOpen17Effects())
        val chosen = mutableStateOf(0)
        var count = 0
        rule.runOnUiThread {
            rule.activity.setContent {
                val density = Density(LocalDensity.current.density, fontScale = 2f)
                CompositionLocalProvider(LocalDensity provides density) {
                    CouiOpen17Theme(dark = true, effects = effects.value) {
                        CouiOpen17DropdownPreference("颜色", listOf("灰", "绿", "橙"), chosen.value) {
                            chosen.value = it
                            count++
                        }
                    }
                }
            }
        }
        rule.onNodeWithText("颜色").performClick()
        val green = rule.onNodeWithText("绿")
        green.assertIsDisplayed()
        // The standard vertical menu uses a 40 dp minimum and two separately
        // rounded 8 dp insets around the actual G5-scaled text layout.
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText("绿", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        val expectedHeight = with(rule.density) {
            maxOf(40.dp.roundToPx(), layouts.single().size.height + 2 * 8.dp.roundToPx())
        }
        assertEquals(expectedHeight, green.fetchSemanticsNode().size.height)
        green.performTouchInput {
            down(center)
            moveTo(center + Offset(width * .14f, 0f))
            cancel()
        }
        rule.runOnIdle {
            assertEquals(0, count)
            effects.value = CouiOpen17Effects(backgroundBlur = false, outline = false)
        }
        green.assertIsDisplayed().assertIsNotSelected()
        rule.runOnIdle { effects.value = CouiOpen17Effects() }
        green.assertIsDisplayed().performTouchInput { click() }
        rule.runOnIdle {
            assertEquals(1, chosen.value)
            assertEquals(1, count)
        }
    }

    @Test fun overflowingCouiMenuScrollsWithoutSelectingARow() {
        val labels = List(40) { "操作 $it" }
        var selected = -1
        rule.runOnUiThread {
            rule.activity.setContent {
                val kit = UiStyle.COUI.kit
                kit.Theme(dark = false, accent = Accent.Default) {
                    kit.ActionMenu(true, {}, labels) { selected = it }
                }
            }
        }
        val first = rule.onNodeWithText(labels.first())
        first.assertIsDisplayed()
        rule.onNode(hasScrollAction() and hasAnyDescendant(hasText(labels.first())))
            .performTouchInput { swipeUp() }
        first.assertIsNotDisplayed()
        rule.runOnIdle { assertEquals(-1, selected) }
        rule.onNodeWithText(labels.last()).performScrollTo().performTouchInput { click(center) }
        rule.runOnIdle { assertEquals(labels.lastIndex, selected) }
    }

}
