package com.mi.oruviax

import android.util.Log
import android.view.WindowInsets
import androidx.activity.compose.setContent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.isDebugInspectorInfoEnabled
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.core.view.allViews
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.couiopen17.CouiOpen17Scaffold
import com.mi.couiopen17.CouiOpen17Theme
import com.mi.couiopen17.rememberCouiOpen17PageScroll
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class AppBarBlurTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun measuredOverlayFollowsTitleInBothThemes() = measure(builtin = false)

    @Test fun builtinOverlayHasTheSameGeometryAndFade() = measure(builtin = true)

    private fun measure(builtin: Boolean) {
        val inspector = isDebugInspectorInfoEnabled
        try {
            isDebugInspectorInfoEnabled = true
            checkOverlay(builtin)
        } finally {
            isDebugInspectorInfoEnabled = inspector
        }
    }

    private fun checkOverlay(builtin: Boolean) {
        val dispatcher = NestedScrollDispatcher()
        val child = object : NestedScrollConnection {}
        val detail = mutableStateOf(false)
        val dark = mutableStateOf(false)
        lateinit var list: ScrollState
        var barBottom = 0
        rule.runOnUiThread {
            rule.activity.setContent {
                // Exercise the built-in preview session without changing device settings.
                CompositionLocalProvider(LocalInspectionMode provides builtin) {
                    CouiOpen17Theme(dark = dark.value) {
                        val density = LocalDensity.current
                        val page = rememberCouiOpen17PageScroll()
                        SideEffect { list = page.content }
                        CouiOpen17Scaffold(
                            title = "关于", back = if (detail.value) ({}) else null, backLabel = "返回",
                            pageScroll = page,
                        ) { insets ->
                            val height = with(density) { insets.calculateTopPadding().roundToPx() }
                            SideEffect { barBottom = height }
                            Box(Modifier.fillMaxSize().nestedScroll(child, dispatcher).verticalScroll(page.content)) {
                                Spacer(Modifier.height(2000.dp))
                            }
                    }
                    }
                }
            }
        }
        val decor = rule.activity.window.decorView
        val status = rule.runOnIdle { decor.rootWindowInsets.getInsets(WindowInsets.Type.statusBars()).top }
        val density = rule.density
        fun px(dp: Int) = with(density) { dp.dp.roundToPx() }
        val overlay = rule.onNodeWithTag("couiAppBarBlur", useUnmergedTree = true)
        fun checkFrame(label: String, height: Int, top: Int, alpha: Float) {
            val node = overlay.fetchSemanticsNode()
            val y = node.positionInRoot.y.roundToInt()
            val native = rule.runOnIdle {
                decor.allViews.firstOrNull { it.javaClass.simpleName == "CouiOpen17AppBarBlurView" }?.alpha
            }
            if (builtin) check(native == null)
            val opacity = native ?: node.layoutInfo.getModifierInfo().asSequence()
                .mapNotNull { it.modifier as? InspectableValue }
                .first { it.nameFallback == "couiAppBarSample" }
                .inspectableElements.first { it.name == "alpha" }.value as Float
            Log.i("AppBarMetrics", "$label dark=${dark.value} native=${native != null} " +
                "bar=$barBottom y=$y h=${node.size.height} bottom=${y + node.size.height} alpha=$opacity")
            assertEquals(height, node.size.height)
            assertEquals(top, y)
            assertEquals(alpha, opacity, .0001f)
        }
        val fixed = status + px(52)
        val travel = px(116)
        val threshold = travel - px(52)
        val full = fixed + travel
        val half = 15 * density.density
        for (night in listOf(false, true)) {
            rule.runOnIdle { dark.value = night }
            overlay.assertDoesNotExist()
            val expanded = rule.runOnIdle { barBottom }
            var distance = 0f
            fun moveTo(target: Float) = rule.runOnIdle {
                val source = NestedScrollSource.UserInput
                val delta = Offset(0f, distance - target)
                val remaining = delta - dispatcher.dispatchPreScroll(delta, source)
                val consumed = Offset(0f, -list.dispatchRawDelta(-remaining.y))
                dispatcher.dispatchPostScroll(consumed, remaining - consumed, source)
                distance = target
            }
            moveTo(half)
            checkFrame("half", full, (-half).roundToInt(), .5f)
            val partial = (half * 2 * (57f / 105f)).roundToInt()
            moveTo(partial.toFloat())
            checkFrame("partial", full, -partial, partial / (half * 2))
            moveTo(half * 2)
            checkFrame("revealed", full, (-half * 2).roundToInt(), 1f)
            moveTo(px(30) + 1f)
            checkFrame("afterReveal", full, -px(30) - 1, 1f)
            moveTo(threshold - 1f)
            checkFrame("beforeExtension", full, 1 - threshold, 1f)
            moveTo(threshold.toFloat())
            checkFrame("extended", full + px(14), -threshold, 1f)
            moveTo(threshold + 10f)
            checkFrame("afterExtension", full + px(14), -threshold - 10, 1f)
            moveTo(full.toFloat())
            checkFrame("collapsed", full + px(14), -travel, 1f)
            assertEquals(fixed, barBottom)
            rule.runOnIdle { detail.value = true }
            checkFrame("detail", fixed, 0, 1f)
            rule.runOnIdle { detail.value = false }
            checkFrame("returned", full + px(14), -travel, 1f)
            moveTo(threshold - 1f)
            checkFrame("unextended", full, 1 - threshold, 1f)
            moveTo(0f)
            overlay.assertDoesNotExist()
            assertEquals(0, list.value)
            assertEquals(expanded, barBottom)
        }
    }
}
