package com.mi.oruviax

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.BackEventCompat
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.couiopen17.rememberCouiOpen17PageScroll
import com.mi.oruviax.ui.*
import com.mi.oruviax.ui.navigation.FeatureLaunchHost
import com.mi.oruviax.ui.navigation.LocalFeatureOwner
import com.mi.oruviax.ui.navigation.Page
import com.mi.oruviax.ui.navigation.Pages
import com.mi.uifoundation.snowSurface
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FeatureParallelTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private lateinit var stack: NavBackStack<NavKey>
    private lateinit var host: FeatureLaunchHost
    private lateinit var cells: Map<Page, Rect>
    private lateinit var updatePlate: Rect
    private var downTime = 0L
    private val mounted = mutableMapOf<Page, Any>()
    private var detailClicks = 0
    private lateinit var openChild: (Page) -> Unit
    private lateinit var displayCoordinates: LayoutCoordinates
    private lateinit var settingsCoordinates: LayoutCoordinates
    private val dispatcher get() = rule.activity.onBackPressedDispatcher
    private fun tile(page: Page) = rule.onNodeWithTag("mainFeature-${page.name}")

    @Before fun showLauncher() {
        // Real pager, grid, nav entries and bar. Lightweight detail bodies make disposal
        // observable without checking for updates or changing the user's preferences.
        val desk = defaultTestDesk(rule.activity)
        rule.runOnUiThread {
            rule.activity.setContent {
                val appearance = Appearance(flowBackground = false)
                val kit = appearance.style.kit
                CompositionLocalProvider(
                    LocalAppearance provides appearance,
                    LocalDensity provides appearance.style.pageDensity(LocalDensity.current),
                    LocalDeskStorage provides desk,
                ) {
                    kit.Theme(dark = true, accent = appearance.accent) {
                        CompositionLocalProvider(LocalPalette provides kit.palette) {
                            stack = rememberNavBackStack(Page.Main)
                            val tabs = rememberPagerState(MainTab.Features.ordinal) { MainTab.entries.size }
                            val scrolls = MainTab.entries.associateWith { key(it) { rememberCouiOpen17PageScroll() } }
                            MainNavigation(kit, stack, tabs, scrolls, rememberTextFieldState(), true, {}) { page, open, _ ->
                                val launchHost = checkNotNull(LocalFeatureOwner.current).host
                                DisposableEffect(page, launchHost) {
                                    host = launchHost
                                    if (page == Page.AppSettings) openChild = open
                                    check(mounted.put(page, Any()) == null) { "Duplicate live window for $page" }
                                    onDispose { mounted.remove(page) }
                                }
                                Box(Modifier.fillMaxSize().testTag("detail-$page").onGloballyPositioned {
                                    if (page == Page.Display) displayCoordinates = it
                                    if (page == Page.AppSettings) settingsCoordinates = it
                                }.clickable { detailClicks++ })
                            }
                        }
                    }
                }
            }
        }
        cells = FeatureTile.shortcuts.associate { item ->
            item.destination to tile(item.destination).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        updatePlate = rule.onNodeWithTag("deskPlate-Update", useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        tap(Page.Display)
        rule.onNodeWithTag("detail-Display").assertIsDisplayed()
        rule.mainClock.autoAdvance = false
    }

    @After fun restoreClock() { rule.mainClock.autoAdvance = true }

    // Inject physical coordinates from the resting grid, never invoke a hidden semantics action.
    private fun point(page: Page) = cells.getValue(page).let { Offset(it.center.x, it.top + it.height * .3f) }
    private fun tap(page: Page) = rule.onRoot().performTouchInput { click(point(page)) }

    // performTouchInput waits for idle. Use the activity directly when a touch and BACK
    // must run in a single main-thread turn, before Compose can update any handlers.
    private fun touch(action: Int) {
        val position = point(Page.Update)
        val now = SystemClock.uptimeMillis()
        if (action == MotionEvent.ACTION_DOWN) downTime = now
        val event = MotionEvent.obtain(downTime, now, action, position.x, position.y, 0)
        try {
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            rule.activity.dispatchTouchEvent(event)
        } finally {
            event.recycle()
        }
    }

    private fun advance(ms: Long) = rule.mainClock.advanceTimeBy(ms)
    private fun back() = rule.runOnIdle { dispatcher.onBackPressed() }
    private fun assertStack(vararg details: Page) = rule.runOnIdle {
        assertEquals(listOf(Page.Main, *details), stack.toList())
        assertEquals("Touch leaked to an inactive window", 0, detailClicks)
    }

    private fun switchDuringClose(from: Page, to: Page) {
        back()
        advance(128)
        assertStack()
        rule.onNodeWithTag("detail-$from").assertDoesNotExist()
        tap(to)
        advance(96)
        assertStack(to)
        rule.runOnIdle {
            check(from in mounted && to in mounted) { "Expected overlapping $from → $to, got ${mounted.keys}" }
        }
    }

    private fun verifyReturn(page: Page) {
        rule.mainClock.autoAdvance = true
        rule.onNodeWithTag("detail-$page").assertIsDisplayed()
        rule.runOnIdle { assertEquals(setOf(page), mounted.keys) }
        back()
        verifyGrid(page)
    }

    private fun verifyGrid(page: Page) {
        rule.mainClock.autoAdvance = true
        tile(page).assertIsDisplayed()
        rule.onNodeWithTag("mainBottomRouteLayer", useUnmergedTree = true).assertIsDisplayed()
        assertStack()
        rule.runOnIdle {
            check(mounted.isEmpty()) { "Leaked windows: ${mounted.keys}" }
            check(host.flights.isEmpty()) { "Leaked motions: ${host.flights.map { it.target }}" }
        }
    }

    @Test fun popAndDownInOneTurnRouteTheWholePressToTheNextIcon() {
        rule.runOnIdle {
            dispatcher.onBackPressed()
            assertEquals(listOf(Page.Main), stack.toList())
            touch(MotionEvent.ACTION_DOWN)
        }
        advance(48)
        assertStack()
        rule.runOnIdle { touch(MotionEvent.ACTION_UP) }
        advance(144)
        assertStack(Page.Update)
        verifyReturn(Page.Update)
    }

    @Test fun backBeforeFirstPlacementCancelsTheNewWindow() {
        back()
        advance(112)
        val old = rule.runOnIdle { checkNotNull(host.flight) }
        rule.runOnIdle {
            touch(MotionEvent.ACTION_DOWN)
            touch(MotionEvent.ACTION_UP)
            assertEquals(listOf(Page.Main, Page.Update), stack.toList())
            check(Page.Update !in mounted)
            dispatcher.onBackPressed()
        }
        advance(48)
        rule.runOnIdle {
            assertSame(old, host.flight)
            check(old.taskAlpha in .01f.. .99f)
            check(Page.Display in mounted)
        }
        advance(80)
        assertStack()
        verifyGrid(Page.Update)
    }

    @Test fun abortingTheNextIconInTheSameTurnStillRevealsTheGrid() {
        val old = rule.runOnIdle {
            val front = checkNotNull(host.flight)
            dispatcher.onBackPressed()
            touch(MotionEvent.ACTION_DOWN)
            touch(MotionEvent.ACTION_UP)
            assertEquals(listOf(Page.Main, Page.Update), stack.toList())
            dispatcher.onBackPressed()
            front
        }
        advance(192)
        assertStack()
        rule.runOnIdle {
            assertSame(old, host.flight)
            check(old.workspaceAlpha > .25f && old.workspaceBlur < .75f)
        }
        verifyGrid(Page.Display)
    }

    @Test fun releaseAfterPopCannotActivateTheOutgoingPage() {
        for (delay in listOf(0L, 96L, 560L)) {
            rule.runOnIdle { touch(MotionEvent.ACTION_DOWN) }
            advance(64)
            rule.runOnIdle {
                dispatcher.onBackPressed()
                if (delay == 0L) touch(MotionEvent.ACTION_UP)
            }
            if (delay > 0L) {
                advance(delay)
                rule.runOnIdle { touch(MotionEvent.ACTION_UP) }
            }
            advance(1024)
            assertStack()
            tap(Page.Display)
            advance(1024)
        }
        assertStack(Page.Display)
    }

    @Test fun transparentEntryHasNoActionAndPreviewRejectsNewClicks() {
        back()
        advance(112)
        tap(Page.Update)
        advance(64)
        rule.runOnIdle { check(host.flight!!.mounted && host.flight!!.taskAlpha == 0f) }
        rule.onNodeWithTag("detail-Update").assertDoesNotExist()
        advance(1024)
        preview(.72f, 256)
        val viewport = rule.onRoot().fetchSemanticsNode().boundsInRoot.size
        val hand = rule.runOnIdle { host.flight!!.gesture(viewport, rule.density.density) }
        rule.onRoot().performTouchInput {
            click(Offset(hand.left + hand.scale * viewport.width / 2, hand.top + hand.scale * viewport.height / 2))
        }
        rule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        advance(1024)
        assertStack(Page.Update)
        rule.onRoot().performTouchInput { click(center) }
        rule.runOnIdle { assertEquals("Cancellation left the page blocked", 1, detailClicks) }
    }

    private fun popNestedDisplay() {
        back()
        advance(1120)
        tap(Page.AppSettings)
        advance(1120)
        rule.runOnIdle { openChild(Page.Display) }
        advance(1120)
        assertStack(Page.AppSettings, Page.Display)
        back()
    }

    @Test fun nestedExitDuringLongPredictionRestoresWorkspaceInput() =
        checkNestedExitDuringPrediction(64L, 1120L)

    @Test fun nestedExitDuringShortPredictionRestoresWorkspaceInput() =
        checkNestedExitDuringPrediction(160L, 480L)

    @Test fun nestedExitDuringCancelledPredictionRetainsSettingsInput() =
        checkNestedExitDuringPrediction(64L, 1120L, cancel = true)

    private fun checkNestedExitDuringPrediction(wait: Long, hold: Long, cancel: Boolean = false) {
        popNestedDisplay()
        advance(wait)
        rule.runOnIdle { check(displayCoordinates.isAttached) }
        preview(hold = hold)
        if (cancel) rule.runOnIdle { dispatcher.dispatchOnBackCancelled() } else back()
        advance(1808)
        rule.runOnIdle {
            check(!displayCoordinates.isAttached && Page.Display !in mounted) { "Stale sheet: ${mounted.keys}" }
            check(host.enabled)
        }
        if (cancel) {
            assertStack(Page.AppSettings)
            rule.onRoot().performTouchInput { click(center) }
            rule.runOnIdle { assertEquals(1, detailClicks) }
            return
        }
        assertStack()
        rule.runOnIdle { check(host.flights.isEmpty() && mounted.isEmpty()) }

        // The grid can already look correct behind a transparent blocker.
        // Inject both a drag and a tap at the physical tile, not semantics actions.
        val header = rule.onNodeWithTag("mainFeatureSearch", useUnmergedTree = true)
        val expanded = header.fetchSemanticsNode().positionInRoot.y
        val distance = with(rule.density) { (116.dp - 52.dp).toPx() }
        rule.onRoot().performTouchInput {
            down(point(Page.Update))
            moveBy(Offset(0f, -distance * .3f), 50L)
            moveBy(Offset(0f, -distance * .95f), 150L)
        }
        try {
            advance(512)
            val held = header.fetchSemanticsNode().positionInRoot.y
            check(held < expanded - distance * .5f) { "Blocked vertical drag: $expanded -> $held" }
        } finally {
            rule.onRoot().performTouchInput { advanceEventTime(200L); up() }
        }
        advance(1120)
        val compact = header.fetchSemanticsNode().positionInRoot.y
        check(kotlin.math.abs(compact - (expanded - distance)) <= 1f)
        rule.onRoot().performTouchInput { click(point(Page.Update) + Offset(0f, compact - expanded)) }
        advance(1120)
        assertStack(Page.Update)
    }

    @Test fun launchingAStillExitingSubpageRemovesItsHorizontalTranslation() {
        popNestedDisplay()
        advance(64)
        val start = rule.runOnIdle { settingsCoordinates.localToRoot(Offset.Zero).x }
        back()
        advance(16)
        val next = rule.runOnIdle { settingsCoordinates.localToRoot(Offset.Zero).x }
        check(start < 0f && next >= start && next < start * .5f) { "Parent jumped from $start to $next" }
        advance(48)
        tap(Page.Display)
        val viewport = rule.onRoot().fetchSemanticsNode().boundsInRoot.size
        advance(96)
        repeat(7) {
            rule.runOnIdle {
                val window = checkNotNull(host.flight)
                check(displayCoordinates.isAttached && window.taskAlpha > 0f)
                assertEquals(window.frame(viewport).left, displayCoordinates.localToRoot(Offset.Zero).x, 1f)
            }
            advance(16)
        }
        verifyReturn(Page.Display)
    }

    @Test fun dividerHitAtTheStartOfReturnUsesRestingGrid() = checkDividerHit(16)
    @Test fun dividerHitNearTheEndOfReturnUsesRestingGrid() = checkDividerHit(240)
    @Test fun extendedIconEdgeAtTheStartOfReturnOpensUpdate() = checkDividerHit(16, inside = true)
    @Test fun extendedIconEdgeNearTheEndOfReturnOpensUpdate() = checkDividerHit(240, inside = true)

    private fun checkDividerHit(delay: Long, inside: Boolean = false) {
        val cell = cells.getValue(Page.Update)
        // Retain the original divider probe. Only the 1.2x artwork region, clipped
        // to the cell, is a valid target. Also probe halfway into its left extension.
        val left = maxOf(cell.left, updatePlate.left - updatePlate.width * .1f)
        val x = if (inside) (left + updatePlate.left) / 2f else cell.left + cell.width * .043f
        val point = Offset(x, updatePlate.center.y)
        back()
        advance(delay)
        rule.onRoot().performTouchInput { click(point) }
        advance(96)
        if (x >= left) {
            assertStack(Page.Update)
            verifyReturn(Page.Update)
        } else {
            assertStack()
            verifyGrid(Page.Display)
        }
    }

    @Test fun reverseCurrentWindowInPlace() {
        val original = rule.runOnIdle { mounted.getValue(Page.Display) }
        switchDuringClose(Page.Display, Page.Display)
        rule.runOnIdle { assertSame(original, mounted[Page.Display]) }
        verifyReturn(Page.Display)
    }

    @Test fun switchAndPromoteAnOlderClosingWindow() {
        val original = rule.runOnIdle { mounted.getValue(Page.Display) }
        switchDuringClose(Page.Display, Page.Update)
        switchDuringClose(Page.Update, Page.Display)
        rule.runOnIdle { assertSame(original, mounted[Page.Display]) }
        verifyReturn(Page.Display)
    }

    @Test fun tripleRedirectReusesTheFirstTaskDuringItsOriginalExit() {
        val original = rule.runOnIdle { mounted.getValue(Page.Display) }
        switchDuringClose(Page.Display, Page.Update)
        switchDuringClose(Page.Update, Page.AppSettings)
        switchDuringClose(Page.AppSettings, Page.Display)
        rule.runOnIdle { assertSame(original, mounted[Page.Display]) }
        verifyReturn(Page.Display)
    }

    @Test fun consecutiveOpensKeepOneForegroundAndDoNotQueueOpeningTaps() {
        switchDuringClose(Page.Display, Page.Update)
        tap(Page.AppSettings)
        advance(32)
        assertStack(Page.Update)
        switchDuringClose(Page.Update, Page.AppSettings)
        verifyReturn(Page.AppSettings)
    }

    private fun preview(progress: Float = .72f, hold: Long = 64) {
        fun event(p: Float) = BackEventCompat(1f + 420f * p, 700f, p, BackEventCompat.EDGE_LEFT)
        rule.runOnIdle { dispatcher.dispatchOnBackStarted(event(0f)) }
        advance(32)
        rule.runOnIdle { dispatcher.dispatchOnBackProgressed(event(progress)) }
        advance(hold)
    }

    @Test fun earlyPredictionKeepsRevealingThePageAndCanCancel() = checkEarlyPrediction(commit = false)
    @Test fun earlyPredictionKeepsRevealingThePageAndCanCommit() = checkEarlyPrediction(commit = true)

    @Test fun backCommitContinuesFromTheVisibleWidthAndWorkspaceDepth() {
        val size = rule.onRoot().fetchSemanticsNode().boundsInRoot.size
        val f = rule.runOnIdle { checkNotNull(host.flight) }
        fun width() = f.frame(size).width * f.gesture(size, rule.density.density).scale
        preview(1f, 512)
        var lastWidth = rule.runOnIdle { width() }
        var lastBlur = rule.runOnIdle { f.workspaceBlur }
        check(lastWidth < size.width * .41f)
        back()
        repeat(14) {
            advance(16)
            rule.runOnIdle {
                check(width() <= lastWidth + 1f)
                check(f.workspaceBlur <= lastBlur + .0001f)
                lastWidth = width()
                lastBlur = f.workspaceBlur
            }
        }
        verifyGrid(Page.Display)
    }

    @Test fun firstMoveInTheSameEventLoopKeepsTheOriginalTouchY() {
        val size = rule.onRoot().fetchSemanticsNode().boundsInRoot.size
        val f = rule.runOnIdle { checkNotNull(host.flight) }
        fun measure(sameTurn: Boolean): Float {
            val start = BackEventCompat(1f, 700f, 0f, BackEventCompat.EDGE_LEFT)
            val move = BackEventCompat(380f, 1300f, .75f, BackEventCompat.EDGE_LEFT)
            rule.runOnIdle {
                dispatcher.dispatchOnBackStarted(start)
                if (sameTurn) dispatcher.dispatchOnBackProgressed(move)
            }
            if (!sameTurn) {
                advance(32)
                rule.runOnIdle { dispatcher.dispatchOnBackProgressed(move) }
            }
            advance(512)
            val frame = rule.runOnIdle { f.gesture(size, rule.density.density) }
            check(frame.top > size.height * (1f - frame.scale) * .5f + 1f)
            rule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
            advance(1024)
            return frame.top
        }
        assertEquals(measure(true), measure(false), 1f)
    }

    @Test fun reversingPreviewEdgeDoesNotMirrorTheOldOffset() {
        val size = rule.onRoot().fetchSemanticsNode().boundsInRoot.size
        val f = rule.runOnIdle { checkNotNull(host.flight) }
        fun left() = rule.runOnIdle { f.gesture(size, rule.density.density).left }
        preview(.8f, 192)
        rule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        advance(48)
        val start = left()
        rule.runOnIdle {
            dispatcher.dispatchOnBackStarted(BackEventCompat(size.width - 1f, 700f, 0f, BackEventCompat.EDGE_RIGHT))
        }
        advance(16)
        check(start > size.width * .4f && left() > start * .6f)
        rule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        advance(1024)
        assertEquals(0f, left(), .5f)
        verifyReturn(Page.Display)
    }

    private fun checkEarlyPrediction(commit: Boolean) {
        val viewport = rule.onRoot().fetchSemanticsNode().boundsInRoot.size
        val density = rule.density.density
        back()
        advance(112)
        tap(Page.Update)
        advance(64)
        val opening = rule.runOnIdle {
            val flight = checkNotNull(host.flight)
            check(flight.taskAlpha < 1f) { "Preview started too late" }
            flight
        }
        preview(progress = .55f, hold = 256)
        assertStack(Page.Update)
        rule.runOnIdle {
            assertSame(opening, host.flight)
            check(opening.gesture(viewport, density).scale < 1f) { "Preview ignored during launch" }
            check(opening.geometryProgress > .5f && opening.taskAlpha == 1f) {
                "Frozen preview: progress=${opening.geometryProgress}, alpha=${opening.taskAlpha}"
            }
            if (commit) dispatcher.onBackPressed() else dispatcher.dispatchOnBackCancelled()
        }
        if (commit) verifyGrid(Page.Update) else verifyReturn(Page.Update)
    }

    @Test fun predictiveCancelKeepsTheGridLockedUntilACommittedReturn() {
        preview()
        tap(Page.Update)
        rule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        advance(640)
        assertStack(Page.Display)
        tile(Page.Update).assertDoesNotExist()
        preview()
        switchDuringClose(Page.Display, Page.Update)
        verifyReturn(Page.Update)
    }

    @Test fun dragOutsideAndSecondPointerCancelThePendingLaunch() {
        back()
        advance(112)
        val start = point(Page.Update)
        rule.onRoot().performTouchInput {
            down(start)
            moveTo(Offset(start.x, height * .75f))
            up()
        }
        advance(32)
        assertStack()
        rule.onRoot().performTouchInput {
            down(0, start)
            down(1, point(Page.AppSettings))
            up(1)
            up(0)
        }
        advance(32)
        assertStack()
        tap(Page.Update)
        advance(96)
        assertStack(Page.Update)
        verifyReturn(Page.Update)
    }

    @Test fun returningLightAndArtworkStayTogetherWhenPressingTheSameTile() {
        val motion = rule.runOnIdle { checkNotNull(host.flight) }
        val viewport = rule.onRoot().fetchSemanticsNode().boundsInRoot.size
        back()
        advance(320)
        rule.onRoot().performTouchInput { down(point(Page.Display)) }
        var lastShare = 0f
        var sharedFrames = 0
        repeat(33) {
            rule.mainClock.advanceTimeByFrame()
            rule.runOnIdle {
                if (host.flight !== motion) return@runOnIdle
                val share = motion.sourceHaloShare
                check(share >= lastShare - .001f) { "Halo returned to overlay $lastShare -> $share" }
                lastShare = share
                if (share > .5f) {
                    val source = checkNotNull(motion.anchor.bounds(host.layout))
                    val frame = motion.frame(viewport)
                    val rest = checkNotNull(motion.anchor.resting)
                    check(source.width / rest.width in .83f.. .87f)
                    check((source.center - frame.center).getDistance() < 6f &&
                        kotlin.math.abs(source.width - frame.width) < 6f) { "$source vs $frame" }
                    sharedFrames++
                }
            }
        }
        check(sharedFrames >= 2) { "No transfer to the pressed source: $lastShare" }
        rule.onRoot().performTouchInput { up() }
        verifyReturn(Page.Display)
    }

    @Test fun pressHeldAcrossTheFinalCloseFrameLaunchesOnRelease() {
        back()
        advance(480)
        rule.onRoot().performTouchInput { down(point(Page.Update)) }
        advance(400)
        assertStack()
        rule.runOnIdle { check(mounted.isEmpty()) }
        rule.onRoot().performTouchInput { up() }
        advance(96)
        assertStack(Page.Update)
        verifyReturn(Page.Update)
    }

    @Test fun pressReleasedOnTheLandingFrameLaunchesWithIconMotion() =
        checkLandingFrame(holdDuringClose = true)

    @Test fun tapBeginningOnTheLandingFrameLaunchesWithIconMotion() =
        checkLandingFrame(holdDuringClose = false)

    private fun checkLandingFrame(holdDuringClose: Boolean) {
        back()
        advance(112)
        rule.runOnIdle {
            check(host.flight != null)
            if (holdDuringClose) touch(MotionEvent.ACTION_DOWN)
        }
        // Dispatch on the first frame without a flight, before another frame
        // could re-enable the pager and mask a gap in touch ownership.
        val limit = rule.mainClock.currentTime + 2_000L
        while (rule.runOnIdle { host.flight != null }) {
            check(rule.mainClock.currentTime < limit) { "Window did not land" }
            rule.mainClock.advanceTimeByFrame()
        }
        rule.runOnIdle {
            if (!holdDuringClose) touch(MotionEvent.ACTION_DOWN)
            touch(MotionEvent.ACTION_UP)
            assertEquals(Page.Update.toString(), host.flight?.target)
        }
        assertStack(Page.Update)
        verifyReturn(Page.Update)
    }

    @Test fun heldPressStartsCompressedAndLandsAtTheUnpressedBoundsAfterAnEarlyBack() {
        back()
        verifyGrid(Page.Display)
        rule.mainClock.autoAdvance = false
        val viewport = rule.onRoot().fetchSemanticsNode().boundsInRoot.size
        rule.onRoot().performTouchInput { down(point(Page.Update)) }
        advance(288)
        rule.onRoot().performTouchInput { up() }
        val motion = rule.runOnIdle { checkNotNull(host.flight) }
        val rest = rule.runOnIdle { checkNotNull(motion.anchor.resting) }
        advance(64)
        rule.runOnIdle {
            val g = motion.geometryProgress
            val start = (motion.frame(viewport).width - viewport.width * g) / (1f - g)
            check(start / rest.width in .83f.. .87f) { "Expected a compressed origin, got $start for $rest" }
        }
        back()
        verifyGrid(Page.Update)
        rule.runOnIdle {
            val final = motion.frame(viewport)
            check((final.center - rest.center).getDistance() < 1f && kotlin.math.abs(final.width - rest.width) < 1f)
        }
    }
}

@RunWith(AndroidJUnit4::class)
class FeatureOcclusionTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun capsuleOnlyBlocksTheCoveredPartOfATile() = checkOverlap(capsule = true)
    @Test fun standardBarOnlyBlocksTheCoveredPartOfATile() = checkOverlap(capsule = false)

    private fun checkOverlap(capsule: Boolean) {
        lateinit var stack: NavBackStack<NavKey>
        rule.runOnUiThread {
            rule.activity.setContent {
                val appearance = Appearance()
                val kit = appearance.style.kit
                CompositionLocalProvider(LocalAppearance provides appearance) {
                    kit.Theme(dark = true, accent = appearance.accent) {
                        CompositionLocalProvider(LocalPalette provides kit.palette) {
                            stack = rememberNavBackStack(Page.Main)
                            // Deliberately cover the bottom half of the grid. The real app
                            // normally has only one row and does not need to scroll this far.
                            kit.Pages(Page.Main, stack, bottomBar = {
                                Box(Modifier.fillMaxWidth(if (capsule) .76f else 1f).height(48.dp)
                                    .testTag("shield").snowSurface(capsule))
                            }) { page, open, _ ->
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                                    if (page == Page.Main) FeatureLauncherGrid(FeatureTile.shortcuts) {
                                        open(it.destination)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        val bounds = rule.onNodeWithTag("mainFeature-Update").fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag("mainFeature-Display").performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.mainClock.advanceTimeBy(400)
            val shield = rule.onNodeWithTag("shield", true).fetchSemanticsNode().boundsInRoot
            val covered = bounds.intersect(shield)
            check(!covered.isEmpty && bounds.top < covered.top)
            rule.onRoot().performTouchInput { click(covered.center) }
            rule.mainClock.advanceTimeBy(32)
            rule.runOnIdle { assertEquals(listOf(Page.Main), stack.toList()) }
            rule.onRoot().performTouchInput { click(Offset(covered.center.x, (bounds.top + covered.top) / 2)) }
            rule.mainClock.advanceTimeBy(48)
            rule.runOnIdle { assertEquals(listOf(Page.Main, Page.Update), stack.toList()) }
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }
}
