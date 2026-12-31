package com.mi.oruviax

import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.ui.*
import com.mi.oruviax.ui.coui.CouiOpen17BottomBarHost
import com.mi.oruviax.ui.navigation.Page
import com.mi.oruviax.ui.season.SeasonDivision
import com.mi.oruviax.ui.season.SeasonEffects
import com.mi.oruviax.ui.season.SolarSeason
import com.mi.oruviax.ui.update.DownloadBar
import com.mi.oruviax.ui.update.UpdateStage
import com.mi.oruviax.ui.winter.BarSnowLayer
import com.mi.oruviax.ui.winter.WinterScene
import com.mi.oruviax.ui.winter.WinterState
import com.mi.uifoundation.snowSurface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WinterSceneTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun snowKeepsMovingThroughTheCoverAndDensityChangeWithoutLandingOnTheHiddenBar() {
        val state = WinterState()
        val bank = state.bank(Page.Main)
        val switching = mutableStateOf(false)
        val style = mutableStateOf(UiStyle.COUI)
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnUiThread {
                rule.activity.setContent {
                    CompositionLocalProvider(LocalDensity provides style.value.pageDensity(LocalDensity.current)) {
                        WinterScene(state, Page.Main, dark = true, switching = switching.value) {
                            BarSnowLayer(Page.Main, interactive = true) {
                                Box(Modifier.offset(12.dp, 240.dp).size(288.dp, 48.dp).snowSurface(capsule = false))
                            }
                        }
                    }
                }
            }
            fun advance() {
                rule.mainClock.advanceTimeBy(128)
                rule.waitForIdle()
            }
            advance()
            val field = state.field
            val flake = field.flakes.first()
            val width = rule.runOnIdle {
                check(bank.right > bank.left && field.count > 0)
                switching.value = true
                field.width
            }
            advance()
            rule.runOnIdle {
                flake.x = (bank.left + bank.right) / 2
                flake.y = bank.top - 2f
            }
            advance()
            val before = rule.runOnIdle {
                check(flake.y > bank.top) { "Snow stopped or landed on the outgoing bar" }
                style.value = UiStyle.MD3E
                flake.y / field.height
            }
            advance()
            val after = rule.runOnIdle {
                check(abs(field.width * .95f - width) < .01f)
                val y = flake.y / field.height
                check(y > before && y - before < .06f) { "Jump at density change: $before -> $y" }
                y
            }
            advance()
            rule.runOnIdle { check(flake.y / field.height > after) { "Snow stopped on entry" } }
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun allSeasonLayersKeepTheirWindowBoundsAndIdentityAcrossStyleTransitions() {
        val season = mutableStateOf(SolarSeason.Spring)
        val style = mutableStateOf(UiStyle.COUI)
        val transition = AppAppearanceTransitionState()
        lateinit var scope: CoroutineScope
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnUiThread {
                rule.activity.setContent {
                    scope = rememberCoroutineScope()
                    CompositionLocalProvider(LocalAppearance provides Appearance(style = style.value)) {
                        PageAppearance(
                            transition, Page.AppSettings, dark = true,
                            effects = SeasonEffects(SeasonDivision.None, null, null, season.value),
                            canGoBack = true,
                        ) { Box(Modifier.fillMaxSize()) }
                    }
                }
            }
            fun advance(ms: Long) {
                rule.mainClock.advanceTimeBy(ms)
                rule.waitForIdle()
            }
            for (item in SolarSeason.entries) {
                rule.runOnUiThread { season.value = item }
                advance(96)
                val tag = if (item == SolarSeason.Winter) "winterSnowfall" else "season${item.name}"
                val node = rule.onNodeWithTag(tag, useUnmergedTree = true)
                val initial = node.fetchSemanticsNode()
                val bounds = initial.boundsInRoot
                val next = if (style.value == UiStyle.COUI) UiStyle.MD3E else UiStyle.COUI
                rule.runOnUiThread { scope.launch { transition.change { style.value = next } } }
                for (ms in listOf(240L, 320L, 256L, 750L)) {
                    advance(ms)
                    val current = node.fetchSemanticsNode()
                    check(current.id == initial.id && current.boundsInRoot == bounds) {
                        "$tag was replaced or scaled with the page during transition"
                    }
                }
                advance(900)
                rule.runOnIdle { check(!transition.isChanging && style.value == next) }
            }
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun updateSnowTracksTheMovingCapsuleAndReturnsAfterDrag() {
        for (style in listOf(UiStyle.COUI, UiStyle.ORUVIA)) {
            val kit = style.kit
            val state = WinterState()
            val bank = state.bank(Page.Update)
            var clicks = 0
            rule.runOnUiThread {
                rule.activity.setContent {
                    CompositionLocalProvider(LocalAppearance provides Appearance(style = style)) {
                        kit.Theme(dark = true, accent = Accent.Default) {
                            WinterScene(state, Page.Update, dark = true, switching = false) {
                                BarSnowLayer(Page.Update, interactive = true) {
                                    kit.Frame(title = "Update", back = null, action = {}, bottom = {
                                        kit.DownloadBar(UpdateStage.Available, 0, 0L, null,
                                            download = { clicks++ }, install = { error("Unexpected install") })
                                    }) { Box(Modifier.fillMaxSize()) }
                                }
                            }
                        }
                    }
                }
            }
            val d = rule.density.density
            val label = rule.onNodeWithText(rule.activity.getString(R.string.download), useUnmergedTree = true)
            fun labelCenter() = label.fetchSemanticsNode().boundsInRoot.center
            fun snowCenter() = rule.runOnIdle {
                Offset((bank.left + bank.right) * .5f * d, (bank.top + bank.corner) * d)
            }
            val start = labelCenter()
            val initial = snowCenter()
            check((initial - start).getDistance() < d)
            rule.activity.accessShot("update-rest-" + style.name)
            // Keep the pointer down while the Choreographer-driven springs reach their target.
            rule.onRoot().performTouchInput {
                down(start)
                moveTo(start + Offset(85f, -220f) * d, delayMillis = 80L)
            }
            try {
                val settle = SystemClock.uptimeMillis() + 360L
                rule.waitUntil(3_000) { SystemClock.uptimeMillis() >= settle }
                val button = labelCenter()
                val snow = snowCenter()
                android.util.Log.i("WinterSceneTest", "$style button=$button snow=$snow rest=$initial")
                rule.activity.accessShot("update-drag-" + style.name)
                check(button.y < start.y - 3f * d && button.x > start.x + d) { "$style button stayed at $button from $start" }
                check((snow - button).getDistance() < d) { "$style button=$button snow=$snow rest=$initial" }
            } finally {
                rule.onRoot().performTouchInput { up() }
            }
            rule.waitUntil(3_000) { (snowCenter() - initial).getDistance() < .25f * d }
            check((labelCenter() - start).getDistance() < d && clicks == 0)
            rule.onNodeWithTag("updateAction").performTouchInput { click() }
            rule.runOnIdle { check(clicks == 1) }
        }
    }

    @Test fun pullingTheCouiBarShakesLooseSnowButPressAndStartupDoNot() {
        val state = WinterState()
        val bank = state.bank(Page.Main)
        val kit = UiStyle.COUI.kit
        var selected = -1
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnUiThread {
                rule.activity.setContent {
                    CompositionLocalProvider(LocalAppearance provides Appearance()) {
                        kit.Theme(dark = true, accent = Accent.Default) {
                            WinterScene(state, Page.Main, dark = true, switching = false) {
                                CouiOpen17BottomBarHost {
                                    BarSnowLayer(Page.Main, interactive = true) {
                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                                            kit.MainTabBar(MainTab.Home) { selected = it }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            fun advance(ms: Long) {
                rule.mainClock.advanceTimeBy(ms)
                rule.waitForIdle()
            }
            advance(640)
            val d = rule.density.density
            val start = rule.runOnIdle {
                check(bank.right > bank.left && !bank.playing)
                Offset((bank.left + (bank.right - bank.left) / 6f) * d, (bank.top + bank.corner) * d)
            }
            rule.onRoot().performTouchInput { down(start) }
            advance(192)
            rule.onRoot().performTouchInput { up() }
            advance(640)
            rule.runOnIdle {
                check(selected == MainTab.Features.ordinal && !bank.playing)
                selected = -1
            }
            // The COUI springs use Choreographer even when Compose's test clock is manual.
            // Deliver MOVE and UP in separate batches to allow real spring updates.
            val end = Offset((bank.right + 24f) * d, start.y)
            rule.onRoot().performTouchInput {
                down(start)
                moveTo(end, delayMillis = 55L)
            }
            fun expectFlight(direction: Int) {
                rule.waitUntil(3000) {
                    rule.mainClock.advanceTimeByFrame()
                    rule.runOnUiThread { bank.puffs.any { it.chunk && it.life > 0f && it.vx * direction > 0f } }
                }
                rule.runOnIdle {
                    val chunks = bank.puffs.filter { it.chunk && it.life > 0f }
                    val gaps = (0..bank.lastIndex).count { bank.depthAt(it) == 0f }
                    check(gaps > 2 && bank.balls.isEmpty() && bank.held == null)
                    android.util.Log.i("WinterSceneTest", "direction=$direction chunks=${chunks.size} gaps=$gaps vx=${chunks.first().vx}")
                }
            }
            try {
                expectFlight(-1)
                // Let the drag springs settle and replace detached snow before testing
                // only the return spring. UP is outside every tab but still a real release.
                val settle = SystemClock.uptimeMillis() + 400L
                rule.waitUntil(3000) {
                    rule.mainClock.advanceTimeByFrame()
                    SystemClock.uptimeMillis() >= settle && rule.runOnUiThread { !bank.playing }
                }
                rule.runOnIdle {
                    for (i in 0..bank.lastIndex) bank.land(bank.xAt(i), bank.top - 20f, bank.top + 30f, 3f)
                }
                advance(64)
                rule.runOnIdle { check(!bank.playing) }
            } finally {
                rule.onRoot().performTouchInput { up() }
            }
            expectFlight(1)
            advance(2200)
            rule.runOnIdle {
                check(selected == -1 && !bank.playing && bank.balls.isEmpty())
            }
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun focusablePopupAndDialogLeaveTheSnowClockRunning() {
        val state = WinterState()
        val window = mutableStateOf(0)
        var focused = true
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnUiThread {
                rule.activity.setContent {
                    focused = LocalWindowInfo.current.isWindowFocused
                    WinterScene(state, Page.Main, dark = true, switching = false) {
                        when (window.value) {
                            1 -> Popup(properties = PopupProperties(focusable = true)) {
                                Box(Modifier.size(90.dp))
                            }
                            2 -> Dialog(onDismissRequest = {}) { Box(Modifier.size(90.dp)) }
                        }
                    }
                }
            }
            fun advance() {
                rule.mainClock.advanceTimeBy(128)
                rule.waitForIdle()
            }
            advance()
            for (type in listOf(1, 2)) {
                rule.runOnUiThread { window.value = type }
                advance()
                rule.waitUntil(5000) {
                    rule.mainClock.advanceTimeByFrame()
                    !focused
                }
                val y = rule.runOnIdle { state.field.flakes.first().y }
                advance()
                rule.runOnIdle {
                    check(!focused && state.field.flakes.first().y != y) { "Snow stopped under window $type" }
                    window.value = 0
                }
                advance()
                rule.waitUntil(5000) {
                    rule.mainClock.advanceTimeByFrame()
                    focused
                }
            }
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun aFastSwipeSweepsInEitherDirectionButASlowSwipeRolls() {
        val state = WinterState()
        val bank = state.bank(Page.Main)
        rule.runOnUiThread {
            rule.activity.setContent {
                WinterScene(state, Page.Main, dark = true, switching = false) {
                    BarSnowLayer(Page.Main, interactive = true) {
                        Box(Modifier.offset(12.dp, 240.dp).size(288.dp, 48.dp).snowSurface(capsule = false))
                    }
                }
            }
        }
        val d = rule.density.density
        fun point(x: Float) = Offset(x * d, 237f * d)
        for (dir in listOf(1, -1)) {
            rule.onRoot().performTouchInput {
                if (dir == 1) {
                    // An ordinary brisk pass at ~550 dp/s, below the old threshold.
                    swipe(point(63f), point(245f), 330L)
                } else {
                    // Pass the old decision point slowly, then accelerate.
                    down(point(245f))
                    moveTo(point(234f), delayMillis = 36L)
                    moveTo(point(218f), delayMillis = 55L)
                    moveTo(point(183f), delayMillis = 23L)
                    moveTo(point(63f), delayMillis = 65L)
                    up()
                }
            }
            rule.runOnIdle {
                check(bank.balls.isEmpty() && bank.held == null)
                check(bank.puffs.any { it.life > 0f && it.vx * dir > 0f && it.vy < 0f })
                check(bank.base(154f) - bank.surface(154f) < .1f)
                repeat(100) { bank.step(.016f, state.field.height) }
                for (i in 0..bank.lastIndex) bank.land(bank.xAt(i), 210f, 260f, 3f)
            }
        }
        rule.onRoot().performTouchInput { swipe(point(70f), point(205f), 500L) }
        rule.runOnIdle { check(bank.balls.size == 1 && bank.held == null) }
    }

    @Test fun coveredBarKeepsLocalCoordinatesAndOnlyActivePageCollectsGestures() {
        val state = WinterState()
        val main = state.bank(Page.Main)
        val update = state.bank(Page.Update)
        val covered = mutableStateOf(true)
        rule.runOnUiThread {
            rule.activity.setContent {
                val page = if (covered.value) Page.Update else Page.Main
                WinterScene(state, page, dark = true, switching = false) {
                    for (route in listOf(Page.Main, Page.Update)) {
                        val active = route == page
                        Box(Modifier.fillMaxSize().graphicsLayer {
                            translationY = if (active) 0f else size.height
                            scaleX = if (active) 1f else .8f
                        }) {
                            BarSnowLayer(route, interactive = active) {
                                Box(Modifier.offset(60.dp, 130.dp)) {
                                    Box(Modifier.size(120.dp, 36.dp).snowSurface(capsule = true))
                                }
                            }
                        }
                    }
                }
            }
        }
        fun roll() {
            val d = rule.density.density
            rule.onRoot().performTouchInput {
                swipe(Offset(90f * d, 127f * d), Offset(150f * d, 127f * d), durationMillis = 400L)
            }
        }
        rule.runOnIdle {
            check(abs(main.top - 130f) < 1f && abs(main.left - 60f) < 1f)
            check(main.top == update.top && main.right == update.right)
        }
        roll()
        rule.runOnIdle {
            check(main.balls.isEmpty() && update.balls.size == 1)
            covered.value = false
        }
        roll()
        rule.runOnIdle {
            check(main.balls.size == 1 && update.balls.size == 1)
            check(main.top == update.top && main.left == update.left)
        }
    }

    @Test fun snowFollowsTheVisibleBarAndLeavesTheButtonsClickable() {
        for (appearance in listOf(
            Appearance(), Appearance(barMode = BarMode.LiquidGlass),
            Appearance(barMode = BarMode.Standard), Appearance(style = UiStyle.MD3E),
            Appearance(style = UiStyle.MD3E, materialFloating = true), Appearance(barMode = BarMode.Off),
        )) {
            val kit = appearance.style.kit
            val state = WinterState()
            var selected: UiStyle? = null
            rule.runOnUiThread {
                rule.activity.setContent {
                    CompositionLocalProvider(LocalAppearance provides appearance) {
                        kit.Theme(dark = true, accent = Accent.Default) {
                            WinterScene(state, Page.Main, dark = true, switching = false) {
                                BarSnowLayer(Page.Main, interactive = true) {
                                    kit.Frame(title = "Test", back = null, action = {}, bottom = {
                                        kit.StyleBar(appearance.style) { selected = it }
                                    }) { Box(Modifier.fillMaxSize()) }
                                }
                            }
                        }
                    }
                }
            }
            val bank = rule.runOnIdle { state.bank(Page.Main) }
            if (!appearance.barVisible) {
                check(bank.right == 0f)
                continue
            }
            check(bank.right > bank.left && bank.top > state.field.height / 2) { "Missing bar for $appearance" }
            check((bank.base(bank.left) > bank.top) == appearance.floatingBar) { "Wrong arc for $appearance" }
            val scale = rule.density.density
            fun point(x: Float) = Offset((bank.left + (bank.right - bank.left) * x) * scale, (bank.top - 3) * scale)
            rule.onRoot().performTouchInput { swipe(point(.25f), point(.65f), durationMillis = 400L) }
            rule.runOnIdle {
                // Compose cancels infinite frame loops in tests. Let a batched swipe
                // coast for a few frames before touching the same ball again.
                repeat(5) { bank.step(.016f, state.field.height, state.field.width) }
                check(bank.balls.size == 1 && bank.held == null && selected == null) { "Roll failed for $appearance" }
            }
            val ball = bank.balls.single()
            val radius = ball.radius
            val center = Offset(ball.x * scale, ball.y * scale)
            val goal = point(.70f).x
            rule.onRoot().performTouchInput {
                down(center)
                moveTo(center.copy(x = goal), delayMillis = 64L)
            }
            rule.runOnIdle {
                bank.step(.032f, state.field.height, state.field.width)
                check(bank.held === ball && ball.x * scale > center.x && ball.x * scale < goal)
                repeat(5) { bank.step(.016f, state.field.height, state.field.width) }
            }
            rule.onRoot().performTouchInput { up() }
            rule.runOnIdle {
                check(bank.held == null && bank.balls.single() === ball && ball.radius > radius && ball.vx > 0f) {
                    "Expected continued rolling with inertia for $appearance, r=$radius -> ${ball.radius}, vx=${ball.vx}"
                }
            }
            val next = UiStyle.entries.first { it != appearance.style }
            rule.onNode(hasText(next.name) or hasContentDescription(next.name)).performTouchInput { click() }
            rule.runOnIdle { check(selected == next) { "Tap blocked for $appearance" } }
        }
    }
}
