package com.mi.oruviax

import android.view.ViewConfiguration
import androidx.activity.BackEventCompat
import androidx.activity.compose.setContent
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.view.allViews
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.couiopen17.rememberCouiOpen17PageScroll
import com.mi.oruviax.ui.*
import com.mi.oruviax.ui.navigation.Page
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.roundToInt

// Geometry regressions need their known empty fourth column and single-cell press scale.
internal fun defaultTestDesk(context: android.content.Context) =
    DeskStorage(context, "feature_desk_default_test").apply {
        save(DeskLayout.initial(4, FeatureTile.shortcuts.map { it.name }))
    }

@RunWith(AndroidJUnit4::class)
class DeskEditorTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private lateinit var stack: NavBackStack<NavKey>
    private lateinit var storage: DeskStorage
    private val ids = FeatureTile.shortcuts.map { it.name }
    private val testFile = "feature_desk_gesture_test"
    private val holdMillis = ViewConfiguration.getLongPressTimeout() + 300L

    @Before fun openFeatures() = mount(DeskLayout.initial(4, ids))

    private fun mount(layout: DeskLayout, targets: Map<FeatureTile, DeskAppTarget> = emptyMap(),
        dark: Boolean = true, winter: com.mi.oruviax.ui.winter.WinterState? = null,
        depth: DeskDepth = DeskDepth(), preview: Boolean = false, flow: Boolean = winter != null || preview,
        style: UiStyle = UiStyle.COUI) {
        storage = DeskStorage(rule.activity, testFile, preview)
        storage.save(layout)
        rule.runOnUiThread {
            rule.activity.setContent {
                val appearance = Appearance(style = style, flowBackground = flow)
                val kit = appearance.style.kit
                CompositionLocalProvider(
                    LocalAppearance provides appearance,
                    LocalDensity provides appearance.style.pageDensity(LocalDensity.current),
                    LocalDeskStorage provides storage,
                    LocalDeskTargets provides targets,
                    LocalDeskDepth provides depth,
                ) {
                    kit.Theme(dark = dark, accent = appearance.accent) {
                        CompositionLocalProvider(LocalPalette provides kit.palette) {
                            stack = rememberNavBackStack(Page.Main)
                            val pager = rememberPagerState(MainTab.Features.ordinal) { MainTab.entries.size }
                            val scrolls = MainTab.entries.associateWith { key(it) { rememberCouiOpen17PageScroll() } }
                            // Use real hit testing and the actual page transition, without running update checks.
                            com.mi.oruviax.ui.winter.WinterScene(winter, Page.Main, dark, switching = false) {
                                MainNavigation(kit, stack, pager, scrolls, rememberTextFieldState(), dark, {}) { page, _, _ ->
                                    Box(Modifier.fillMaxSize().testTag("deskDetail-$page"))
                                }
                            }
                        }
                    }
                }
            }
        }
        node("deskSurface").assertIsDisplayed()
        node("deskPlate-" + layout.items.first().id).assertIsDisplayed()
    }

    @After fun cleanup() {
        rule.mainClock.autoAdvance = true
        rule.activity.deleteSharedPreferences(testFile)
    }

    private fun node(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true)
    private fun exists(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true)
        .fetchSemanticsNodes().isNotEmpty()
    private fun bounds(tag: String) = node(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
    private fun plate(name: String) = bounds("deskPlate-$name")
    private fun saved() = rule.runOnIdle { storage.load(4, ids) }
    private fun onGrid() = rule.runOnIdle { assertEquals(listOf(Page.Main), stack.toList()) }

    private fun tap(tag: String) {
        node(tag).assertIsDisplayed().performTouchInput { click() }
    }

    private val catalogue = FeatureTile.previews.map { it.name }

    private fun pagedFolder(w: Int, h: Int, style: Int = 0): DeskEditor {
        val depth = DeskDepth()
        mount(DeskLayout(4, listOf(DeskItem("folder:1", 1, 0, w, h, catalogue, style = style))),
            depth = depth, preview = true)
        return rule.runOnIdle { checkNotNull(depth.editor) }
    }

    private fun captureFolder(name: String) {
        if (androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("folderShots") != "1") return
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        rule.activity.testArtifact("folder-$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun horizontalFolderPagesAndKeepsTheTab() = checkPreviewSwipe(2, 1)
    @Test fun verticalFolderPagesAndKeepsTheTab() = checkPreviewSwipe(1, 2)
    @Test fun largeFolderPagesAndKeepsTheTab() = checkPreviewSwipe(2, 2)

    @Test fun fourGridOpensAtTheScrolledGroupAndCanReopenDuringItsReturn() {
        val desk = pagedFolder(2, 2, style = 1)
        val plate = node("deskPlate-folder:1")
        repeat(4) { plate.performTouchInput { swipeLeft() } }
        node("folderPreview-${catalogue[12]}").assertIsDisplayed()
        plate.performTouchInput { click(Offset(4f, center.y)) }
        node("folderItem-${catalogue[12]}").assertIsDisplayed()
        rule.runOnIdle { assertEquals(1, desk.folderGrid?.page) }
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.mainClock.advanceTimeUntil(2000) { desk.previewReturn != null }
            rule.mainClock.advanceTimeBy(112)
            plate.performTouchInput { click(Offset(4f, center.y)) }
            rule.mainClock.advanceTimeBy(1000)
        } finally {
            rule.mainClock.autoAdvance = true
        }
        node("folderItem-${catalogue.first()}").assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(0, desk.folderGrid?.page)
            assertEquals(null, desk.previewReturn)
        }
    }

    @Test fun highlightedPreviewRestoresHeroOnlyOnTheFirstPage() {
        val desk = pagedFolder(2, 2, style = 2)
        val plate = node("deskPlate-folder:1")
        val hero = bounds("folderPreview-${catalogue.first()}")
        plate.performTouchInput { swipeLeft() }
        val ordinary = bounds("folderPreview-${catalogue[5]}")
        assertTrue(hero.width > ordinary.width * 1.8f)
        plate.performTouchInput { swipeLeft() }
        node("folderPreview-${catalogue[13]}").assertIsDisplayed()
        plate.performTouchInput { click(Offset(4f, center.y)) }
        node("folderItem-${catalogue[13]}").assertIsDisplayed()
        rule.runOnIdle { assertEquals(1, desk.folderGrid?.page) }
        rule.mainClock.autoAdvance = false
        try {
            rule.onRoot().performTouchInput { click(Offset(width - 3f, center.y)) }
            rule.mainClock.advanceTimeUntil(2000) { desk.previewReturn != null }
            rule.mainClock.advanceTimeByFrame()
            val landed = bounds("folderPreview-${catalogue[12]}")
            assertEquals(ordinary.width, landed.width, 2f)
            rule.mainClock.advanceTimeBy(1500)
        } finally {
            rule.mainClock.autoAdvance = true
        }
        assertEquals(hero.width, bounds("folderPreview-${catalogue.first()}").width, 1f)
    }

    private fun checkPreviewSwipe(w: Int, h: Int) {
        // A previously highlighted square can still have style 2 after a resize.
        val square = w == h
        val desk = pagedFolder(w, h, if (square) 0 else 2)
        val plate = node("deskPlate-folder:1")
        val first = bounds("folderPreview-${catalogue[0]}")
        plate.performTouchInput { swipeLeft() }
        val next = catalogue[if (square) 8 else 2]
        val second = bounds("folderPreview-$next")
        assertEquals(first.center.y, second.center.y, 1f)
        rule.runOnIdle { assertEquals(1, desk.previewPagers["folder:1"]?.currentPage) }
        captureFolder("preview$w$h")
        plate.performTouchInput { swipeRight() }
        node("folderPreview-${catalogue[0]}").assertIsDisplayed()
        rule.runOnIdle { assertEquals(0, desk.previewPagers["folder:1"]?.currentPage) }
        onGrid()
    }

    @Test fun halfTurnCrossesBothFolderMarginsWithoutClippingTheIcon() {
        val desk = pagedFolder(2, 2)
        rule.runOnIdle { desk.openFolder("folder:1") }
        val panel = node("folderPanel")
        panel.performTouchInput { swipeLeft() }
        val grid = rule.runOnIdle { checkNotNull(desk.folderGrid) }
        assertEquals(1, grid.page)
        val width = rule.onRoot().fetchSemanticsNode().boundsInRoot.width
        for (right in listOf(true, false)) {
            val slot = if (right) 2 else 0
            val id = catalogue[grid.columns * grid.rows + slot]
            val tag = "deskChild-$id"
            val initial = bounds(tag)
            val shift = if (right) width - initial.right else -initial.left
            panel.performTouchInput {
                down(center)
                moveBy(Offset(shift, 0f), delayMillis = 140)
            }
            val moved = bounds(tag)
            assertEquals("cut off at $moved", initial.width, moved.width, 1.5f)
            assertTrue("did not cross ${grid.area}: $moved",
                if (right) moved.right > grid.area.right else moved.left < grid.area.left)
            captureFolder(if (right) "right" else "left")
            panel.performTouchInput { cancel() }
            rule.waitForIdle()
        }
    }

    @Test fun largeFolderReturnsFromPageThree() = checkPreviewReturn(2, 2, 2)
    @Test fun horizontalFolderReturnsFromPageTwo() = checkPreviewReturn(2, 1, 1)
    @Test fun verticalFolderReturnsFromLastPage() = checkPreviewReturn(1, 2, 3)
    @Test fun smallFolderReturnsFromPageTwo() = checkPreviewReturn(1, 1, 1)

    private fun checkPreviewReturn(w: Int, h: Int, page: Int) {
        val desk = pagedFolder(w, h)
        rule.runOnIdle { desk.openFolder("folder:1") }
        repeat(page) { node("folderPanel").performTouchInput { swipeLeft() } }
        val grid = rule.runOnIdle { checkNotNull(desk.folderGrid) }
        assertEquals(page, grid.page)
        val id = catalogue[grid.columns * grid.rows * page]
        node("folderItem-$id").assertIsDisplayed()
        if (w == 2 && h == 2) captureFolder("expanded")
        rule.mainClock.autoAdvance = false
        try {
            val motion = checkNotNull(desk.depth?.folderMotion)
            if (h == 2 && w == 2) rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            else rule.onRoot().performTouchInput { click(Offset(3f, if (w == 2) 12f else center.y)) }
            rule.mainClock.advanceTimeBy(96)
            assertTrue("did not close $w x $h", motion.closing)
            assertEquals("landing page", page, motion.pageReturn?.page)
            rule.mainClock.advanceTimeUntil(2000) { desk.previewReturn != null }
            rule.mainClock.advanceTimeByFrame()
            val start = bounds("folderPreview-$id")
            if (w == 2 && h == 2) captureFolder("landed")
            rule.mainClock.advanceTimeBy(96)
            val middle = bounds("folderPreview-$id")
            assertTrue("no horizontal return $start $middle", middle.center.x > start.center.x + 2)
            if (w == 2 && h == 2) captureFolder("sliding")
            rule.mainClock.advanceTimeBy(670)
        } finally {
            rule.mainClock.autoAdvance = true
        }
        node("folderPreview-${catalogue[0]}").assertIsDisplayed()
        node("folderPanel").assertDoesNotExist()
        rule.runOnIdle {
            assertEquals(null, desk.previewReturn)
            assertEquals(catalogue, desk.layout.items.single().members)
        }
        if (w == 2 && h == 2) captureFolder("home")
    }

    private fun hold(tag: String) {
        val point = bounds(tag).center
        node("deskSurface").performTouchInput { longClick(point, holdMillis) }
    }

    private fun drag(start: Offset, end: Offset, hold: Boolean = true, abort: Boolean = false) {
        node("deskSurface").performTouchInput {
            down(start)
            if (hold) {
                advanceEventTime(holdMillis)
                moveTo(start + Offset(1f, 0f))
            }
            for (step in 1..14) moveTo(start + (end - start) * (step / 14f), delayMillis = 24L)
            advanceEventTime(96)
            if (abort) cancel() else up()
        }
        rule.waitForIdle()
        onGrid()
    }

    private fun finishEditing() {
        when {
            exists("deskDone") -> tap("deskDone")
            exists("deskMenu") || exists("deskHandle") ->
                rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        }
        node("deskMenu").assertDoesNotExist()
        onGrid()
    }

    private fun selectTwo() {
        hold("deskPlate-Display")
        // A popup has its own Android window. The first frame can follow the
        // activity's idle signal on cold start. Keep the original physical click.
        rule.waitUntil(timeoutMillis = 2_000) { node("deskMulti").isDisplayed() }
        tap("deskMulti")
        tap("deskPlate-Update")
        node("deskGroup").assertIsDisplayed()
        onGrid()
    }

    private fun emptyRow() = Offset(
        plate("Display").center.x,
        plate("AppSettings").center.y + bounds("mainFeature-Display").height * 1.15f,
    )

    private fun openDisplayAndReturn(tag: String) {
        tap(tag)
        node("deskDetail-Display").assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(listOf(Page.Main, Page.Display), stack.toList())
            rule.activity.onBackPressedDispatcher.onBackPressed()
        }
        onGrid()
        node("deskDetail-Display").assertDoesNotExist()
    }

    @Test fun shortDeskScrollsFromTheMiddle() = checkShortDeskSwipe(.5f, 0f)

    @Test fun brushResetsOnlyTheActiveLayoutAfterConfirmation() {
        val depth = DeskDepth()
        val custom = DeskLayout(4, listOf(
            DeskItem("folder:1", 0, 0, 2, 2, catalogue.take(3), title = "Tools"),
            DeskItem(catalogue[3], 2, 0, 2, 1),
        )).fit(4, catalogue)
        val legacy = homeFolder()
        DeskStorage(rule.activity, testFile).save(legacy)
        mount(custom, depth = depth, preview = true, flow = false)
        val style = DeskFactoryStyle.copy(columns = 5, iconGlow = false)
        rule.runOnIdle { storage.changeStyle(style) }
        val desk = rule.runOnIdle { checkNotNull(depth.editor) }
        val before = rule.runOnIdle { desk.layout }
        val title = rule.activity.getString(R.string.desk_reset_layout)
        val brush = node("deskStyleButton")
        fun press(id: Int) {
            rule.onNode(hasAnyAncestor(isDialog()) and hasText(rule.activity.getString(id)) and hasClickAction())
                .assertIsDisplayed().performTouchInput { click() }
            rule.onNode(isDialog()).assertDoesNotExist()
        }
        fun ask() {
            brush.performTouchInput { longClick(center, holdMillis) }
            rule.onNodeWithText(title).assertIsDisplayed()
            onGrid()
            rule.runOnIdle { assertEquals(before, desk.layout) }
        }
        ask()
        press(R.string.cancel)
        assertEquals(before, storage.load(before.columns, catalogue))
        node("deskFolder").assertIsDisplayed()
        node("deskSurface").performTouchInput { swipeUp() }
        ask()
        press(R.string.desk_reset_confirm)
        val expected = DeskLayout.initial(before.columns, catalogue)
        rule.runOnIdle { assertEquals(expected, desk.candidate) }
        node("deskFolder").assertDoesNotExist()
        val fresh = DeskStorage(rule.activity, testFile, preview = true)
        for (width in listOf(3, 4, 5)) assertEquals(DeskLayout.initial(width, catalogue), fresh.load(width, catalogue))
        assertEquals(style, fresh.style)
        assertTrue(!fresh.followSystem)
        assertEquals(legacy, DeskStorage(rule.activity, testFile).load(4, ids))
        onGrid()
    }

    @Test fun brushMovementCancellationAndBackNeverResetOrOpenStyle() {
        val layout = homeFolder()
        mount(layout)
        val brush = node("deskStyleButton")
        brush.performTouchInput {
            down(center)
            moveBy(Offset(-width.toFloat(), 0f), 40L)
            advanceEventTime(holdMillis)
            up()
        }
        brush.performTouchInput { down(center); cancel() }
        rule.onNode(isDialog()).assertDoesNotExist()
        onGrid()
        brush.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnLongClick)
        rule.onNodeWithText(rule.activity.getString(R.string.desk_reset_layout)).assertIsDisplayed()
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        rule.waitUntil(3_000) { rule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        assertEquals(layout, saved())
        onGrid()
        tap("deskStyleButton")
        rule.runOnIdle { assertEquals(listOf(Page.Main, Page.DeskStyle), stack.toList()) }
    }

    @Test fun darkDeskGlassStaysFlatUnderThePinnedTitle() = checkDeskHeaderGlass(true)
    @Test fun lightDeskGlassStaysFlatUnderThePinnedTitle() = checkDeskHeaderGlass(false)

    private fun checkDeskHeaderGlass(dark: Boolean) {
        val layout = DeskLayout.initial(4, catalogue)
        val brush = with(rule.density) { 40.dp.roundToPx() }
        fun checkHeader() {
            val surfaces = rule.runOnIdle {
                rule.activity.window.decorView.allViews.filter {
                    it.height == brush && it.javaClass.simpleName in
                        setOf("ChromeNativeGlassView", "ChromeBuiltinMaterialView")
                }.associate { it.width to it.elevation }
            }
            assertTrue("toolbar button $surfaces", (surfaces[brush] ?: 0f) > 0f)
            assertEquals("search lift $surfaces", 0f, surfaces.getValue(surfaces.keys.max()), .01f)
        }
        mount(layout, dark = dark, preview = true, flow = true)
        val name = if (dark) "glass-dark" else "glass-light"
        checkHeader()
        captureFolder(name)
        val top = bounds("mainFeatureSearch").top
        node("deskSurface").performTouchInput { swipeUp() }
        assertTrue(bounds("mainFeatureSearch").top < top)
        checkHeader()
        captureFolder(name + "-pinned")
    }

    @Test fun singleFolderKeepsTheCompactTitleAndRestoresOnDownSwipe() {
        pagedFolder(2, 2)
        val surface = node("deskSurface")
        val search = bounds("mainFeatureSearch")
        val brush = bounds("deskStyleButton")
        val distance = with(rule.density) { 116.dp.roundToPx() - 52.dp.roundToPx() }
        surface.performTouchInput { swipe(Offset(center.x, height * .78f), center, 360) }
        val pinned = bounds("mainFeatureSearch")
        assertEquals(search.top - distance, pinned.top, 1f)
        assertEquals(brush, bounds("deskStyleButton"))
        tap("mainFeatureSearch")
        node("deskStyleButton").assertDoesNotExist()
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(pinned, bounds("mainFeatureSearch"))
        surface.performTouchInput { swipe(center, Offset(center.x, height * .8f), 360) }
        assertEquals(search, bounds("mainFeatureSearch"))
        node("deskPlate-folder:1").assertIsDisplayed()
    }

    @Test fun diagonalSwipeBelowIconsKeepsFirstTap() = checkShortDeskSwipe(.76f, .35f)

    private fun checkShortDeskSwipe(heightFraction: Float, drift: Float) {
        val root = rule.onRoot()
        val top = bounds("mainFeatureSearch").top
        val plate = plate("Update").center
        val distance = with(rule.density) { (116.dp.roundToPx() - 52.dp.roundToPx()).toFloat() }
        rule.mainClock.autoAdvance = false
        root.performTouchInput {
            down(Offset(center.x, height * heightFraction))
            moveBy(Offset(drift, -1f) * (distance * .45f), 55)
            moveBy(Offset(drift, -1f) * (distance * .9f), 112)
        }
        try {
            // The heading follows a spring even while the pointer is held.
            rule.mainClock.advanceTimeBy(640)
            assertEquals(top - distance, bounds("mainFeatureSearch").top, 1f)
            assertEquals(plate.x, bounds("deskPlate-Update").center.x, 1f)
        } finally {
            root.performTouchInput { advanceEventTime(185); up() }
        }
        rule.mainClock.advanceTimeBy(304)
        tap("deskPlate-Update")
        rule.mainClock.autoAdvance = true
        node("deskDetail-Update").assertIsDisplayed()
    }

    @Test fun horizontalSwipeBelowIconsStillChangesTabs() {
        node("deskSurface").performTouchInput {
            swipe(Offset(width * .9f, height * .76f), Offset(width * .1f, height * .71f), 320)
        }
        node("main-Home").assertIsDisplayed()
        node("deskSurface").assertIsNotDisplayed()
    }

    @Test fun slightFingerMovementCanOpenAndCancelSearch() {
        val slop = ViewConfiguration.get(rule.activity).scaledTouchSlop.toFloat()
        fun tapWithDrift(point: Offset) = rule.onRoot().performTouchInput {
            down(point)
            moveBy(Offset(0f, -slop * .65f), 60)
            advanceEventTime(40)
            up()
        }
        val bar = bounds("mainFeatureSearch")
        tapWithDrift(bar.center)
        val cancel = rule.onNodeWithText(rule.activity.getString(android.R.string.cancel), useUnmergedTree = true)
        tapWithDrift(cancel.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.center)
        assertEquals(bar.top, bounds("mainFeatureSearch").top, 1f)
        node("deskPlate-Update").assertIsDisplayed()
        node("mainFeatureSearch").performTouchInput {
            down(center)
            moveBy(Offset(0f, -slop * 1.4f), 60)
            up()
        }
        cancel.assertDoesNotExist()
        node("deskPlate-Update").assertIsDisplayed()
    }

    @Test fun roundStyleKeepsBothLargePlatesSmoothAndTheChildrenCircular() {
        val folder = DeskItem("folder:1", 1, 0, 2, 2, members = listOf("Update", "Display"))
        mount(DeskLayout(4, listOf(folder, DeskItem("AppSettings", 1, 2, 2, 2))))
        rule.runOnIdle { storage.changeStyle(DeskStyle(corner = 2)) }
        rule.mainClock.advanceTimeBy(850)
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        for (id in listOf(folder.id, "AppSettings")) {
            val bounds = plate(id)
            val y = (bounds.bottom - bounds.height * .10f).roundToInt()
            val x = (bounds.left + bounds.width * .10f).roundToInt()
            val background = pixels[bounds.left.toInt(), bounds.bottom.toInt() - 1]
            val corner = pixels[x, y]
            val inside = pixels[bounds.center.x.toInt(), y]
            assertTrue("large plate $id lost the lower corner: $background $corner $inside",
                abs(corner.blue - inside.blue) < abs(corner.blue - background.blue))
        }
        val small = bounds("folderPreview-Update")
        val y = (small.top + small.height * .09f).roundToInt()
        val x = (small.left + small.width * .09f).roundToInt()
        assertTrue("child is no longer circular", pixels[x, y].blue + .1f < pixels[small.center.x.toInt(), y].blue)
    }

    @Test fun holdingFolderWithSnowKeepsFocusAndReusesWallpaperAfterClose() {
        val merged = checkNotNull(DeskLayout.initial(4, ids).merge(listOf("Update"), "AppSettings"))
        val folder = merged.items.first { it.folder }
        val layout = checkNotNull(merged.resize(folder.id, 2, 2))
        val depth = DeskDepth()
        mount(layout, winter = com.mi.oruviax.ui.winter.WinterState(), depth = depth)
        val wallpaper = rule.runOnIdle { checkNotNull(depth.wallpaper) }
        val root = node("deskSurface")
        val at = bounds("deskFolder").center - bounds("deskSurface").topLeft
        rule.mainClock.autoAdvance = false
        try {
            root.performTouchInput {
                down(at)
                moveTo(at + Offset(1f, 0f), delayMillis = holdMillis)
            }
            // Allow a real recomposition before UP. Sending all events in one
            // batch misses an ancestor's pointer node being removed mid-hold.
            rule.mainClock.advanceTimeBy(650)
            root.performTouchInput { up() }
            rule.mainClock.advanceTimeBy(350)
            node("deskMenu").assertIsDisplayed()
            rule.runOnIdle {
                assertEquals(folder.id, depth.editor?.focus)
                assertEquals(1f, depth.progress)
                assertEquals(1f, depth.lift)
                rule.activity.onBackPressedDispatcher.onBackPressed()
            }
            rule.mainClock.advanceTimeBy(1150)
            node("deskMenu").assertDoesNotExist()
            tap("deskFolder")
            rule.mainClock.advanceTimeBy(1100)
            node("folderPanel").assertIsDisplayed()
            rule.runOnIdle {
                assertEquals(1f, depth.folderMotion?.workspace?.value)
                rule.activity.onBackPressedDispatcher.onBackPressed()
            }
            rule.mainClock.advanceTimeBy(1200)
            node("folderPanel").assertDoesNotExist()
            node("mainFeatureSearch").assertIsDisplayed()
            rule.runOnIdle {
                assertEquals(null, depth.folderMotion)
                assertEquals(0f, depth.progress)
                assertTrue(wallpaper === depth.wallpaper && depth.wallpaperBounds?.isAttached == true)
            }
        } finally {
            rule.mainClock.autoAdvance = true
        }
        assertEquals(layout, saved())
    }

    // The menu has its own window. Map both corners so the plate's lift is included.
    private fun screenRect(tag: String): Rect {
        val node = node(tag).assertIsDisplayed().fetchSemanticsNode()
        return rule.runOnIdle {
            val c = node.layoutInfo.coordinates
            Rect(c.localToScreen(Offset.Zero), c.localToScreen(Offset(c.size.width.toFloat(), c.size.height.toFloat())))
        }
    }

    @Test fun shortcutCardKeepsBothInsetsAfterThePlateLifts() {
        val folder = DeskItem("folder:1", 0, 0, 2, 2, members = listOf("Display", "Update"))
        val wide = DeskItem("AppSettings", 0, 2, 2, 1)
        val depth = DeskDepth()
        val short = rule.activity.resources.configuration.screenHeightDp < 640
        mount(DeskLayout(4, listOf(folder, wide)), depth = depth)
        for (item in listOf(folder, wide)) {
            if (short && item == wide) {
                mount(DeskLayout(4, listOf(wide.copy(y = 0), folder.copy(y = 1))), depth = depth)
            }
            val tag = "deskPlate-" + item.id
            val rest = screenRect(tag)
            hold(if (item.folder) "deskFolder" else tag)
            rule.waitUntil(timeoutMillis = 2_000) { node("deskMenu").isDisplayed() }
            rule.mainClock.advanceTimeBy(1_000)
            val lifted = screenRect(tag)
            val card = screenRect("deskMenu") // Includes the 8 dp list caps, excludes the shadow.
            val density = rule.runOnIdle { depth.density }
            val growth = if (item.folder) rest.height * .02f else 6f * density * rest.height / rest.width
            assertEquals("lift $tag", rest.height + growth, lifted.height, 1.5f)
            val gap = maxOf(card.top - lifted.bottom, lifted.top - card.bottom)
            val half = 8f * density
            val expected = half.toInt() + half.roundToInt() - growth / 2f
            android.util.Log.i("DeskMenuSpacing", "$tag lifted=$lifted menu=$card gap=$gap expected=$expected")
            assertEquals("$tag lifted=$lifted menu=$card", expected, gap, 2f)
            finishEditing()
        }
    }

    @Test fun shortcutWindowShadowDoesNotCrossTheLiftedWidePlate() {
        // A high anchor puts the menu below the plate. A lower one puts its shadow
        // directly over the blue fill if it is still cast by the popup window.
        for (row in listOf(0, 2)) {
            val other = if (row == 0) 2 else 0
            val scene = DeskLayout(4, listOf(DeskItem("Display", 0, other), DeskItem("Update", 1, other + 1),
                DeskItem("AppSettings", 0, row, 2, 1)).sortedBy { it.y })
            mount(scene)
            hold("deskPlate-AppSettings")
            node("deskMenu").assertIsDisplayed()
            val rect = plate("AppSettings")
            val pixels = rule.onRoot().captureToImage().toPixelMap()
            // Stay clear of the central artwork, curved corners, outline and handle.
            for (fraction in listOf(.22f, .78f)) {
                val x = (rect.left + rect.width * fraction).roundToInt()
                val first = (rect.top + rect.height * .09f).roundToInt()
                val last = (rect.bottom - rect.height * .09f).roundToInt()
                val blue = (first..last).map { pixels[x, it].blue }
                assertTrue("missed the blue plate at $rect", pixels[x, rect.center.y.toInt()].blue > .75f)
                val jump = blue.zipWithNext { a, b -> abs(a - b) }.max()
                assertTrue("popup shadow clipped across the icon at row $row (jump=$jump)", jump < .035f)
                assertTrue("popup darkened the icon at row $row", blue.max() - blue.min() < .07f)
            }
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            node("deskMenu").assertDoesNotExist()
            assertEquals(scene, saved())
        }
    }

    @Test fun focusedIconMenuLaunchesItsDetailAndReturnsToTheSameCell() {
        val original = plate("Display")
        hold("deskPlate-Display")
        for (tag in listOf("deskMenu", "deskToggleSize", "deskMulti", "deskOpen", "deskInfo", "deskHandle")) {
            node(tag).assertIsDisplayed()
        }
        if (rule.activity.resources.configuration.screenWidthDp >= 248) {
            node("deskOpen").assertWidthIsEqualTo(216.dp)
        }
        node("deskOpen").assertHeightIsAtLeast(40.dp)
        node("deskDone").assertDoesNotExist()
        node("deskRestart").assertDoesNotExist()
        openDisplayAndReturn("deskOpen")
        node("deskMenu").assertDoesNotExist()
        assertEquals(original, plate("Display"))
    }

    @Test fun dragNameFadesAtTheSourceAndOnReturn() = checkNameFade(false)
    @Test fun openFolderChildNameFadesAtTheSourceAndOnReturn() = checkNameFade(true)

    private fun checkNameFade(inside: Boolean) {
        val depth = DeskDepth()
        val layout = if (inside) homeFolder() else DeskLayout.initial(4, ids)
        mount(layout, depth = depth, flow = false)
        rule.runOnIdle { storage.changeStyle(DeskFactoryStyle.copy(iconGlow = false)) }
        if (inside) tap("deskFolder")
        val root = node("deskSurface")
        val origin = bounds("deskSurface").topLeft
        val icon = (if (inside) bounds("deskChild-Update") else plate("Update")).translate(-origin)
        val start = icon.center
        fun ink(): Float {
            val pixels = root.captureToImage().toPixelMap()
            var brightest = 0f
            for (y in (icon.bottom + icon.height * .08f).roundToInt()..(icon.bottom + icon.height * .32f).roundToInt())
                for (x in icon.left.roundToInt() until icon.right.roundToInt())
                    brightest = maxOf(brightest, pixels[x, y].red)
            return brightest
        }
        val rest = ink()
        val timeout = deskHoldTimeout(ViewConfiguration.getLongPressTimeout().toLong())
        val clock = rule.mainClock
        clock.autoAdvance = false
        try {
            root.performTouchInput {
                down(start)
                moveBy(Offset(1f, 0f), timeout + 1L)
            }
            clock.advanceTimeBy(48)
            val fading = ink()
            root.performTouchInput { moveTo(start + Offset(0f, icon.height * 1.65f), 16L) }
            clock.advanceTimeBy(144)
            node("deskDrag-Update").assertExists()
            val held = ink()
            root.performTouchInput { cancel() }
            val drag = rule.runOnIdle { checkNotNull(depth.editor?.drag) }
            for (step in 1..50) {
                clock.advanceTimeByFrame()
                if (drag.labelsReady) break
            }
            clock.advanceTimeBy(64)
            val returning = ink()
            clock.advanceTimeBy(900)
            val restored = ink()
            val values = "inside=$inside name=$rest -> $fading -> $held -> $returning -> $restored"
            assertTrue(values, rest - held > .45f && fading in (held + .05f)..(rest - .05f) &&
                returning in (held + .05f)..(rest - .05f) && abs(restored - rest) < .06f)
        } finally {
            clock.autoAdvance = true
        }
        assertEquals(layout, saved())
    }

    @Test fun quickDragSkipsTheShortcutAndPageBlur() {
        val depth = DeskDepth()
        val layout = DeskLayout.initial(4, ids)
        mount(layout, depth = depth, flow = false)
        val root = node("deskSurface")
        val frame = bounds("deskSurface")
        val start = plate("Update").center - frame.topLeft
        val other = plate("AppSettings").translate(-frame.topLeft)
        val timeout = deskHoldTimeout(ViewConfiguration.getLongPressTimeout().toLong())
        val wallpaper = rule.runOnIdle { depth.wallpaper }
        val baseline = root.captureToImage().toPixelMap()
        val clock = rule.mainClock
        clock.autoAdvance = false
        try {
            // Real rendered frames between the timer and the drag. A single injection
            // batch skips composition and would miss a one-frame shortcut window.
            root.performTouchInput {
                down(start)
                moveTo(start + Offset(1f, 0f), delayMillis = timeout + 1L)
            }
            clock.advanceTimeBy(48)
            val focused = rule.runOnIdle { depth.id }
            val exposed = rule.runOnIdle { depth.progress }
            val menu = exists("deskMenu")
            val pixels = root.captureToImage().toPixelMap()
            root.performTouchInput { moveTo(start + Offset(0f, other.height * .55f), delayMillis = 16L) }
            clock.advanceTimeBy(32)
            node("deskDrag-Update").assertExists()
            val during = rule.runOnIdle { depth.progress }
            val samples = (1..9).flatMap { a -> (1..9).map { b ->
                val x = (other.left + other.width * a / 10f).roundToInt()
                val y = (other.top + other.height * b / 10f).roundToInt()
                abs(pixels[x, y].blue - baseline[x, y].blue)
            } }
            assertTrue("Unexpected focus=$focused menu=$menu blur=$exposed -> $during delta=${samples.max()}",
                focused == null && !menu && exposed == 0f && during == 0f && samples.max() < .04f)
            rule.runOnIdle { assertTrue(wallpaper === depth.wallpaper) }
        } finally {
            root.performTouchInput { cancel() }
            clock.autoAdvance = true
        }
        node("deskMenu").assertDoesNotExist()
        assertEquals(layout, saved())
        onGrid()
    }

    @Test fun stationaryHoldOpensAndInterruptedBlurOnlyFadesOut() {
        val depth = DeskDepth()
        val layout = DeskLayout.initial(4, ids)
        mount(layout, depth = depth)
        val root = node("deskSurface")
        val start = plate("Display").center - bounds("deskSurface").topLeft
        val timeout = deskHoldTimeout(ViewConfiguration.getLongPressTimeout().toLong())
        val clock = rule.mainClock
        clock.autoAdvance = false
        try {
            root.performTouchInput {
                down(start)
                moveTo(start + Offset(1f, 0f), delayMillis = timeout + 1)
            }
            // Let the timer open the menu without a second MOVE or an UP.
            clock.advanceTimeBy(240)
            node("deskMenu").assertExists()
            root.performTouchInput { moveTo(start + Offset(0f, height * .15f), delayMillis = 16L) }
            // Input advances the clock by delayMillis before delivering MOVE.
            // Sample at the handoff and check every rendered frame thereafter.
            var exposure = rule.runOnIdle {
                assertEquals("Display", depth.editor?.drag?.head?.id)
                depth.progress
            }
            assertTrue("Expected a partially focused page, got $exposure", exposure > 0f && exposure < 1f)
            repeat(28) {
                clock.advanceTimeByFrame()
                val next = rule.runOnIdle { depth.progress }
                assertTrue("Blur increased on handoff: $exposure -> $next", next <= exposure)
                exposure = next
            }
            assertEquals(0f, exposure)
            node("deskDrag-Display").assertExists()
            node("deskMenu").assertDoesNotExist()
        } finally {
            root.performTouchInput { cancel() }
            clock.autoAdvance = true
        }
        assertEquals(layout, saved())
    }

    @Test fun continuingTheOriginalHoldPastTheThresholdDragsInsteadOfInvokingAMenuRow() {
        val start = plate("Display").center
        val root = node("deskSurface")
        root.performTouchInput { down(start); moveTo(start + Offset(1f, 0f), delayMillis = holdMillis) }
        // Menu rows and the original touch live in separate Android windows.
        val row = node("deskMulti").assertIsDisplayed().fetchSemanticsNode()
        val end = row.layoutInfo.coordinates.localToScreen(Offset(row.size.width * .5f, row.size.height * .5f)) -
            root.fetchSemanticsNode().layoutInfo.coordinates.localToScreen(Offset.Zero)
        root.performTouchInput {
            for (step in 1..12) moveTo(start + (end - start) * (step / 12f), delayMillis = 24L)
            up()
        }
        node("deskMenu").assertDoesNotExist()
        node("deskDone").assertDoesNotExist()
        assertTrue(saved().items.single { it.id == "Display" }.y > 0)
        onGrid()
    }

    @Test fun lightAnimationDarkensAtRestingSizeAndResetsOnRelease() {
        val press = LauncherPress(light = true)
        rule.runOnUiThread {
            rule.activity.setContent { LaunchedEffect(press) { press.observe() } }
        }
        rule.waitForIdle()
        val down = PressInteraction.Press(Offset.Zero)
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnUiThread { assertTrue(press.source.tryEmit(down)) }
            rule.mainClock.advanceTimeBy(112)
            assertEquals(1f, press.scale, .001f)
            assertEquals(.5f, press.shade, .001f)
            rule.runOnUiThread { assertTrue(press.source.tryEmit(PressInteraction.Release(down))) }
            rule.mainClock.advanceTimeBy(112)
            assertEquals(1f, press.scale, .001f)
            assertEquals(0f, press.shade, .001f)
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun selectionActionsSlideInAndDisappearWhenFinished() {
        val depth = DeskDepth()
        mount(DeskLayout.initial(4, ids), depth = depth)
        rule.mainClock.autoAdvance = false
        try {
            // Start the clock at multi-select entry, independent of popup dismissal.
            rule.runOnUiThread { checkNotNull(depth.editor).multi() }
            rule.mainClock.advanceTimeBy(80)
            val entering = node("deskDone").fetchSemanticsNode().positionInRoot.y
            val badge = rule.onNode(hasTestTag("deskSelection") and
                hasAnyAncestor(hasTestTag("mainFeature-Display")), useUnmergedTree = true)
            val openingWidth = badge.fetchSemanticsNode().boundsInRoot.width
            rule.mainClock.advanceTimeBy(600)
            val settled = node("deskDone").assertIsDisplayed().fetchSemanticsNode().positionInRoot.y
            assertTrue(openingWidth > 0f && openingWidth < badge.fetchSemanticsNode().boundsInRoot.width)
            assertTrue("entering=$entering settled=$settled", entering > settled)
            node("deskDone").performTouchInput { click() }
            rule.mainClock.advanceTimeBy(64)
            node("deskDone").assertExists()
            rule.mainClock.advanceTimeBy(420)
            node("deskDone").assertDoesNotExist()
            badge.assertDoesNotExist()
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun blankHoldOpensLightActionsAndGroupingChangesTheirWidth() =
        checkSelectionCapsule(fromMenu = false)

    @Test fun menuOpensDarkActionsOverTheCatalogueAndGroupingChangesTheirWidth() =
        checkSelectionCapsule(fromMenu = true)

    private fun checkSelectionCapsule(fromMenu: Boolean) {
        val entries = if (fromMenu) catalogue else ids
        val shot = if (fromMenu) "actions-dark" else "actions-light"
        val depth = DeskDepth()
        val original = DeskLayout.initial(4, entries)
        mount(original, dark = fromMenu, preview = fromMenu, depth = depth)
        if (fromMenu) {
            // The full catalogue keeps app icons behind the glass.
            hold("deskPlate-${entries[0]}")
            rule.waitUntil(timeoutMillis = 2_000) { node("deskMulti").isDisplayed() }
            tap("deskMulti")
            node("deskMenu").assertDoesNotExist()
        } else {
            val blank = emptyRow() - bounds("deskSurface").topLeft
            node("deskSurface").performTouchInput { longClick(blank, holdMillis) }
            node("deskAll").assertIsDisplayed()
            node("deskMenu").assertDoesNotExist()
            tap("deskPlate-${entries[0]}")
        }
        val desk = rule.runOnIdle { checkNotNull(depth.editor) }
        rule.runOnIdle { assertEquals(entries.take(1), desk.selected) }
        node("deskGroup").assertDoesNotExist()
        val narrow = bounds("deskActions")
        captureFolder("$shot-one")
        rule.mainClock.autoAdvance = false
        try {
            fun toggleSecond(): Pair<Rect, Rect> {
                tap("deskPlate-${entries[1]}")
                rule.mainClock.advanceTimeBy(96)
                val moving = bounds("deskActions")
                rule.mainClock.advanceTimeBy(640)
                return moving to bounds("deskActions")
            }
            val (growing, wide) = toggleSecond()
            node("deskGroup").assertIsDisplayed()
            rule.runOnIdle { assertEquals(entries.take(2), desk.selected) }
            assertTrue("expanding $narrow -> $growing -> $wide",
                growing.width > narrow.width && growing.width < wide.width)
            assertEquals(narrow.center.x, wide.center.x, 1f)
            captureFolder("$shot-two")
            val (shrinking, restored) = toggleSecond()
            node("deskGroup").assertDoesNotExist()
            rule.runOnIdle { assertEquals(entries.take(1), desk.selected) }
            assertTrue("collapsing $wide -> $shrinking -> $restored",
                shrinking.width < wide.width && shrinking.width > restored.width)
            assertEquals(narrow.width, restored.width, 1f)
            val select = node("deskAll")
            select.performTouchInput { down(center) }
            rule.mainClock.advanceTimeBy(180)
            captureFolder("$shot-held")
            select.performTouchInput { up() }
            rule.mainClock.advanceTimeBy(500)
            rule.runOnIdle { assertEquals(entries.size, desk.selected.size) }
            val full = bounds("deskActions")
            assertEquals(narrow.center.x, full.center.x, 1f)
            captureFolder("$shot-all")
            tap("deskAll")
            rule.mainClock.advanceTimeBy(500)
            rule.runOnIdle { assertTrue(desk.selected.isEmpty()) }
            node("deskGroup").assertDoesNotExist()
            tap("deskDone")
            rule.mainClock.advanceTimeBy(64)
            node("deskActions").assertExists()
            val interactive = hasAnyAncestor(hasTestTag("deskActions")) and hasClickAction() and isEnabled()
            rule.onAllNodes(interactive, useUnmergedTree = true).assertCountEquals(0)
            rule.mainClock.advanceTimeBy(600)
            node("deskActions").assertDoesNotExist()
        } finally {
            rule.mainClock.autoAdvance = true
        }
        rule.runOnIdle {
            assertTrue(!desk.multiple && desk.selected.isEmpty())
            assertEquals(original, storage.load(4, entries))
        }
        onGrid()
    }

    @Test fun slidingAcrossShortcutRowsOnlyRunsTheReleasedAction() {
        val original = saved()
        hold("deskPlate-Display")
        val delta = bounds("deskMulti").center - bounds("deskOpen").center
        node("deskOpen").performTouchInput {
            down(center)
            for (i in 1..10) moveTo(center + delta * (i / 10f), delayMillis = 20L)
            up()
        }
        node("deskMenu").assertDoesNotExist()
        node("deskDone").assertIsDisplayed()
        finishEditing()
        assertEquals(original, saved())
    }

    @Test fun appShortcutsDispatchOnlyActionsSuppliedByTheTarget() {
        val events = mutableListOf<String>()
        val target = DeskAppTarget("test.shortcut", { events += "open" }, { events += "restart" })
        mount(DeskLayout.initial(4, ids), mapOf(FeatureTile.Update to target))
        hold("deskPlate-Update")
        node("deskReoptimize").assertDoesNotExist()
        tap("deskOpen")
        hold("deskPlate-Update")
        tap("deskRestart")
        hold("deskPlate-Display")
        node("deskRestart").assertDoesNotExist()
        node("deskReoptimize").assertDoesNotExist()
        finishEditing()
        assertEquals(listOf("open", "restart"), events)
    }

    @Test fun featureRestartKeepsOpenPointingToTheInternalPage() {
        val tile = FeatureTile.valueOf(ONextBoxFeature.Desktop.name)
        var restarts = 0
        val target = DeskAppTarget("test.shortcut", restartScope = { restarts++ })
        mount(DeskLayout.initial(4, catalogue), mapOf(tile to target), preview = true, flow = false)

        hold("deskPlate-${tile.name}")
        tap("deskRestart")
        node("deskMenu").assertDoesNotExist()
        onGrid()
        assertEquals(1, restarts)

        hold("deskPlate-${tile.name}")
        tap("deskOpen")
        node("deskDetail-${tile.destination}").assertIsDisplayed()
        assertEquals(1, restarts)
    }

    @Test fun folderScrimUsesTheSelectedThemeEvenWhenTheDarkCardIsTranslucentWhite() {
        val layout = checkNotNull(DeskLayout.initial(4, ids).merge(listOf("Update"), "AppSettings"))
        for (dark in listOf(true, false)) {
            mount(layout, dark = dark)
            tap("deskFolder")
            node("folderPanel").assertIsDisplayed()
            val px = node("deskSurface").captureToImage().toPixelMap()
            // A clear patch far from icons, system bars and the folder title.
            val luminance = px[px.width / 12, px.height * 2 / 3].luminance()
            assertTrue("dark=$dark folder background luminance=$luminance",
                if (dark) luminance < .05f else luminance > .8f)
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            node("folderPanel").assertDoesNotExist()
        }
    }

    @Test fun shortcutInAnOpenFolderDoesNotResizeOrCloseItsParent() {
        drag(plate("Update").center, plate("Display").center)
        val original = saved()
        tap("deskFolder")
        hold("deskChild-Display")
        node("deskMenu").assertIsDisplayed()
        node("deskToggleSize").assertDoesNotExist()
        finishEditing()
        node("folderPanel").assertIsDisplayed()
        hold("deskChild-Display")
        openDisplayAndReturn("deskOpen")
        node("folderPanel").assertIsDisplayed()
        assertEquals(original, saved())
    }

    @Test fun folderMenuRenamesAndChangesTheLargePreviewWithoutChangingItsContents() {
        drag(plate("Update").center, plate("Display").center)
        val folder = saved().items.single { it.folder }
        hold("deskFolder")
        tap("deskRename")
        node("folderRename").assertIsDisplayed().performTextReplacement("工具箱")
        node("folderRename").performImeAction()
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        hold("deskFolder")
        tap("deskToggleSize")
        node("deskMenu").assertDoesNotExist()
        hold("deskFolder")
        node("deskOpenFolder").assertIsDisplayed()
        tap("deskStyle-0")
        node("deskMenu").assertIsDisplayed()
        tap("deskStyle-2")
        node("deskMenu").assertDoesNotExist()
        val current = saved().items.single { it.folder }
        assertEquals(folder.members, current.members)
        assertEquals("工具箱", current.title)
        assertEquals(2, current.style)
        hold("deskFolder")
        tap("deskToggleSize")
        node("deskStyle-2").assertDoesNotExist()
        finishEditing()
        assertEquals(1, saved().items.single { it.folder }.w)
    }

    @Test fun expandedFolderMenusOnlyOfferApplicableActionsAndOpenTheRightFolder() {
        for ((w, h) in listOf(2 to 1, 1 to 2, 2 to 2)) {
            val layout = DeskLayout(4, listOf(DeskItem("Display", 0, 0),
                DeskItem("folder:1", 1, 0, w, h, members = listOf("Update", "AppSettings"))))
            mount(layout)
            hold("deskFolder")
            if (w == h) {
                node("deskStyle-0").assertIsSelected().assertHeightIsEqualTo(40.dp)
                node("deskStyle-1").assertIsNotSelected()
                node("deskStyle-2").assertIsNotSelected()
                assertTrue(bounds("deskStyle-0").bottom < bounds("deskToggleSize").top)
                assertTrue(bounds("deskToggleSize").center.y < bounds("deskOpenFolder").center.y)
            } else {
                node("deskStyle-0").assertDoesNotExist()
                node("deskToggleSize").assertDoesNotExist()
            }
            assertTrue(bounds("deskOpenFolder").center.y < bounds("deskRename").center.y)
            assertTrue(bounds("deskRename").center.y < bounds("deskDissolve").center.y)
            tap("deskOpenFolder")
            node("deskMenu").assertDoesNotExist()
            node("folderPanel").assertIsDisplayed()
            node("folderItem-Update").assertIsDisplayed()
            assertEquals(layout, saved())
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            node("folderPanel").assertDoesNotExist()
        }
    }

    @Test fun folderChoiceSlideIgnoresGuttersAndCommitsOnlyTheReleaseTarget() {
        val folder = DeskItem("folder:1", 1, 0, 2, 2, members = listOf("Update", "AppSettings"))
        val layout = DeskLayout(4, listOf(DeskItem("Display", 0, 0), folder))
        mount(layout)
        hold("deskFolder")
        val first = bounds("deskStyle-0")
        val second = bounds("deskStyle-1")
        val gutter = Offset((first.right + second.left) * .5f, first.center.y)
        fun slide(end: Offset) {
            val start = bounds("deskToggleSize").center
            node("deskToggleSize").performTouchInput {
                down(center)
                moveTo(center + first.center - start, delayMillis = 60L)
                moveTo(center + end - start, delayMillis = 60L)
                up()
            }
        }
        slide(gutter)
        node("deskStyle-0").assertIsSelected()
        assertEquals(layout, saved())
        slide(second.center)
        node("deskMenu").assertDoesNotExist()
        assertEquals(folder.copy(style = 1), saved().items.single { it.folder })
    }

    @Test fun touchingAnotherIconDismissesTheMenuWithoutLaunchingIt() {
        val original = saved()
        hold("deskPlate-Display")
        node("deskMenu").assertIsDisplayed()
        tap("deskPlate-AppSettings")
        node("deskMenu").assertDoesNotExist()
        node("deskHandle").assertDoesNotExist()
        node("deskDetail-AppSettings").assertDoesNotExist()
        assertEquals(original, saved())
        onGrid()
    }

    @Test fun backWhileHoveringDoesNotRecreateADragOnRelease() {
        val original = saved()
        // The fading shortcut menu can own a second Compose root during
        // handoff. Continue dispatching to the original gesture surface.
        val root = node("deskSurface")
        val origin = bounds("deskSurface").topLeft
        val start = plate("Update").center - origin
        val end = plate("Display").center - origin
        rule.mainClock.autoAdvance = false
        try {
            root.performTouchInput {
                down(start)
                advanceEventTime(holdMillis)
                moveTo(start + Offset(1f, 0f))
                moveTo(end, delayMillis = 180)
            }
            rule.mainClock.advanceTimeBy(80L)
            node("deskDrag-Update").assertExists()
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.mainClock.advanceTimeBy(60L)
            node("deskDrag-Update").assertDoesNotExist()
            root.performTouchInput { up() }
        } finally {
            rule.mainClock.autoAdvance = true
        }
        assertEquals(original, saved())
        node("deskMenu").assertDoesNotExist()
        node("deskFolder").assertDoesNotExist()
        onGrid()
    }

    @Test fun dragArtworkStaysAboveTheBrushHeadingSearchAndBar() {
        val original = saved()
        val root = node("deskSurface")
        val frame = bounds("deskSurface")
        val icon = plate("Update")
        val start = icon.center - frame.topLeft
        // The other title size is measured but not placed during this frame.
        val title = rule.onAllNodesWithText(rule.activity.getString(R.string.tab_features), useUnmergedTree = true)
            .fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }.minBy { it.boundsInRoot.top }.boundsInRoot
        val targets = mapOf(
            "brush" to bounds("deskStyleButton").center,
            "heading" to title.center,
            "search" to bounds("mainFeatureSearch").center,
            "bottom bar" to bounds("standardBottomBarSurface").center,
        )
        // Compare the actual composited plate against the same lifted icon over
        // empty space. A semantics or zIndex check alone misses a sampling layer
        // that composites the glass over the icon in the same frame.
        fun patch(point: Offset): List<androidx.compose.ui.graphics.Color> {
            val at = point - frame.topLeft
            root.performTouchInput { moveTo(at, delayMillis = 40L) }
            rule.mainClock.advanceTimeBy(128)
            node("deskDrag-Update").assertIsDisplayed()
            val pixels = root.captureToImage().toPixelMap()
            return buildList {
                for (dy in -8..8) for (dx in -8..8) {
                    add(pixels[(at.x + dx * icon.width / 24).roundToInt(),
                        (at.y + dy * icon.height / 24).roundToInt()])
                }
            }
        }
        rule.mainClock.autoAdvance = false
        try {
            root.performTouchInput {
                down(start)
                advanceEventTime(holdMillis)
                moveTo(start + Offset(1f, 0f))
                moveTo(frame.center - frame.topLeft, delayMillis = 140)
            }
            rule.mainClock.advanceTimeBy(840)
            val reference = patch(frame.center)
            assertTrue(reference.maxOf { it.luminance() } - reference.minOf { it.luminance() } > .1f)
            for ((part, point) in targets) {
                val actual = patch(point)
                val error = reference.zip(actual) { a, b ->
                    maxOf(abs(a.red - b.red), abs(a.green - b.green), abs(a.blue - b.blue))
                }.average()
                assertTrue("$part covered the moving icon (mean color error $error)", error < .04)
            }
            root.performTouchInput { up() }
        } finally {
            rule.mainClock.autoAdvance = true
        }
        node("deskDrag-Update").assertDoesNotExist()
        assertEquals(original, saved())
        onGrid()
    }

    @Test fun dropHintMatchesSmoothIcon() = checkDropHint(0)
    @Test fun dropHintMatchesOvalIcon() = checkDropHint(1)
    @Test fun dropHintMatchesRoundIcon() = checkDropHint(2)
    @Test fun dropHintMatchesWideIcon() = checkDropHint(2, 2, 1)
    @Test fun dropHintMatchesTallIcon() = checkDropHint(2, 1, 2)
    @Test fun dropHintMatchesLargeIcon() = checkDropHint(2, 2, 2)

    private fun checkDropHint(corner: Int, w: Int = 1, h: Int = 1) {
        val depth = DeskDepth()
        val app = DeskItem("Update", 0, 0, w, h)
        val original = DeskLayout(4, listOf(app, DeskItem("Display", 2, 0), DeskItem("AppSettings", 3, 0)))
        mount(original, depth = depth, flow = false)
        rule.runOnIdle { storage.changeStyle(DeskFactoryStyle.copy(corner = corner, iconGlow = false)) }
        val source = plate(app.id)
        val desk = rule.runOnIdle { checkNotNull(depth.editor) }
        val grid = rule.runOnIdle { checkNotNull(desk.metrics) }
        val root = node("deskSurface")
        val origin = bounds("deskSurface").topLeft
        val target = app.copy(x = 1, y = 2)
        val destination = grid.plate(target)
        val before = rule.onRoot().captureToImage().toPixelMap()
        rule.mainClock.autoAdvance = false
        try {
            // Displace the lifted artwork within the same cell to expose both left corners.
            root.performTouchInput {
                down(source.center - origin)
                moveBy(Offset(1f, 0f), holdMillis)
                moveTo(destination.center - origin + Offset(grid.cell.width * .43f, 0f), 150L)
            }
            rule.mainClock.advanceTimeBy(1_000L)
            rule.runOnIdle { assertEquals(target, desk.drag?.dropHint) }
            captureFolder("hint-$corner-$w-$h")
            val pixels = rule.onRoot().captureToImage().toPixelMap()
            val name = "corner=$corner span=${w}x$h"
            // Measure the visible edge on the actual GPU output. A generic software
            // border can diverge from the native G2 mask even with the same radius.
            for (bottom in listOf(false, true)) {
                fun y(box: Rect, d: Int) = if (bottom) box.bottom.roundToInt() - 1 - d else box.top.roundToInt() + d
                val scan = 0..(grid.side * .26f).roundToInt()
                val icon = scan.first { before[source.left.roundToInt() + it, y(source, it)].blue > .35f }
                val edge = scan.filter { pixels[destination.left.roundToInt() + it, y(destination, it)].red > .08f }
                assertTrue("$name bottom=$bottom icon=$icon stroke=$edge",
                    edge.isNotEmpty() && abs(edge.first() - icon) <= 2 && edge.size in 1..4)
            }
        } finally {
            root.performTouchInput { cancel() }
            rule.mainClock.autoAdvance = true
        }
        assertEquals(original, saved())
    }

    @Test fun batchDropHintTracksCornerChangesAtTheSameCell() {
        val depth = DeskDepth()
        val layout = DeskLayout.initial(4, ids)
        mount(layout, depth = depth, flow = false)
        val style = DeskFactoryStyle.copy(iconGlow = false)
        rule.runOnIdle { storage.changeStyle(style) }
        selectTwo()
        val grid = rule.runOnIdle { checkNotNull(depth.editor?.metrics) }
        val root = node("deskSurface")
        val origin = bounds("deskSurface").topLeft
        val source = plate("Update").center
        val target = DeskItem("Update", 1, 2)
        val dest = grid.plate(target)
        rule.mainClock.autoAdvance = false
        try {
            root.performTouchInput {
                down(source - origin)
                moveBy(Offset(1f, 0f), holdMillis)
                moveTo(dest.center - origin + Offset(grid.cell.width * .43f, 0f), 150L)
            }
            rule.mainClock.advanceTimeBy(1_000)
            val edges = listOf(0, 2, 1, 0).map { corner ->
                rule.runOnIdle { storage.changeStyle(style.copy(corner = corner)) }
                rule.mainClock.advanceTimeBy(450)
                rule.runOnIdle {
                    assertEquals(target, depth.editor?.drag?.dropHint)
                    assertEquals(2, depth.editor?.drag?.ids?.size)
                }
                val pixels = rule.onRoot().captureToImage().toPixelMap()
                (0..(grid.side * .26f).roundToInt()).first {
                    pixels[dest.left.roundToInt() + it, dest.top.roundToInt() + it].red > .08f
                }
            }
            assertTrue("Expected smooth, circle, oval, smooth again: $edges",
                edges[0] < edges[2] && edges[2] < edges[1] && abs(edges[0] - edges[3]) <= 1)
        } finally {
            root.performTouchInput { cancel() }
            rule.mainClock.autoAdvance = true
        }
        assertEquals(layout, saved())
    }

    private fun holdCatalogue(shiftRows: Int = 0, check: (DeskEditor, SemanticsNodeInteraction, Rect) -> Unit) {
        val depth = DeskDepth()
        val original = DeskLayout.initial(4, catalogue)
        // A flat wallpaper makes an empty plate directly comparable with its gutter.
        mount(original, depth = depth, preview = true, flow = false)
        rule.runOnIdle { storage.changeStyle(DeskFactoryStyle) }
        val head = catalogue.first()
        hold("deskPlate-$head")
        rule.waitUntil(2_000) { node("deskMulti").isDisplayed() }
        tap("deskMulti")
        tap("deskAll")
        val editor = rule.runOnIdle { checkNotNull(depth.editor) }
        val frame = bounds("deskSurface")
        val root = node("deskSurface")
        val icon = plate(head)
        val start = icon.center - frame.topLeft
        rule.mainClock.autoAdvance = false
        try {
            root.performTouchInput {
                down(start)
                moveBy(Offset(1f, 0f), holdMillis)
                moveTo(start + Offset(icon.width * .25f, 0f), 100)
            }
            rule.mainClock.advanceTimeBy(1_100)
            rule.runOnIdle { assertEquals(catalogue.size, editor.drag?.ids?.size) }
            node("deskCount").assertIsDisplayed()
            check(editor, root, frame)
            rule.mainClock.advanceTimeBy(1_600)
        } finally {
            rule.mainClock.autoAdvance = true
        }
        rule.runOnIdle {
            assertEquals(null, editor.drag)
            val expected = original.copy(items = original.items.map { it.copy(y = it.y + shiftRows) })
            assertEquals(expected, storage.load(4, catalogue))
        }
        onGrid()
    }

    @Test fun allSelectedDragLeavesTheBackgroundClear() = holdCatalogue { desk, root, frame ->
        val centers = rule.runOnIdle {
            val grid = checkNotNull(desk.metrics)
            desk.candidate.items.filter { it.y in 1..3 }.map {
                val center = grid.plate(it).center - frame.topLeft
                center to (center - Offset(grid.cell.width / 2f, 0f))
            }.filter { it.first.y < desk.viewportBottom }
        }
        captureFolder("batch-background")
        val pixels = root.captureToImage().toPixelMap()
        fun color(p: Offset) = pixels[p.x.roundToInt(), p.y.roundToInt()]
        val tinted = centers.count { (center, gutter) ->
            val a = color(center)
            val b = color(gutter)
            maxOf(abs(a.red - b.red), abs(a.green - b.green), abs(a.blue - b.blue)) > .045f
        }
        root.performTouchInput { cancel() }
        assertTrue("Repeated drag plates: $tinted of ${centers.size}", centers.size >= 4 && tinted <= 1)
    }

    private fun selectedTabInk(bar: Rect): Set<Int> {
        // Find the selected tab's ink in the actual rendered frame. Ignore all
        // backdrop pixels, which must change when art passes behind live glass.
        val target = Offset(bar.left + bar.width / 6f, bar.center.y)
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        val r = (bar.height * .42f).roundToInt()
        return buildSet {
            for (dy in -r..r step 2) for (dx in -r..r step 2) {
                val pixel = pixels[target.x.roundToInt() + dx, target.y.roundToInt() + dy]
                if (minOf(pixel.red, pixel.green, pixel.blue) > .70f) add(dy * 10000 + dx)
            }
        }
    }

    @Test fun allSelectedDropPassesBehindTheBottomBar() = holdCatalogue(shiftRows = 1) { desk, root, frame ->
        val bar = bounds("standardBottomBarSurface")
        val idle = selectedTabInk(bar)
        val next = rule.runOnIdle {
            checkNotNull(desk.metrics).plate(checkNotNull(desk.item(catalogue.first())).copy(y = 1)).center
        }
        root.performTouchInput { moveTo(next - frame.topLeft, 150L) }
        rule.mainClock.advanceTimeBy(1_200)
        rule.runOnIdle { assertEquals(null, desk.drag?.dropHint) } // A selected follower occupies this cell.
        root.performTouchInput { up() }
        rule.mainClock.advanceTimeBy(112)
        rule.runOnIdle { assertTrue(desk.drag?.returning == false) }
        val crossing = rule.onAllNodes(SemanticsMatcher("landing") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("deskLanding-") == true
        }, useUnmergedTree = true).fetchSemanticsNodes().any { it.boundsInRoot.overlaps(bar) }
        assertTrue("Expected followers crossing the bar", crossing)
        captureFolder("batch-drop")
        val visible = selectedTabInk(bar).intersect(idle).size
        assertTrue("Tab hidden during drop: $visible of ${idle.size}", idle.size > 20 && visible > idle.size * .85f)
    }

    @Test fun allSelectedReturnPassesBehindTheBottomBar() = holdCatalogue { desk, root, frame ->
        val bar = bounds("standardBottomBarSurface")
        val target = Offset(bar.left + bar.width / 6f, bar.center.y)
        val clock = rule.mainClock
        val idle = selectedTabInk(bar)
        root.performTouchInput { moveTo(target - frame.topLeft, 120L) }
        clock.advanceTimeBy(1_300)
        val occluded = idle - selectedTabInk(bar)
        captureFolder("batch-held")
        root.performTouchInput { up() }
        clock.advanceTimeBy(32)
        rule.runOnIdle { assertTrue(desk.drag?.returning == true) }
        node("deskLanding-${catalogue.first()}").assertExists()
        val restored = selectedTabInk(bar).intersect(occluded).size
        captureFolder("batch-return")
        clock.advanceTimeBy(80)
        val midway = selectedTabInk(bar).intersect(occluded).size
        captureFolder("batch-midway")
        assertTrue("Tab must be covered during drag: ${occluded.size} of ${idle.size}",
            occluded.size > 20 && occluded.size > idle.size * .15f)
        assertTrue("Tab hidden on return: $restored then $midway of ${occluded.size}",
            minOf(restored, midway) > occluded.size * .85f)
    }

    @Test fun landingArtKeepsTheGlowBeyondAllFourEdges() {
        val root = node("deskSurface")
        val frame = bounds("deskSurface")
        val start = plate("Update").center - frame.topLeft
        val target = start + Offset(0f, bounds("mainFeature-Update").height * 1.85f)
        rule.mainClock.autoAdvance = false
        try {
            root.performTouchInput {
                down(start)
                advanceEventTime(holdMillis)
                moveTo(start + Offset(1f, 0f))
                moveTo(target, delayMillis = 140)
            }
            rule.mainClock.advanceTimeBy(800)
            node("deskDrag-Update").assertIsDisplayed()
            root.performTouchInput { up() }
            // Pause during the opacity transition, before the grid takes over.
            rule.mainClock.advanceTimeBy(112)
            val rect = bounds("deskLanding-Update").translate(-frame.topLeft)
            val pixels = root.captureToImage().toPixelMap()
            // The test workspace has a flat, dark background. A tightly cropped
            // layer loses the colored halo just outside its rectangular bounds.
            fun brightness(p: Offset): Float {
                val c = pixels[p.x.roundToInt(), p.y.roundToInt()]
                return maxOf(c.red, c.green, c.blue)
            }
            for (axis in listOf(Offset(1f, 0f), Offset(-1f, 0f), Offset(0f, 1f), Offset(0f, -1f))) {
                val near = brightness(rect.center + axis * (rect.width * .53f))
                val far = brightness(rect.center + axis * (rect.width * .76f))
                check(near - far > .05f) { "Clipped halo at $axis: near=$near far=$far plate=$rect" }
            }
        } finally {
            rule.mainClock.autoAdvance = true
        }
        node("deskLanding-Update").assertDoesNotExist()
        onGrid()
    }

    @Test fun dropOnSearchAndSelectAllWithACollapsedFolderLeaveHiddenItemsAlone() {
        val original = saved()
        drag(plate("Display").center, bounds("mainFeatureSearch").center)
        assertEquals(original, saved())
        finishEditing()
        val vacant = emptyRow()
        drag(plate("Update").center, plate("Display").center)
        val folder = saved().items.single { it.folder }
        hold("deskPlate-AppSettings")
        tap("deskMulti")
        tap("deskAll")
        tap("deskAll")
        drag(plate("AppSettings").center, vacant)
        assertEquals(folder, saved().items.single { it.folder })
    }

    @Test fun circularGripKeepsItsPhysicalStrokeWhileTheTileIsLifted() = checkLiftedGrip(folder = false)

    @Test fun foldersKeepTheSameGripAsAnAppAtEverySpan() = checkLiftedGrip(folder = true)

    private fun checkLiftedGrip(folder: Boolean) {
        val density = rule.activity.resources.displayMetrics.density
        for ((w, h) in listOf(1 to 1, 2 to 1, 1 to 2, 2 to 2)) {
            val target = if (folder) DeskItem("folder:1", 1, 2, w, h, members = listOf("Update", "AppSettings"))
                else DeskItem("AppSettings", 1, 2, w, h)
            val items = buildList {
                add(DeskItem("Display", 0, 0))
                if (!folder) add(DeskItem("Update", 1, 0))
                add(target)
            }
            mount(DeskLayout(4, items))
            rule.runOnIdle { storage.changeStyle(DeskStyle(corner = 2)) }
            val original = plate(target.id)
            hold("deskPlate-" + target.id)
            val lifted = plate(target.id)
            val pixels = rule.onRoot().captureToImage().toPixelMap()
            val r = 28f * density * (lifted.width / original.width)
            val center = lifted.bottomRight - Offset(r - density, r - density)
            fun thickness(angle: Double): Int {
                val a = Math.toRadians(angle)
                val axis = Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat())
                val range = (5f * density).roundToInt()
                return (-range..range).count { delta ->
                    val p = center + axis * (r + delta)
                    val c = pixels[p.x.roundToInt(), p.y.roundToInt()]
                    minOf(c.red, c.green, c.blue) > .82f
                }
            }
            assertEquals("grip thickness for $w × $h", 6 * density, thickness(45.0).toFloat(), 2f)
            for (end in listOf(5.0, 85.0)) {
                assertEquals("sweep for $w × $h at $end", w == 2 && h == 2, thickness(end) > 0)
            }
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        }
    }

    @Test fun placingOnAnExtendedReceiverInheritsItsSizeAndCommitsTheFirstSlotOnRelease() {
        mount(DeskLayout(4, listOf(DeskItem("Update", 1, 0, 2, 1),
            DeskItem("Display", 0, 1), DeskItem("AppSettings", 1, 2, 1, 2))))
        val root = node("deskSurface")
        val origin = bounds("deskSurface").topLeft
        val receiver = plate("Update")
        val start = plate("AppSettings").center - origin
        rule.mainClock.autoAdvance = false
        try {
            root.performTouchInput {
                down(start)
                moveTo(start + Offset(1f, 0f), delayMillis = holdMillis)
                moveTo(receiver.center - origin, delayMillis = 140)
            }
            rule.mainClock.advanceTimeBy(352)
            val hovered = bounds("deskReceiver-Update")
            assertTrue(hovered.width < receiver.width * .4f)
            root.performTouchInput { up() }
            rule.mainClock.advanceTimeBy(48)
            val entered = bounds("folderPreview-Update")
            assertTrue(entered.width < hovered.width)
            assertEquals(entered.width, entered.height, 1f)
            rule.mainClock.advanceTimeBy(704)
            assertEquals(entered, bounds("folderPreview-Update"))
            val folder = saved().items.single { it.folder }
            assertEquals(listOf("Update", "AppSettings"), folder.members)
            assertEquals(2 to 1, folder.w to folder.h)
            assertEquals(receiver, plate(folder.id))
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    private fun halo(pixels: androidx.compose.ui.graphics.PixelMap, center: Offset, side: Float, compact: Boolean): Float {
        val x = center.x.roundToInt()
        val y = (center.y + side * if (compact) .55f else .62f).roundToInt()
        val sample = pixels[x, y]
        return sample.blue - sample.red
    }

    @Test fun movingAnEntireFolderCarriesItsGlowThroughRelease() {
        val folder = DeskItem("folder:1", 1, 0, 2, 2, members = ids)
        mount(DeskLayout(4, listOf(folder)))
        val root = node("deskSurface")
        val plate = plate(folder.id)
        val slot = bounds("folderPreview-Display")
        val resting = halo(rule.onRoot().captureToImage().toPixelMap(), slot.center, slot.width, false)
        assertTrue("no resting glow: $resting", resting > .025f)
        val start = plate.center - bounds("deskSurface").topLeft
        rule.mainClock.autoAdvance = false
        try {
            root.performTouchInput {
                down(start)
                advanceEventTime(holdMillis)
                moveTo(start + Offset(1f, 0f))
                moveTo(start + Offset(0f, plate.height * 1.25f), delayMillis = 140)
            }
            rule.mainClock.advanceTimeBy(800)
            fun checkPreview(tag: String) {
                val box = bounds(tag)
                val scale = box.width / plate.width
                val center = box.center + (slot.center - plate.center) * scale
                val glow = halo(rule.onRoot().captureToImage().toPixelMap(), center, slot.width * scale, false)
                assertTrue("lost glow in $tag: $glow / $resting", glow > resting * .5f)
            }
            checkPreview("deskDrag-folder:1")
            root.performTouchInput { up() }
            for (dt in listOf(64, 128, 224, 144)) {
                rule.mainClock.advanceTimeBy(dt.toLong())
                checkPreview("deskLanding-folder:1")
                if (dt == 128) assertEquals("folder drop trough", plate.width * .9f,
                    bounds("deskLanding-folder:1").width, 2f)
            }
            rule.mainClock.advanceTimeBy(240)
            node("deskLanding-folder:1").assertDoesNotExist()
            val final = bounds("folderPreview-Display")
            assertEquals(resting, halo(rule.onRoot().captureToImage().toPixelMap(), final.center, final.width, false), .02f)
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun returningChildrenStayOpaqueAndHaveOnlyOneOwner() {
        for ((w, h) in listOf(2 to 2, 1 to 1, 2 to 1, 1 to 2)) {
            val depth = DeskDepth()
            val folder = DeskItem("folder:1", 1, 2, w, h,
                members = listOf("Display", "Update", "AppSettings"))
            mount(DeskLayout(4, listOf(folder)), depth = depth)
            val destination = bounds("folderPreview-AppSettings")
            val first = bounds("folderPreview-Display")
            val bar = bounds("standardBottomBarSurface")
            val glow = halo(rule.onRoot().captureToImage().toPixelMap(), first.center, first.width, folder.smallFolder)
            assertTrue("no resting glow at $w x $h", glow > .015f)
            rule.runOnIdle { checkNotNull(depth.editor).openFolder(folder.id) }
            val origin = bounds("deskChild-AppSettings")
            rule.mainClock.autoAdvance = false
            try {
                rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
                rule.mainClock.advanceTimeBy(128)
                val moving = bounds("deskChild-AppSettings")
                val returningBar = bounds("standardBottomBarSurface")
                val scale = rule.runOnIdle { checkNotNull(depth.folderMotion).workspaceScale }
                assertTrue("bottom bar stayed at rest", scale < 1f && returningBar.center.y < bar.center.y)
                assertEquals("bottom bar scale", bar.width * scale, returningBar.width, 1.5f)
                assertTrue(moving.center.y > origin.center.y && moving.center.y < destination.center.y)
                // The static copy must not already be visible below the moving one.
                val stage = rule.onRoot().captureToImage().toPixelMap()
                val slot = bounds("folderPreview-AppSettings").center
                val blank = stage[slot.x.roundToInt(), slot.y.roundToInt()]
                assertTrue("duplicate at $w x $h, $blank", blank.blue - blank.red < .26f)
                rule.mainClock.advanceTimeBy(144)
                val near = bounds("deskChild-AppSettings")
                val pixels = rule.onRoot().captureToImage().toPixelMap()
                val ink = pixels[near.center.x.roundToInt(), near.center.y.roundToInt()]
                assertTrue("faded before landing $w x $h, $ink", ink.blue > .9f)
                rule.mainClock.advanceTimeBy(80)
                val last = bounds("deskChild-AppSettings")
                assertTrue("missed target $last $destination",
                    (last.center - destination.center).getDistance() < 20f)
                assertEquals(destination.width, last.width, 4f)
                // The 400 ms workspace fade ends before the long return
                // springs settle. No empty or badly blurred slot at handoff.
                for (time in listOf(448, 544, 640, 736)) {
                    rule.mainClock.advanceTimeBy(96)
                    val image = rule.onRoot().captureToImage().toPixelMap()
                    val point = destination.center
                    val pixel = image[point.x.roundToInt(), point.y.roundToInt()]
                    assertTrue("empty slot $w x $h at $time ms, $pixel", pixel.blue > .84f)
                    val returning = halo(image, first.center, first.width, folder.smallFolder)
                    assertTrue("lost glow $w x $h at $time ms: $returning / $glow", returning > glow * .5f)
                }
                rule.mainClock.advanceTimeBy(336)
                node("folderPanel").assertDoesNotExist()
                assertEquals(destination, bounds("folderPreview-AppSettings"))
            } finally {
                rule.mainClock.autoAdvance = true
            }
        }
    }

    private fun checkLandingLayers(w: Int, h: Int): Float {
        val frame = bounds("deskLanding-AppSettings")
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        fun red(x: Float, y: Float) = pixels[(frame.center.x + frame.width * x).toInt(),
            (frame.center.y + frame.height * y).toInt()].red
        // The centre stroke is present in both bitmaps. On the long axis
        // the outer stroke belongs only to the underlying 1×1 drawable.
        val centre = red(0f, 0f)
        val plate = red(0f, .34f)
        assertTrue("no centre stroke in $frame", centre - plate > .32f)
        val outer = if (h == 1) red(-.20f, 0f) else red(.12f, 6f * 34f / (54f * 24f))
        if (w != h) assertTrue("missing 1×1 underlayer at $frame: $outer/$plate", outer > plate + .04f)
        return centre - outer
    }

    @Test fun boundAppUsesSeparateSizedArtworkAndTheNormalIconInFolderPreviews() {
        val app = DeskAppTarget("com.android.settings", {}, activityName = ".Settings")
        val fallback = DeskAppTarget(rule.activity.packageName, {})
        val folder = DeskItem("folder:1", 1, 0, 2, 2, members = listOf("Display", "Update"))
        mount(DeskLayout(4, listOf(folder, DeskItem("AppSettings", 1, 2, 2, 1))),
            mapOf(FeatureTile.AppSettings to app, FeatureTile.Display to fallback))
        rule.waitUntil(5000) { app.icons != null && fallback.icons != null }
        val icons = checkNotNull(app.icons)
        val large = plate("AppSettings")
        assertEquals(large.width.roundToInt(), icons.wide.width)
        assertEquals(large.height.roundToInt(), icons.wide.height)
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        fun compare(bitmap: android.graphics.Bitmap, box: androidx.compose.ui.geometry.Rect) {
            // Sample the interiors away from the antialiased mask boundary.
            var error = 0f
            for (i in 2..8) for (j in 2..8) {
                val x = (box.left + box.width * i / 10).toInt()
                val y = (box.top + box.height * j / 10).toInt()
                val expected = androidx.compose.ui.graphics.Color(bitmap.getPixel(
                    ((x + .5f - box.left) * bitmap.width / box.width).toInt(),
                    ((y + .5f - box.top) * bitmap.height / box.height).toInt()))
                val actual = pixels[x, y]
                error += abs(expected.red - actual.red) + abs(expected.green - actual.green) +
                    abs(expected.blue - actual.blue)
            }
            assertTrue("unexpected artwork in $box, mean error = ${error / 147}", error / 147 < .055f)
        }
        compare(icons.wide, large)
        compare(checkNotNull(fallback.icons).single, bounds("folderPreview-Display"))
    }

    @Test fun extendedIconsShrinkToTheActualFolderSlotBeforeRevealingTheChild() {
        for ((w, h) in listOf(2 to 2, 2 to 1, 1 to 2, 1 to 1)) {
            val folder = DeskItem("folder:1", 1, 0, if (w == h) 2 else 1, if (w == h) 2 else 1,
                members = listOf("Display", "Update"))
            mount(DeskLayout(4, listOf(folder, DeskItem("AppSettings", 1, 2, w, h))))
            rule.runOnIdle { storage.changeStyle(DeskStyle(corner = 2)) }
            val root = node("deskSurface")
            val origin = bounds("deskSurface").topLeft
            val start = plate("AppSettings").center - origin
            val target = plate(folder.id).center - origin
            rule.mainClock.autoAdvance = false
            try {
                root.performTouchInput {
                    down(start)
                    moveTo(start + Offset(1f, 0f), delayMillis = holdMillis)
                    moveTo(target, delayMillis = 140)
                }
                rule.mainClock.advanceTimeBy(600)
                val hover = bounds("deskDrag-AppSettings")
                root.performTouchInput { up() }
                if (w == 1 && h == 1) rule.mainClock.advanceTimeBy(144)
                else {
                    rule.mainClock.advanceTimeBy(80)
                    val early = checkLandingLayers(w, h)
                    rule.mainClock.advanceTimeBy(64)
                    val later = checkLandingLayers(w, h)
                    if (w != h) assertTrue("upper layer must fade: $early, $later", early > later + .12f)
                }
                val midway = bounds("deskLanding-AppSettings")
                val slot = bounds("folderPreview-AppSettings")
                val fx = (midway.width - slot.width) / (hover.width - slot.width)
                val fy = (midway.height - slot.height) / (hover.height - slot.height)
                assertTrue("expected intermediate bounds: $hover $midway $slot", fx in 0.24f..0.62f)
                assertEquals(fx, fy, .035f)
                rule.mainClock.advanceTimeBy(368)
                val near = bounds("deskLanding-AppSettings")
                assertTrue((near.center - slot.center).getDistance() < 4f)
                assertEquals(slot.width, near.width, 4f)
                assertEquals(slot.height, near.height, 4f)
                val before = rule.onRoot().captureToImage().toPixelMap()
                rule.mainClock.advanceTimeBy(192)
                node("deskLanding-AppSettings").assertDoesNotExist()
                assertEquals(slot, bounds("folderPreview-AppSettings"))
                if (w == h) {
                    val after = rule.onRoot().captureToImage().toPixelMap()
                    val settledGlow = halo(after, slot.center, slot.width, false)
                    val movingGlow = halo(before, slot.center, slot.width, false)
                    assertTrue("missing halo at handoff $w x $h: $movingGlow / $settledGlow",
                        settledGlow > .025f && movingGlow > settledGlow * .5f)
                    // At the end of the drop the G2 shadow must be gone even
                    // outside the round mask. Compare with the resting slot.
                    for (x in listOf(.085f, .915f)) for (y in listOf(.085f, .915f)) {
                        val px = (slot.left + slot.width * x).roundToInt()
                        val py = (slot.top + slot.height * y).roundToInt()
                        assertEquals("stale large-icon shadow", after[px, py].red, before[px, py].red, .035f)
                    }
                }
            } finally {
                rule.mainClock.autoAdvance = true
            }
            assertEquals(folder.members + "AppSettings", saved().items.single().members)
        }
    }

    @Test fun dropOnAnotherIconThenLaunchTheFolderChildAndReturn() {
        drag(plate("Update").center, plate("Display").center)
        val folder = saved().items.single { it.folder }
        assertEquals(listOf("Display", "Update"), folder.members)
        finishEditing()
        tap("deskFolder")
        openDisplayAndReturn("deskChild-Display")
        node("deskChild-Display").assertIsDisplayed()
        assertEquals(folder, saved().items.single { it.folder })
    }

    @Test fun materialMultiSelectDrag() {
        mount(DeskLayout.initial(4, ids), style = UiStyle.MD3E)
        checkBatchMove()
    }

    @Test fun secondSelectedIconLeadsBothIntoAnEmptyRow() = checkBatchMove()

    private fun checkBatchMove() {
        selectTwo()
        val first = plate("Display").center
        val second = plate("Update").center
        drag(second, emptyRow())
        val layout = saved()
        val head = layout.items.single { it.id == "Update" }
        val tail = layout.items.single { it.id == "Display" }
        assertTrue("Batch stayed on its starting row: $layout", head.y > 0)
        assertEquals(0, head.x)
        assertEquals(head.y, tail.y)
        assertEquals(1, tail.x)
        finishEditing()
        assertTrue(plate("Display").center.y > first.y)
        assertTrue(plate("Update").center.y > second.y)
    }

    @Test fun cancelledBatchReturnsEveryIconAndDoesNotCommitItsPreview() {
        selectTwo()
        val before = saved()
        val first = plate("Display").center
        val second = plate("Update").center
        drag(second, emptyRow(), abort = true)
        assertEquals(before, saved())
        finishEditing()
        assertTrue((plate("Display").center - first).getDistance() < 2f)
        assertTrue((plate("Update").center - second).getDistance() < 2f)
    }

    @Test fun materialResizeAndReturn() {
        mount(DeskLayout.initial(4, ids), style = UiStyle.MD3E)
        checkResizeAndReturn()
    }

    @Test fun resizeHandleChangesTheActualLaunchAndReturnBounds() = checkResizeAndReturn()

    private fun checkResizeAndReturn() {
        val initial = plate("Display")
        hold("deskPlate-Display")
        val handle = bounds("deskHandle").center
        val cell = bounds("mainFeature-Display").size
        drag(handle, handle + Offset(cell.width, cell.height), hold = false)
        finishEditing()
        val resized = saved().items.single { it.id == "Display" }
        assertEquals(2 to 2, resized.w to resized.h)
        val enlarged = plate("Display")
        assertTrue(enlarged.width > initial.width * 1.5f && enlarged.height > initial.height * 1.5f)
        openDisplayAndReturn("deskPlate-Display")
        assertEquals(enlarged, plate("Display"))
    }

    @Test fun groupActionCreatesAnEditableFolderAndDissolveRestoresBothIcons() {
        selectTwo()
        tap("deskGroup")
        finishEditing()
        assertEquals(setOf("Display", "Update"), saved().items.single { it.folder }.members.toSet())
        hold("deskFolder")
        tap("deskDissolve")
        assertEquals(setOf("Display", "Update"), saved().items.single { it.folder }.members.toSet())
        val label = rule.activity.getString(R.string.desk_dissolve)
        rule.onNode(hasAnyAncestor(isDialog()) and hasText(label) and hasClickAction())
            .assertIsDisplayed().performTouchInput { click() }
        rule.waitForIdle()
        finishEditing()
        node("deskFolder").assertDoesNotExist()
        node("mainFeature-Display").assertIsDisplayed()
        node("mainFeature-Update").assertIsDisplayed()
        assertEquals(ids.sorted(), saved().items.map { it.id }.sorted())
        onGrid()
    }

    @Test fun renameAndExpandKeepTheSameFolderIdentityAndMembers() {
        selectTwo()
        tap("deskGroup")
        finishEditing()
        val original = saved().items.single { it.folder }
        tap("deskFolder")
        tap("folderTitle")
        node("folderRename").performTextReplacement("常用工具")
        node("folderRename").performImeAction()
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        node("folderPanel").assertDoesNotExist()
        hold("deskFolder")
        val handle = bounds("deskHandle").center
        val cell = bounds("deskFolder").size
        drag(handle, handle + Offset(cell.width, cell.height), hold = false)
        if (!exists("deskHandle")) hold("deskFolder")
        tap("deskStyle-1")
        val current = saved().items.single { it.folder }
        assertEquals(original.id, current.id)
        assertEquals(original.members, current.members)
        assertEquals("常用工具", current.title)
        assertEquals(2 to 2, current.w to current.h)
        assertEquals(1, current.style)
        onGrid()
    }

    private fun cancelPredictionAndLaunchBeforeReturnEnds(first: String, second: String) {
        val origin = bounds(first).center
        val next = bounds(second).center
        tap(first)
        val detail = "deskDetail-Display"
        val full = bounds(detail)
        val back = rule.activity.onBackPressedDispatcher
        rule.runOnIdle { back.dispatchOnBackStarted(BackEventCompat(0f, 800f, 0f, BackEventCompat.EDGE_LEFT)) }
        rule.runOnIdle { back.dispatchOnBackProgressed(BackEventCompat(400f, 880f, .45f, BackEventCompat.EDGE_LEFT)) }
        assertTrue(bounds(detail).width < full.width)
        rule.runOnIdle { back.dispatchOnBackCancelled() }
        assertTrue((bounds(detail).center - full.center).getDistance() < 2f)
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnIdle { back.onBackPressed() }
            rule.mainClock.advanceTimeBy(128)
            rule.onRoot().performTouchInput { click(next) }
            rule.mainClock.advanceTimeBy(96)
            rule.runOnIdle { assertEquals(listOf(Page.Main, Page.Update), stack.toList()) }
        } finally {
            rule.mainClock.autoAdvance = true
        }
        node("deskDetail-Update").assertIsDisplayed()
        rule.runOnIdle { back.onBackPressed() }
        onGrid()
        assertTrue((bounds(first).center - origin).getDistance() < 2f)
        assertTrue((bounds(second).center - next).getDistance() < 2f)
    }

    @Test fun folderChildrenSupportPredictionAndParallelLaunch() {
        drag(plate("Update").center, plate("Display").center)
        tap("deskFolder")
        cancelPredictionAndLaunchBeforeReturnEnds("deskChild-Display", "deskChild-Update")
        node("folderPanel").assertIsDisplayed()
    }

    @Test fun enlargedTileSupportsPredictionAndParallelLaunchAfterReordering() {
        hold("deskPlate-Display")
        tap("deskToggleSize")
        finishEditing()
        assertEquals(2, saved().items.single { it.id == "Display" }.w)
        cancelPredictionAndLaunchBeforeReturnEnds("deskPlate-Display", "deskPlate-Update")
    }

    @Test fun restoredWideUpdateCanBePressedDuringReturnAfterACancelledPrediction() {
        val arrangement = DeskLayout(4, listOf(
            DeskItem("AppSettings", 0, 0), DeskItem("Display", 1, 0), DeskItem("Update", 2, 0, 2, 1),
        ))
        mount(arrangement)
        assertTrue(plate("Update").width > plate("Display").width * 2)
        cancelPredictionAndLaunchBeforeReturnEnds("deskPlate-Display", "deskPlate-Update")
        assertEquals(arrangement, saved())
    }

    @Test fun continuousDragAndResize() {
        val recording = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("deskDemo") == "1"
        val activity = rule.activity
        // Keep the test clock close to wall time so the recording includes the whole gesture.
        fun pause(ms: Long) {
            var last = android.os.SystemClock.uptimeMillis()
            val end = last + ms
            while (last < end) {
                Thread.sleep(minOf(10L, (end - android.os.SystemClock.uptimeMillis()).coerceAtLeast(0L)))
                val now = android.os.SystemClock.uptimeMillis()
                rule.mainClock.advanceTimeBy(now - last, ignoreFrameDuration = true)
                last = now
            }
        }
        fun gesture(start: Offset, end: Offset = start, hold: Boolean = false) {
            val downTime = android.os.SystemClock.uptimeMillis()
            fun send(action: Int, p: Offset) = rule.runOnUiThread {
                val event = android.view.MotionEvent.obtain(
                    downTime, android.os.SystemClock.uptimeMillis(), action, p.x, p.y, 0,
                )
                try {
                    event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                    activity.dispatchTouchEvent(event)
                } finally {
                    event.recycle()
                }
            }
            send(android.view.MotionEvent.ACTION_DOWN, start)
            if (hold) pause(ViewConfiguration.getLongPressTimeout() + 120L)
            if (end != start) {
                val began = android.os.SystemClock.uptimeMillis()
                for (step in 1..45) {
                    pause(began + step * 10L - android.os.SystemClock.uptimeMillis())
                    val t = step / 45f
                    send(android.view.MotionEvent.ACTION_MOVE, start + (end - start) * (t * t * (3f - 2f * t)))
                }
            } else if (!hold) pause(60L)
            send(android.view.MotionEvent.ACTION_UP, end)
            pause(300L)
            rule.waitForIdle()
        }
        fun press(tag: String) {
            if (tag == "deskMulti") tap(tag) else gesture(bounds(tag).center)
        }
        fun resize(direction: Int) {
            if (!exists("deskHandle")) gesture(plate("Display").center, hold = true)
            val handle = bounds("deskHandle").center
            val item = saved().items.single { it.id == "Display" }
            val cell = bounds("mainFeature-Display").width / item.w
            gesture(handle, handle + Offset(cell * direction, 0f))
            val resized = saved().items.single { it.id == "Display" }
            assertEquals((item.w + direction) to 1, resized.w to resized.h)
        }

        val first = plate("Display").center
        android.util.Log.i("DeskDemo", "START")
        try {
            if (recording) Thread.sleep(2000L)
            gesture(first, hold = true)
            resize(1)
            resize(-1)
            if (!exists("deskMenu")) gesture(plate("Display").center, hold = true)
            press("deskMulti")
            press("deskPlate-Update")
            node("deskGroup").assertIsDisplayed()
            gesture(plate("Update").center, emptyRow(), hold = true)
            val moved = saved().items.associateBy { it.id }
            assertEquals(0 to 1, moved.getValue("Update").let { it.x to it.y })
            assertEquals(1 to 1, moved.getValue("Display").let { it.x to it.y })

            press("deskDone")
            gesture(plate("Update").center, plate("Display").center, hold = true)
            assertEquals(listOf("Display", "Update"), saved().items.single { it.folder }.members)
            press("deskFolder")
            val panel = bounds("folderPanel")
            // On short screens the panel may cover the center of the first vacant cell.
            val vacant = if (panel.contains(first)) Offset(panel.left * .75f, first.y) else first
            gesture(bounds("deskChild-Display").center, vacant, hold = true)
            node("folderPanel").assertDoesNotExist()
            node("deskFolder").assertDoesNotExist()
            val restored = saved().items
            assertEquals(ids.sorted(), restored.map { it.id }.sorted())
            assertEquals(0 to 0, restored.single { it.id == "Display" }.let { it.x to it.y })
            assertEquals(1 to 1, restored.single { it.id == "Update" }.let { it.x to it.y })
            onGrid()
            if (recording) Thread.sleep(2000L)
        } finally {
            android.util.Log.i("DeskDemo", "END")
        }
    }

    private fun homeFolder() = checkNotNull(
        DeskLayout.initial(4, ids).merge(listOf("AppSettings"), "Update")
    )

    private fun startNameEdit() {
        mount(homeFolder())
        tap("deskFolder")
        tap("folderTitle")
        node("folderRename").performTextReplacement("Audit")
        rule.waitForIdle()
    }

    @Test fun visibleEditorOwnsTheHeaderAreaAndItsActions() {
        startNameEdit()
        tap("folderRename")
        node("folderRename").assertIsFocused()
        tap("folderClear")
        node("folderRename").assertTextEquals("")
        val bar = bounds("folderNameBar")
        val field = bounds("folderRename")
        assertEquals(bar.center.x, field.center.x, 1f)
        assertTrue(bounds("folderClear").left > field.right)
        node("folderRename").performImeAction()
        node("folderPanel").assertIsDisplayed()
        assertEquals(homeFolder(), saved())
        val before = bounds("folderNameBar")
        tap("folderTitle")
        node("folderRename").performTextReplacement("Second")
        val editing = bounds("folderNameBar")
        // When the first row already fits above the IME there is no reason
        // to move the title. The transparent search header must pass taps.
        val keyboard = rule.activity.window.decorView.rootWindowInsets.getInsets(android.view.WindowInsets.Type.ime()).bottom
        if (before.bottom + 140 * rule.density.density < bounds("deskSurface").bottom - keyboard) {
            assertEquals(before.center.y, editing.center.y, 1f)
        }
        node("folderRename").performImeAction()
        node("folderPanel").assertIsDisplayed()
        assertEquals(homeFolder().rename("folder:1", "Second"), saved())
    }

    @Test fun editConsumesLongPressAndDragBeforeTheyReachChildren() {
        startNameEdit()
        hold("deskChild-Update")
        node("deskMenu").assertDoesNotExist()
        node("folderRename").assertDoesNotExist()
        assertEquals(homeFolder().rename("folder:1", "Audit"), saved())
        tap("folderTitle")
        node("folderRename").performTextReplacement("Saved")
        val view = rule.activity.window.decorView
        val keyboard = view.rootWindowInsets.getInsets(android.view.WindowInsets.Type.ime()).bottom
        val end = (bounds("folderPanel").bottom + bounds("deskSurface").bottom - keyboard) / 2
        val start = bounds("deskChild-AppSettings").center
        drag(start, Offset(start.x, end))
        node("folderPanel").assertIsDisplayed()
        node("deskMenu").assertDoesNotExist()
        assertEquals(homeFolder().rename("folder:1", "Saved"), saved())
    }

    // Reproduce both timelines from the recording with an uninterrupted
    // pointer stream. The test clock advances springs, the exit alarm uses uptime.
    private fun extractChild(
        w: Int, h: Int, quick: Boolean = false, returnToSource: Boolean = false, style: Int = 0,
    ) {
        val depth = DeskDepth()
        val source = DeskItem("folder:1", 0, 0, w, h, listOf("Update", "Display"), "Tools", style)
        val layout = DeskLayout(4, listOf(source, DeskItem("AppSettings", 3, 0)))
        mount(layout, depth = depth)
        val root = node("deskSurface")
        val origin = bounds("deskSurface").topLeft
        val home = plate(source.id)
        val slot = bounds("folderPreview-Update")
        val moving = if (quick) "Update" else "Display"
        val survivor = if (quick) "Display" else "Update"
        val grid = rule.runOnIdle { checkNotNull(depth.editor?.metrics) }
        val outside = rule.runOnIdle { grid.plate(DeskItem(moving, 2, 3)).center - origin }
        val finalSlot = rule.runOnIdle { grid.plate(DeskItem(survivor, source.x, source.y)) }
        rule.runOnIdle { depth.editor!!.openFolder(source.id) }
        val start = bounds("deskChild-$moving").center - origin
        rule.mainClock.autoAdvance = false
        try {
            root.performTouchInput {
                down(start)
                advanceEventTime(holdMillis)
                moveTo(start + Offset(1f, 0f))
                moveTo(outside, delayMillis = 140)
            }
            if (!quick) {
                rule.runOnUiThread {
                    val desk = checkNotNull(depth.editor)
                    val drag = checkNotNull(desk.drag)
                    val now = android.os.SystemClock.uptimeMillis()
                    drag.leavingSince = now - 201
                    desk.updateDrag(drag, now)
                }
                rule.mainClock.advanceTimeBy(1056)
                fun held() {
                    node("deskDrag-$moving").assertIsDisplayed()
                    node("mainFeature-$survivor").assertDoesNotExist()
                    node("deskOutgoing-folder:1").assertDoesNotExist()
                    assertEquals(home, plate(source.id))
                    assertEquals(slot, bounds("folderPreview-$survivor"))
                    assertEquals(layout, saved())
                }
                held()
                repeat(3) {
                    root.performTouchInput { moveTo(home.center - origin, delayMillis = 70) }
                    rule.mainClock.advanceTimeBy(176)
                    held()
                    root.performTouchInput { moveTo(outside, delayMillis = 70) }
                    rule.mainClock.advanceTimeBy(272)
                    held()
                }
                if (returnToSource) root.performTouchInput { moveTo(home.center - origin) }
            }
            root.performTouchInput { up() }
            rule.mainClock.advanceTimeBy(96)
            val scale = rule.runOnIdle { depth.folderMotion?.workspaceScale ?: 1f }
            assertEquals(home.width * scale, plate(source.id).width, 1f)
            node("mainFeature-$survivor").assertDoesNotExist()
            node("deskOutgoing-folder:1").assertDoesNotExist()
            if (quick) {
                // The return spring depends on the child's travel distance.
                // The last-item transition must start only once it has landed.
                rule.mainClock.advanceTimeUntil(1500) { depth.folderMotion?.landed != false }
                assertEquals(home, plate(source.id))
                assertEquals(slot, bounds("folderPreview-$survivor"))
                node("mainFeature-$survivor").assertDoesNotExist()
                rule.mainClock.advanceTimeBy(96)
            }
            if (!returnToSource) {
                assertEquals(layout.move(listOf(moving), 2, 3), saved())
                val title = rule.activity.getString(FeatureTile.valueOf(survivor).title)
                val folder = hasAnyAncestor(hasTestTag("deskFolder"))
                rule.onNode(folder and hasText(source.title), useUnmergedTree = true).assertExists()
                rule.onNode(folder and hasText(title), useUnmergedTree = true).assertExists()
                // Four-grid can already use full-size art. Check translation
                // in that case, and scaling in either direction otherwise.
                fun progress(): Float {
                    val frame = bounds("folderPreview-$survivor")
                    val t = if (abs(finalSlot.width - slot.width) > 2f)
                        (frame.width - slot.width) / (finalSlot.width - slot.width)
                    else (frame.top - slot.top) / (finalSlot.top - slot.top)
                    val center = slot.center + (finalSlot.center - slot.center) * t
                    assertEquals(frame.width, frame.height, 1f)
                    assertEquals(slot.width + (finalSlot.width - slot.width) * t, frame.width, 1f)
                    assertTrue("off path $slot -> $frame -> $finalSlot", (frame.center - center).getDistance() <= 2f)
                    val image = rule.onRoot().captureToImage().toPixelMap()
                    val y = frame.center.y.roundToInt()
                    val ink = image[frame.center.x.roundToInt(), y]
                    assertTrue("missing survivor at $frame: $ink", ink.blue > .8f)
                    val glow = image[(frame.right + frame.width * .05f).roundToInt(), y]
                    assertTrue("lost halo at $frame: $glow", glow.blue - glow.red > .015f)
                    return t
                }
                val early = progress()
                rule.mainClock.advanceTimeBy(64)
                val late = progress()
                assertTrue("stalled $w x $h: $early -> $late", early > 0f && early < late && late < 1f)
                node("mainFeature-$survivor").assertDoesNotExist()
                rule.mainClock.advanceTimeBy(112)
                node("deskPlate-folder:1").assertDoesNotExist()
                node("folderPreview-$survivor").assertDoesNotExist()
                rule.onNode(hasAnyAncestor(hasTestTag("mainFeature-$survivor")) and hasText(title),
                    useUnmergedTree = true).assertIsDisplayed()
            }
            rule.mainClock.advanceTimeBy(960)
            node("folderPanel").assertDoesNotExist()
            node("deskLanding-$moving").assertDoesNotExist()
            if (returnToSource) {
                assertEquals(layout, saved())
                assertEquals(home, plate(source.id))
                node("folderPreview-$moving").assertIsDisplayed()
                node("folderPreview-$survivor").assertIsDisplayed()
            } else {
                node("deskPlate-folder:1").assertDoesNotExist()
                val final = plate(survivor)
                assertEquals(plate(moving).width, final.width, 1f)
                assertTrue("survivor: $final vs $finalSlot", (final.center - finalSlot.center).getDistance() <= 1f)
                assertTrue("drop: ${plate(moving)}", (plate(moving).center - outside - origin).getDistance() <= 1f)
            }
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun largeSourceStaysIntactUntilTheSecondChildIsReleased() = extractChild(2, 2)
    @Test fun smallSourceStaysIntactUntilTheSecondChildIsReleased() = extractChild(1, 1)
    @Test fun horizontalSourceStaysIntactUntilTheSecondChildIsReleased() = extractChild(2, 1)
    @Test fun verticalSourceStaysIntactUntilTheSecondChildIsReleased() = extractChild(1, 2)
    @Test fun fourGridSourceMovesIntoTheDesktopCell() = extractChild(2, 2, style = 1)
    @Test fun highlightedSourceShrinksIntoTheDesktopCell() = extractChild(2, 2, style = 2)
    @Test fun firstChildReleasedDuringCloseLeavesOnlyOneSurvivor() = extractChild(2, 2, quick = true)
    @Test fun approachingAndDroppingBackDoesNotDestroyTheSource() = extractChild(1, 1, returnToSource = true)

    @Test fun returningToTheSourcePlateAndTappingACaptionPreserveTheFolder() {
        val layout = homeFolder().rename("folder:1", "Tools")
        mount(layout)
        val home = plate("folder:1").center
        tap("deskFolder")
        drag(bounds("deskChild-AppSettings").center, home)
        assertEquals(layout, saved())
        if (!exists("folderPanel")) tap("deskFolder")
        val label = bounds("folderLabel-Update").center
        node("deskSurface").performTouchInput { click(label) }
        node("deskDetail-Update").assertIsDisplayed()
        assertEquals(layout, saved())
    }

    @Test fun returnRejectsTheSameEmptyCornerAsTheRestingGrid() {
        val cell = bounds("mainFeature-Update")
        val p = Offset(cell.left + 1f, plate("Update").center.y)
        node("deskSurface").performTouchInput { click(p) }
        onGrid()
        tap("deskPlate-Display")
        node("deskDetail-Display").assertIsDisplayed()
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.mainClock.advanceTimeBy(176)
            rule.onRoot().performTouchInput { click(p) }
            rule.mainClock.advanceTimeBy(900)
            onGrid()
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun folderBlurTailAllowsANewLaunchAndImmediateReopen() {
        val depth = DeskDepth()
        mount(homeFolder(), depth = depth)
        val p = plate("Display").center
        fun closeAndWait() {
            node("folderPanel").assertIsDisplayed()
            rule.mainClock.autoAdvance = false
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.mainClock.advanceTimeBy(480)
            rule.runOnIdle {
                val tail = checkNotNull(depth.folderMotion)
                assertTrue(tail.released && tail.workspace.value > 0f)
                assertEquals(null, depth.editor?.folder)
            }
        }
        try {
            tap("deskFolder")
            closeAndWait()
            tap("deskFolder")
            rule.mainClock.autoAdvance = true
            rule.waitForIdle()
            closeAndWait()
            node("deskSurface").performTouchInput { click(p) }
            rule.mainClock.advanceTimeBy(950)
            node("deskDetail-Display").assertIsDisplayed()
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun cancellingSearchHandsOffToTheMovingDesktopIcon() {
        tap("mainFeatureSearch")
        rule.onNode(hasSetTextAction()).performTextReplacement(rule.activity.getString(R.string.update))
        val cancel = rule.onNodeWithText(rule.activity.getString(android.R.string.cancel)).assertIsDisplayed()
        rule.mainClock.autoAdvance = false
        try {
            cancel.performTouchInput { click() }
            rule.mainClock.advanceTimeBy(144)
            val p = plate("Display").center
            node("deskSurface").performTouchInput { click(p) }
            rule.mainClock.advanceTimeBy(900)
            node("deskDetail-Display").assertIsDisplayed()
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun invalidDropAfterEdgeScrollRestoresShortPage() = checkEdgeReturn(false)

    @Test fun invalidDropAfterEdgeScrollRestoresScrolledPage() = checkEdgeReturn(true)

    private fun checkEdgeReturn(scrolled: Boolean) {
        val depth = DeskDepth()
        val layout = if (!scrolled) DeskLayout.initial(4, ids) else DeskLayout(4, listOf(
            DeskItem("Display", 0, 0), DeskItem("Update", 1, 3), DeskItem("AppSettings", 2, 10),
        ))
        mount(layout, depth = depth)
        val root = node("deskSurface")
        if (scrolled) {
            val step = with(rule.density) { 100.dp.toPx() }
            root.performTouchInput {
                down(Offset(center.x, height * .76f))
                moveBy(Offset(0f, -step), 64)
                moveBy(Offset(0f, -step), 96)
                advanceEventTime(220)
                up()
            }
            rule.waitForIdle()
        }
        val desk = rule.runOnIdle { checkNotNull(depth.editor) }
        fun origin() = rule.runOnIdle { checkNotNull(desk.metrics).origin.y }
        val start = plate("Update").center
        val top = bounds("mainFeatureSearch").top
        val grid = origin()
        val edge = rule.runOnIdle { desk.viewportBottom }
        if (scrolled) assertTrue("test must start partway down the page", grid < top)
        val clock = rule.mainClock
        clock.autoAdvance = false
        try {
            root.performTouchInput {
                down(start)
                moveBy(Offset(1f, 0f), holdMillis)
                moveTo(Offset(start.x, edge - 5f), 160)
            }
            clock.advanceTimeBy(3_200)
            val atEdge = origin()
            assertTrue("drag must scroll the desk", atEdge < grid - 40f)
            root.performTouchInput { moveTo(Offset(start.x, edge + 40f), 80) }
            // Input time advances before delivery of the move. Measure only
            // the hold after crossing into the bottom bar.
            clock.advanceTimeBy(32)
            val outside = origin()
            clock.advanceTimeBy(640)
            assertEquals("bottom bar must stop edge scrolling", outside, origin(), 1f)
            root.performTouchInput { up() }
            clock.advanceTimeBy(320)
            val moving = bounds("deskLanding-Update").center
            assertTrue("returning icon went off target: $moving vs $start",
                (moving - start).getDistance() < plate("Update").width / 2)
            clock.advanceTimeBy(1_200)
            node("deskLanding-Update").assertDoesNotExist()
            assertEquals("search position", top, bounds("mainFeatureSearch").top, 1f)
            assertEquals("scroll position", grid, origin(), 1f)
            assertEquals(start, plate("Update").center)
            assertEquals(layout, saved())
        } finally {
            clock.autoAdvance = true
        }
        tap("deskPlate-Update")
        node("deskDetail-Update").assertIsDisplayed()
    }

    @Test fun repeatedQuickDropInLowerBlankAreaKeepsSameRow() {
        val p = plate("Display").center
        val end = Offset(p.x, bounds("standardBottomBarSurface").top - with(rule.density) { 40.dp.toPx() })
        drag(p, end)
        val moved = saved()
        val center = plate("Display").center
        assertTrue(center.y > p.y)
        drag(center, end)
        assertEquals(moved, saved())
        assertEquals(center.y, plate("Display").center.y, 1f)
    }

    @Test fun singleMergeCommitsReceiverImmediatelyAndDissolveAnimatesItBack() {
        val source = plate("AppSettings").center
        val target = plate("Update")
        val root = node("deskSurface")
        fun advance(milliseconds: Long) {
            rule.mainClock.advanceTimeBy(milliseconds)
            rule.waitForIdle()
        }
        rule.mainClock.autoAdvance = false
        try {
            root.performTouchInput { down(source); moveTo(source + Offset(1f, 0f), delayMillis = holdMillis) }
            advance(450)
            root.performTouchInput { moveTo(target.center, delayMillis = 120) }
            advance(270)
            assertTrue(bounds("deskAccept-Update").width > target.width)
            root.performTouchInput { up() }
            advance(32)
            val initial = bounds("folderPreview-Update").width
            advance(160)
            val halfway = bounds("folderPreview-Update").width
            advance(800)
            val slot = bounds("folderPreview-Update").width
            assertEquals(slot, initial, .5f)
            assertEquals(slot, halfway, .5f)
            rule.mainClock.autoAdvance = true
            hold("deskFolder")
            tap("deskDissolve")
            val label = rule.activity.getString(R.string.desk_dissolve)
            val confirm = rule.onNode(hasAnyAncestor(isDialog()) and hasText(label) and hasClickAction())
            confirm.assertIsDisplayed()
            rule.mainClock.autoAdvance = false
            confirm.performTouchInput { click() }
            advance(112)
            node("deskOutgoing-folder:1").assertIsDisplayed()
            val leaving = plate("Update").width
            assertTrue(leaving > slot && leaving < target.width)
            advance(600)
            node("deskOutgoing-folder:1").assertDoesNotExist()
            assertEquals(target, plate("Update"))
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun quickFolderSwapAnimatesTheNeighbourAndCommitsAtTheNewSlot() {
        mount(homeFolder())
        tap("deskFolder")
        val from = bounds("deskChild-Update").center
        val to = bounds("deskChild-AppSettings").center
        val root = node("deskSurface")
        rule.mainClock.autoAdvance = false
        try {
            root.performTouchInput {
                down(from)
                moveTo(from + Offset(1f, 0f), delayMillis = holdMillis)
            }
            rule.mainClock.advanceTimeBy(480)
            root.performTouchInput { moveTo(to, delayMillis = 130); up() }
            rule.mainClock.advanceTimeBy(112)
            val travelling = bounds("deskChild-AppSettings").center.x
            assertTrue("expected an intermediate position, got $travelling",
                travelling > minOf(from.x, to.x) + 1f && travelling < maxOf(from.x, to.x) - 1f)
            rule.mainClock.advanceTimeBy(1024)
            assertEquals(from.x, bounds("deskChild-AppSettings").center.x, 1f)
            assertEquals(to.x, bounds("deskChild-Update").center.x, 1f)
            assertEquals(listOf("AppSettings", "Update"), saved().items.single { it.folder }.members)
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun resizingChangesAxesContinuouslyAndCommitsOnlyOnRelease() {
        val before = saved()
        val initial = plate("Display")
        val cell = bounds("mainFeature-Display").size
        hold("deskPlate-Display")
        val start = bounds("deskHandle").center
        val root = node("deskSurface")
        fun pull(x: Float, y: Float) {
            root.performTouchInput { moveTo(start + Offset(cell.width * x, cell.height * y), delayMillis = 144) }
            rule.mainClock.advanceTimeBy(112)
            rule.waitForIdle()
        }
        rule.mainClock.autoAdvance = false
        try {
            root.performTouchInput { down(start) }
            pull(.88f, 0f)
            val intermediate = plate("Display")
            rule.mainClock.advanceTimeBy(656)
            val wide = plate("Display")
            assertTrue(intermediate.width > initial.width && intermediate.width < wide.width)
            assertEquals(initial.height, wide.height, 1f)
            pull(.92f, .95f)
            val growing = plate("Display")
            rule.mainClock.advanceTimeBy(704)
            val square = plate("Display")
            assertTrue(growing.height > wide.height && growing.height < square.height)
            assertEquals(wide.width, square.width, 1f)
            pull(0f, .88f)
            val reversing = plate("Display")
            assertTrue(reversing.width > initial.width && reversing.width < wide.width)
            rule.mainClock.advanceTimeBy(704)
            assertEquals(before, saved())
            root.performTouchInput { up() }
            rule.mainClock.advanceTimeBy(896)
            val result = saved().items.single { it.id == "Display" }
            assertEquals(1 to 2, result.w to result.h)
            assertEquals(initial.width, plate("Display").width, 1f)
            assertEquals(square.height, plate("Display").height, 1f)
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }
}
