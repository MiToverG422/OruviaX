package com.mi.oruviax

import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.ViewGroup
import androidx.activity.BackEventCompat
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.ui.Appearance
import com.mi.oruviax.ui.AppearanceStore
import com.mi.oruviax.ui.BarMode
import com.mi.oruviax.ui.LocalDeskStorage
import com.mi.oruviax.ui.Mode
import com.mi.oruviax.ui.OruviaX
import com.mi.oruviax.ui.UiStyle
import com.mi.oruviax.ui.season.SeasonSettings
import com.mi.oruviax.ui.update.UpdateSession
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BottomRouteTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val bar get() = rule.onNodeWithTag("mainBottomRouteLayer", useUnmergedTree = true)
    private val entry get() = rule.onNodeWithTag("homeDeviceDetails")
    private val details get() = rule.onNodeWithTag("deviceDetails")

    private fun openHome(appearance: Appearance) {
        // Exercise the actual navigation host without changing the user's appearance
        // or racing the replacement of the activity's window on a style switch.
        val activity = rule.activity
        val prefs = activity.getSharedPreferences("route_test_appearance", Context.MODE_PRIVATE)
        val store = AppearanceStore(prefs).apply { save(appearance) }
        val updates by activity.viewModels<UpdateSession>()
        val desk = defaultTestDesk(activity)
        rule.runOnUiThread {
            activity.setContent {
                CompositionLocalProvider(LocalDeskStorage provides desk) { OruviaX(activity.window, updates, store) }
            }
        }
        rule.waitForIdle()
        entry.scrollAboveBar(rule).assertIsDisplayed()
    }

    private fun startOnHome(appearance: Appearance = Appearance()): Rect {
        openHome(appearance)
        return bar.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
    }

    // Compose traverses the unmerged children in drawing order. Bounds alone cannot
    // detect a correctly moving bar that is painted over the incoming page.
    private fun assertPageOrder(inline: Boolean = false, homeMounted: Boolean = true) {
        val markers = buildList {
            if (homeMounted) add("mainPages")
            if (!inline) add("mainBottomRouteLayer")
            add("deviceDetails")
        }
        val drawn = rule.onAllNodes(markers.map(::hasTestTag).reduce { a, b -> a or b },
            useUnmergedTree = true).fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag] }
        check(drawn == markers) { "Expected back to front $markers, got $drawn" }
    }

    private fun partialTop(rest: Rect): Float {
        assertPageOrder()
        val moving = bar.fetchSemanticsNode().boundsInRoot
        check(moving.height > 0f && moving.top > rest.top + 1f && moving.top < rest.bottom - 1f) {
            "Expected the bar between home and the bottom edge, home=$rest current=$moving"
        }
        return moving.top
    }

    private fun checkDetails() {
        details.assertIsDisplayed()
        bar.assertExists().assertIsNotDisplayed()
        assertPageOrder(homeMounted = false)
    }

    private fun checkHome(rest: Rect) {
        entry.assertIsDisplayed()
        details.assertDoesNotExist()
        val current = bar.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        check((rest.center - current.center).getDistance() < 2f) { "Bar moved from $rest to $current" }
    }

    private fun duringMotion(rest: Rect, start: () -> Unit, interrupt: () -> Unit = {}) {
        rule.mainClock.autoAdvance = false
        try {
            start()
            // Sample the 360 ms route motion after composition but before either endpoint.
            rule.mainClock.advanceTimeBy(128)
            partialTop(rest)
            interrupt()
        } finally {
            rule.mainClock.autoAdvance = true
        }
        rule.waitForIdle()
    }

    @Test fun homeBarSlidesOutOnOpenAndBackInOnToolbarReturn() = verifyRoundTrip(Appearance())

    @Test fun liquidGlassStaysBehindDetails() = verifyRoundTrip(Appearance(barMode = BarMode.LiquidGlass))

    @Test fun standardBarStaysBehindDetails() = verifyRoundTrip(Appearance(barMode = BarMode.Standard))

    @Test fun materialFloatingBarStaysBehindDetails() =
        verifyRoundTrip(Appearance(style = UiStyle.MD3E, materialFloating = true))

    private fun verifyRoundTrip(appearance: Appearance) {
        val rest = startOnHome(appearance)
        duringMotion(rest, start = { entry.performClick() })
        checkDetails()
        duringMotion(rest, start = { rule.onNodeWithContentDescription("返回").performClick() })
        checkHome(rest)
    }

    @Test fun materialShortBarRemainsInsideTheCoveredHomePage() {
        openHome(Appearance(style = UiStyle.MD3E))
        bar.assertDoesNotExist()
        repeat(2) { step ->
            rule.mainClock.autoAdvance = false
            try {
                if (step == 0) entry.performClick()
                else rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
                rule.mainClock.advanceTimeBy(128)
                bar.assertDoesNotExist()
                assertPageOrder(inline = true)
            } finally {
                rule.mainClock.autoAdvance = true
            }
            rule.waitForIdle()
        }
        entry.assertIsDisplayed()
    }

    @Test fun backDuringMaterialEntryRestoresTheSameBottomBar() {
        val rest = startOnHome(Appearance(style = UiStyle.MD3E, materialFloating = true))
        duringMotion(rest, start = { entry.performClick() }, interrupt = {
            details.assertExists()
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        })
        checkHome(rest)
    }

    @Test fun couiWithoutPreviewStaysPutUntilBackIsCommitted() =
        verifyNoPreview(Appearance(predictiveBack = false))

    @Test fun materialWithoutPreviewStaysPutUntilBackIsCommitted() =
        verifyNoPreview(Appearance(style = UiStyle.MD3E, materialFloating = true, predictiveBack = false))

    private fun verifyNoPreview(appearance: Appearance) {
        val rest = startOnHome(appearance)
        entry.performClick()
        checkDetails()
        val before = details.fetchSemanticsNode().boundsInRoot
        val dispatcher = rule.activity.onBackPressedDispatcher
        for (commit in listOf(false, true)) {
            rule.runOnIdle { dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 700f, 0f, 0)) }
            rule.runOnIdle { dispatcher.dispatchOnBackProgressed(BackEventCompat(600f, 720f, .66f, 0)) }
            checkDetails()
            rule.onNodeWithTag("mainPages", useUnmergedTree = true).assertDoesNotExist()
            check(details.fetchSemanticsNode().boundsInRoot == before)
            if (commit) {
                rule.runOnIdle { dispatcher.onBackPressed() }
                checkHome(rest)
            } else {
                rule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
                checkDetails()
            }
        }
    }

    private fun showFeatureGrid(appearance: Appearance = Appearance()): Rect {
        val rest = startOnHome(appearance)
        // The tab intentionally ignores activation during the 420 ms bar reveal.
        rule.mainClock.advanceTimeBy(512)
        rule.onNodeWithContentDescription("功能").performClick()
        rule.onNodeWithTag("mainFeature-Display").assertIsDisplayed()
        return rest
    }

    private fun openDisplay() {
        val bounds = rule.onNodeWithTag("mainFeature-Display").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        rule.onRoot().performTouchInput { click(bounds.center) }
        rule.onNodeWithText("界面样式").assertIsDisplayed()
    }

    private fun back() = rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }

    @Test fun restoringAFeatureKeepsItsGridSourceBelowTheClosingWindow() {
        val activity = rule.activity
        val prefs = activity.getSharedPreferences("route_test_appearance", Context.MODE_PRIVATE)
        val store = AppearanceStore(prefs).apply { save(Appearance()) }
        val updates by activity.viewModels<UpdateSession>()
        rule.runOnUiThread { activity.findViewById<ViewGroup>(android.R.id.content).removeAllViews() }
        val restoration = StateRestorationTester(rule)
        val desk = defaultTestDesk(activity)
        restoration.setContent {
            CompositionLocalProvider(LocalDeskStorage provides desk) { OruviaX(activity.window, updates, store) }
        }
        rule.mainClock.advanceTimeBy(512)
        rule.onNodeWithContentDescription("功能").performClick()
        val tile = rule.onNodeWithTag("mainFeature-Display")
        val original = tile.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        openDisplay()
        restoration.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("界面样式").assertIsDisplayed()
        rule.mainClock.autoAdvance = false
        try {
            back()
            rule.mainClock.advanceTimeBy(128)
            // An ordinary horizontal pop exposes Main's semantics immediately.
            tile.assertDoesNotExist()
            bar.assertIsDisplayed()
        } finally {
            rule.mainClock.autoAdvance = true
        }
        val restored = tile.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        check((restored.center - original.center).getDistance() < 2f)
    }

    @Test fun inPageSwipeCanCancelThenCommitFromAnIcon() {
        showFeatureGrid()
        openDisplay()
        val width = rule.onRoot().fetchSemanticsNode().boundsInRoot.width
        fun drag(fraction: Float) {
            rule.onRoot().performTouchInput { down(Offset(width * .1f, height * .68f)) }
            repeat(5) {
                rule.onRoot().performTouchInput { moveBy(Offset(width * fraction / 5, 0f), 32) }
                rule.mainClock.advanceTimeBy(32)
            }
            rule.onRoot().performTouchInput { up() }
        }
        drag(.12f)
        rule.onNodeWithText("界面样式").assertIsDisplayed()
        drag(.65f)
        rule.onNodeWithTag("mainFeature-Display").assertIsDisplayed()
        bar.assertIsDisplayed()
    }

    @Test fun secondBackWhileAFeatureIsClosingStaysOnTheGrid() {
        showFeatureGrid()
        openDisplay()
        rule.mainClock.autoAdvance = false
        try {
            back()
            rule.mainClock.advanceTimeBy(96)
            back()
        } finally {
            rule.mainClock.autoAdvance = true
        }
        rule.onNodeWithTag("mainFeature-Display").assertIsDisplayed()
        bar.assertIsDisplayed()
        // The same event after the last close must still belong to the pager.
        back()
        rule.onNodeWithTag("homeHero").assertIsDisplayed()
    }

    @Test fun lightFeatureGridReflowsIntoANarrowWindowAndBack() {
        val window = rule.activity.window
        val fullWidth = rule.onRoot().fetchSemanticsNode().boundsInRoot.width
        val originalWidth = window.attributes.width
        val originalHeight = window.attributes.height
        try {
            showFeatureGrid(Appearance(mode = Mode.Light))
            openDisplay()
            // Only resize the activity under test. Leave system split-screen
            // preferences and the user's other tasks untouched.
            rule.runOnUiThread { window.setLayout((fullWidth * .62f).toInt(), originalHeight) }
            rule.waitUntil(5_000) { window.decorView.width < fullWidth * .75f }
            back()
            val first = rule.onNodeWithTag("mainFeature-Display").assertIsDisplayed().fetchSemanticsNode()
            val third = rule.onNodeWithTag("mainFeature-AppSettings").assertIsDisplayed().fetchSemanticsNode()
            check(third.boundsInRoot.top > first.boundsInRoot.top)
            openDisplay()
            back()
            rule.onNodeWithTag("mainFeature-Display").assertIsDisplayed()
        } finally {
            rule.runOnUiThread { window.setLayout(originalWidth, originalHeight) }
        }
    }

    @Test fun darkLandscapeFeatureOpensAndReturns() {
        val original = rule.activity.requestedOrientation
        try {
            rule.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            rule.waitUntil(8_000) {
                rule.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            }
            showFeatureGrid(Appearance(mode = Mode.Dark))
            val viewport = rule.onRoot().fetchSemanticsNode().boundsInRoot
            check(viewport.width > viewport.height)
            val cell = rule.onNodeWithTag("mainFeature-Display").fetchSemanticsNode().boundsInRoot
            rule.onRoot().performTouchInput { click(cell.center) }
            // In landscape the preview fills the first screen of Display.
            rule.onNodeWithContentDescription(rule.activity.getString(R.string.appearance_preview)).assertIsDisplayed()
            rule.onNodeWithText("界面样式").performScrollTo().assertIsDisplayed()
            back()
            rule.onNodeWithTag("mainFeature-Display").assertIsDisplayed()
        } finally {
            rule.activityRule.scenario.onActivity { it.requestedOrientation = original }
        }
    }

    @Test fun dragFromAnIconDuringReturnMovesTheRealSearchHeaderWithoutOpeningAnotherPage() =
        checkSearchDragDuringReturn { update, _, _ -> update.center }

    @Test fun dragFromTheEmptyColumnDuringReturnMovesTheSearchHeader() =
        checkSearchDragDuringReturn { _, last, viewport ->
            Offset((last.right + viewport.right) * .5f, last.center.y)
        }

    @Test fun dragBelowTheGridDuringReturnMovesTheSearchHeader() =
        checkSearchDragDuringReturn { update, last, viewport ->
            Offset(update.center.x, (last.bottom + viewport.bottom) * .5f)
        }

    private fun checkSearchDragDuringReturn(startPoint: (Rect, Rect, Rect) -> Offset) {
        showFeatureGrid()
        val editor = rule.onNodeWithTag("mainFeatureSearch", useUnmergedTree = true)
        val expanded = editor.fetchSemanticsNode().positionInRoot.y
        val distance = with(rule.density) { 116.dp.roundToPx() - 52.dp.roundToPx() }
        val update = rule.onNodeWithTag("mainFeature-Update")
        val last = rule.onNodeWithTag("mainFeature-AppSettings").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val viewport = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val start = startPoint(update.assertIsDisplayed().fetchSemanticsNode().boundsInRoot, last, viewport)
        openDisplay()
        rule.mainClock.autoAdvance = false
        try {
            back()
            rule.mainClock.advanceTimeBy(112)
            rule.onRoot().performTouchInput {
                if (start.x > last.right || start.y > last.bottom) click(start)
                down(start)
                moveBy(Offset(0f, -distance * .3f), 50)
                moveBy(Offset(0f, -distance * .95f), 150)
            }
        } finally {
            rule.mainClock.autoAdvance = true
        }
        try {
            // Let the task land with the finger still down.
            val held = editor.fetchSemanticsNode().positionInRoot.y
            check(held < expanded - distance * .5f) { "Search did not follow the drag: $expanded → $held" }
            rule.onNodeWithTag("couiAppBarBlur", useUnmergedTree = true).assertExists()
        } finally {
            rule.onRoot().performTouchInput { advanceEventTime(200); up() }
        }
        update.assertIsDisplayed()
        val pinned = editor.fetchSemanticsNode().positionInRoot.y
        check(kotlin.math.abs(pinned - (expanded - distance)) <= 1f) { "Title did not settle at $pinned" }
        rule.onRoot().performTouchInput { swipe(center, Offset(center.x, height * .78f), 340) }
        val restored = editor.fetchSemanticsNode().positionInRoot.y
        check(kotlin.math.abs(restored - expanded) <= 1f) { "Search stayed at $restored instead of $expanded" }
    }

    @Test fun featureWindowScalesTheBarAndRestoresItAfterCancelAndCommit() {
        val rest = showFeatureGrid()
        val tile = rule.onNodeWithTag("mainFeature-Display")
        tile.performClick()
        val destination = rule.onNodeWithText("界面样式").assertIsDisplayed()
        bar.assertIsNotDisplayed()
        val dispatcher = rule.activity.onBackPressedDispatcher
        fun startGesture() {
            rule.runOnIdle { dispatcher.dispatchOnBackStarted(BackEventCompat(1f, 700f, 0f, 0)) }
            rule.runOnIdle { dispatcher.dispatchOnBackProgressed(BackEventCompat(360f, 760f, .58f, 0)) }
            val scaled = bar.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            check(scaled.width < rest.width && scaled.width > rest.width * .89f) {
                "Expected the bar to scale with the launcher, rest=$rest current=$scaled"
            }
        }
        startGesture()
        rule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        destination.assertIsDisplayed()
        bar.assertIsNotDisplayed()
        startGesture()
        rule.runOnIdle { dispatcher.onBackPressed() }
        tile.assertIsDisplayed()
        val current = bar.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        check((current.center - rest.center).getDistance() < 2f)
    }

    @Test fun realFeatureWindowsSwitchBeforeTheLastCloseFinishes() {
        val rest = showFeatureGrid()
        val points = listOf("Display", "Update", "AppSettings").associateWith { id ->
            rule.onNodeWithTag("mainFeature-$id").assertIsDisplayed().fetchSemanticsNode().boundsInRoot.center
        }
        fun tap(id: String) = rule.onRoot().performTouchInput { click(points.getValue(id)) }
        fun redirect(id: String) {
            back()
            rule.mainClock.advanceTimeBy(112)
            tap(id)
            rule.mainClock.advanceTimeBy(96)
        }
        tap("Display")
        rule.onNodeWithText("界面样式").assertIsDisplayed()
        rule.mainClock.autoAdvance = false
        try {
            redirect("Update")
            rule.onNodeWithContentDescription(rule.activity.getString(R.string.update_options)).assertExists()
            redirect("AppSettings")
            rule.onNodeWithText(rule.activity.getString(R.string.app_settings_general)).assertExists()
            redirect("Display")
            rule.onNodeWithText("界面样式").assertExists()
        } finally {
            rule.mainClock.autoAdvance = true
        }
        rule.onNodeWithText("界面样式").assertIsDisplayed()
        bar.assertIsNotDisplayed()
        back()
        rule.onNodeWithTag("mainFeature-Update").assertIsDisplayed()
        val end = bar.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        check((end.center - rest.center).getDistance() < 2f)
        back()
        rule.onNodeWithTag("homeHero").assertIsDisplayed()
    }

    @Test fun predictiveBackTracksProgressThenCancelsOrCommits() = verifyPreview(Appearance())

    @Test fun floatingBarLightDoesNotWaitForTheLastOpaqueFrame() {
        // A native outline can have the right elevation and still disappear
        // under a translucent RenderNode. Compare actual window pixels.
        val rest = startOnHome(Appearance(mode = Mode.Dark, flowBackground = false,
            seasons = SeasonSettings(enabled = false)))
        val samples = mutableListOf<String>()
        fun light(stage: String): Float {
            val box = rule.onNodeWithTag("standardBottomBarSurface", true).fetchSemanticsNode().boundsInRoot
            val pixels = rule.onRoot().captureToImage().toPixelMap()
            val x = box.center.x.toInt()
            fun row(dp: Float): Float {
                val y = (box.bottom + rule.density.density * dp).toInt()
                return (-12..12).map { pixels[x + it, y].red }.average().toFloat()
            }
            val band = row(1f)
            val page = row(8f)
            samples += "$stage bottom=${box.bottom} band=$band page=$page contrast=${band - page}"
            return band - page
        }
        val initial = light("home")
        entry.performClick()
        checkDetails()
        val dispatcher = rule.activity.onBackPressedDispatcher
        fun event(p: Float) = BackEventCompat(rest.width * p, rest.center.y, p, BackEventCompat.EDGE_LEFT)
        rule.runOnIdle { dispatcher.dispatchOnBackStarted(event(0f)) }
        rule.runOnIdle { dispatcher.dispatchOnBackProgressed(event(.8f)) }
        val middle = light("80%")
        rule.runOnIdle { dispatcher.dispatchOnBackProgressed(event(.997f)) }
        val before = light("99.7%")
        rule.runOnIdle { dispatcher.onBackPressed() }
        checkHome(rest)
        val after = light("settled")
        val report = samples.joinToString("\n")
        rule.activity.testArtifact("return-shadow-samples.txt").writeText(report)
        check(kotlin.math.abs(before - after) < .035f) { report }
        if (initial > .05f) check(middle > initial * .4f) { report }
    }

    @Test fun materialPredictiveBackAlsoTracksCancellationAndCommit() =
        verifyPreview(Appearance(style = UiStyle.MD3E, materialFloating = true))

    private fun verifyPreview(appearance: Appearance) {
        val rest = startOnHome(appearance)
        entry.performClick()
        checkDetails()
        val before = details.fetchSemanticsNode().boundsInRoot
        val dispatcher = rule.activity.onBackPressedDispatcher
        fun gesture(edge: Int) {
            fun event(progress: Float): BackEventCompat {
                val x = if (edge == BackEventCompat.EDGE_LEFT) progress else 1f - progress
                return BackEventCompat(rest.left + rest.width * x, before.center.y, progress, edge)
            }
            rule.runOnIdle { dispatcher.dispatchOnBackStarted(event(0f)) }
            rule.runOnIdle { dispatcher.dispatchOnBackProgressed(event(.42f)) }
            val early = partialTop(rest)
            rule.runOnIdle { dispatcher.dispatchOnBackProgressed(event(.68f)) }
            val late = partialTop(rest)
            check(late < early - 1f) { "Expected the bar to follow the gesture, y=$early then $late" }
        }
        gesture(BackEventCompat.EDGE_LEFT)
        rule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        checkDetails()
        val restored = details.fetchSemanticsNode().boundsInRoot
        check((restored.center - before.center).getDistance() < 2f)
        gesture(BackEventCompat.EDGE_RIGHT)
        rule.runOnIdle { dispatcher.onBackPressed() }
        checkHome(rest)
    }
}
