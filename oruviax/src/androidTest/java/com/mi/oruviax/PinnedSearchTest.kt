package com.mi.oruviax

import android.util.Log
import android.view.WindowInsets
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.view.allViews
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.couiopen17.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class PinnedSearchTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    @Test fun builtin() = checkHeader(true)
    @Test fun automatic() = checkHeader(false)
    @Test fun hybridBuiltin() = checkHeader(true, CouiOpen17ToolbarMaterial.BottomBar)
    @Test fun hybridAutomatic() = checkHeader(false, CouiOpen17ToolbarMaterial.BottomBar)

    private fun checkHeader(
        builtin: Boolean,
        material: CouiOpen17ToolbarMaterial = CouiOpen17ToolbarMaterial.Default,
    ) {
        val hybrid = material == CouiOpen17ToolbarMaterial.BottomBar
        val dispatcher = NestedScrollDispatcher()
        val child = object : NestedScrollConnection {}
        val dark = mutableStateOf(true)
        val blur = mutableStateOf(true)
        val field = TextFieldState()
        lateinit var scroll: CouiOpen17PageScroll
        lateinit var sample: GraphicsLayer
        rule.runOnUiThread {
            rule.activity.setContent {
                CompositionLocalProvider(LocalInspectionMode provides builtin) {
                    CouiOpen17Theme(dark.value, effects = CouiOpen17Effects(backgroundBlur = blur.value)) {
                        scroll = rememberCouiOpen17PageScroll()
                        // Only record the synthetic test pattern in the built-in path.
                        val capture = if (!builtin) Modifier else {
                            sample = rememberGraphicsLayer()
                            Modifier.drawWithContent {
                                sample.record { this@drawWithContent.drawContent() }
                                drawLayer(sample)
                            }
                        }
                        CouiOpen17Scaffold("功能", null, "", modifier = capture,
                            pageScroll = scroll, searchEditing = field.text.isNotEmpty(),
                            search = {
                                CouiOpen17SearchBar(field, "", "Clear", Modifier.testTag("probe"),
                                    homeScroll = scroll, material = material)
                            },
                        ) {
                            Box(Modifier.fillMaxSize().nestedScroll(child, dispatcher)
                                .verticalScroll(scroll.content)) {
                                Box(Modifier.fillMaxWidth().height(1800.dp).drawBehind {
                                    drawRect(Color.Black)
                                    val mid = size.width.toInt() / 2
                                    for (x in mid - 96..mid + 96 step 8) {
                                        drawRect(Color.White, Offset(x.toFloat(), 0f), Size(4f, size.height))
                                    }
                                })
                            }
                        }
                    }
                }
            }
        }
        val decor = rule.activity.window.decorView
        val top = rule.runOnIdle { decor.rootWindowInsets.getInsets(WindowInsets.Type.statusBars()).top }
        fun px(dp: Int) = with(rule.density) { dp.dp.roundToPx() }
        val overlay = rule.onNodeWithTag("couiAppBarBlur", true)
        val probe = rule.onNodeWithTag("probe", true)
        val expanded = px(116)
        val travel = expanded - px(52)
        fun drag(by: Int) = rule.runOnIdle {
            val source = NestedScrollSource.UserInput
            val delta = Offset(0f, -by.toFloat())
            val consumed = dispatcher.dispatchPreScroll(delta, source)
            dispatcher.dispatchPostScroll(Offset.Zero, delta - consumed, source)
        }
        fun checkFrame(distance: Int, firstLift: Boolean = false) {
            rule.waitForIdle()
            val node = probe.fetchSemanticsNode()
            val y = node.positionInRoot.y.roundToInt()
            val hasOverlay = distance > 0 && blur.value
            val height = if (hasOverlay) overlay.fetchSemanticsNode().size.height else 0
            val (native, elevations) = rule.runOnIdle {
                val views = decor.allViews.toList()
                val capsules = views.filter { it.javaClass.simpleName in
                    setOf("ChromeNativeGlassView", "ChromeBuiltinMaterialView") && it.height == px(40) }
                views.any { it.javaClass.simpleName == "CouiOpen17AppBarBlurView" } to capsules.map { it.elevation }
            }
            Log.i("SearchBackdrop", "pin material=$material builtin=$builtin dark=${dark.value} native=$native " +
                "distance=$distance editorTop=$y h=${node.size.height} gradient=$height z=$elevations")
            assertEquals(top + expanded - distance, y)
            assertEquals(px(52), node.size.height)
            if (builtin) assertFalse(native)
            if (blur.value) {
                assertEquals(if (field.text.isEmpty()) 1 else 2, elevations.size)
                val z = if (!firstLift && distance * 2 > travel) {
                    px(16) * distance.coerceAtMost(travel).toFloat() / travel
                } else 0f
                for (elevation in elevations) assertEquals(z, elevation, .01f)
            }
            if (hasOverlay) {
                assertEquals(-distance, overlay.fetchSemanticsNode().positionInRoot.y.roundToInt())
                assertEquals(top + expanded + px(52) + if (distance >= travel) px(14) else 0, height)
            } else overlay.assertDoesNotExist()
        }
        fun contrast(): Int {
            val image = runBlocking { sample.toImageBitmap() }.toPixelMap()
            val y = probe.fetchSemanticsNode().positionInRoot.y.roundToInt() + px(26)
            val middle = image.width / 2
            val red = (middle - 36..middle + 36).map { (image[it, y].red * 255f).roundToInt() }
            Log.i("SearchBackdrop", "pattern y=$y red=${red.min()}..${red.max()}")
            assertTrue("red mean ${red.average()} at y=$y", red.average() in 40.0..70.0)
            return red.max() - red.min()
        }
        fun checkSpotlight(cancel: Boolean) {
            val node = probe.fetchSemanticsNode()
            val x = if (cancel) node.size.width - px(26) else node.size.width * 2 / 3
            val y = node.positionInRoot.y.roundToInt() + px(26)
            fun red() = runBlocking {
                (sample.toImageBitmap().toPixelMap()[x, y].red * 255f).roundToInt()
            }
            val rest = red()
            probe.performTouchInput { down(Offset(x.toFloat(), center.y)) }
            try {
                // The press spring runs on Android's Choreographer, outside the Compose clock.
                android.os.SystemClock.sleep(160)
                rule.waitForIdle()
                val lit = red()
                Log.i("SearchBackdrop", "press cancel=$cancel rest=$rest lit=$lit")
                assertTrue("no spotlight at $x,$y: $rest -> $lit", lit > rest + 2)
            } finally {
                probe.performTouchInput { cancel() }
            }
            // A Compose idle frame may still contain the platform release spring.
            // Verify that it goes away before measuring the moving glass.
            rule.waitUntil(3000) { kotlin.math.abs(red() - rest) <= 2 }
            Log.i("SearchBackdrop", "released cancel=$cancel rest=$rest actual=${red()}")
        }
        for (night in listOf(true, false)) {
            rule.runOnIdle { dark.value = night }
            checkFrame(0)
            val samplePattern = builtin && night
            if (samplePattern) {
                val expanded = contrast()
                // With ONextBox glass the capsule already blurs the 4 px stripes
                // before the header overlay appears.
                assertTrue(if (hybrid) expanded < 12 else expanded > 40)
            }
            if (samplePattern) checkSpotlight(false)
            val half = px(15)
            drag(half)
            checkFrame(half)
            if (samplePattern) {
                // First display-list handoff can race the editor on a cold frame.
                repeat(3) { attempt ->
                    if (attempt != 0) {
                        drag(-half)
                        checkFrame(0)
                        drag(half)
                        checkFrame(half)
                    }
                    val fading = contrast()
                    assertTrue("capsule contrast $fading on pass $attempt",
                        if (hybrid) fading < 12 else fading in 12..40)
                }
            }
            drag(travel / 2 - half)
            checkFrame(travel / 2)
            rule.runOnIdle { field.setTextAndPlaceCursorAtEnd("q") }
            checkFrame(expanded)
            if (samplePattern) checkSpotlight(true)
            rule.runOnIdle { field.clearText() }
            checkFrame(0)
            drag(travel / 2 + 1)
            // The old no-shadow flag applies at the first pixel above half.
            // A repeated draw of that pixel cannot advance it a second time.
            checkFrame(travel / 2 + 1, firstLift = true)
            checkFrame(travel / 2 + 1, firstLift = true)
            drag(1)
            checkFrame(travel / 2 + 2)
            drag(travel - 3 - travel / 2)
            checkFrame(travel - 1)
            drag(1)
            checkFrame(travel)
            rule.runOnIdle { field.setTextAndPlaceCursorAtEnd("q") }
            checkFrame(expanded)
            rule.runOnIdle { field.clearText() }
            checkFrame(travel)
            if (samplePattern) assertTrue(contrast() < 12)
            rule.runOnIdle { scroll.content.dispatchRawDelta(80f) }
            checkFrame(travel)
            rule.runOnIdle { field.setTextAndPlaceCursorAtEnd("q") }
            checkFrame(expanded)
            rule.runOnIdle { field.clearText() }
            checkFrame(travel)
            assertEquals(80, scroll.content.value)
            rule.runOnIdle { scroll.content.dispatchRawDelta(-80f) }
            drag(-travel)
            checkFrame(0)
            rule.runOnIdle { field.setTextAndPlaceCursorAtEnd("q") }
            checkFrame(expanded)
            drag(-travel)
            checkFrame(expanded)
            rule.runOnIdle { blur.value = false }
            checkFrame(expanded)
            rule.runOnIdle { field.clearText() }
            checkFrame(0)
            rule.runOnIdle { blur.value = true }
        }
        rule.mainClock.autoAdvance = false
        try {
            // Reverse while the header, result panel and capsule still have
            // different velocities. Never turn a cancelled edit into a pin.
            repeat(2) {
                rule.runOnUiThread { field.setTextAndPlaceCursorAtEnd("q") }
                rule.mainClock.advanceTimeBy(160)
                rule.runOnUiThread { field.clearText() }
                rule.mainClock.advanceTimeBy(48)
            }
        } finally {
            rule.mainClock.autoAdvance = true
        }
        checkFrame(0)
    }
}
