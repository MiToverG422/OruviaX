package com.mi.oruviax

import androidx.activity.compose.setContent
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.couiopen17.rememberCouiOpen17PageScroll
import com.mi.oruviax.ui.*
import com.mi.oruviax.ui.navigation.Page
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeskStylePageTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val factory = DeskFactoryStyle
    private val system = mutableStateOf<DeskStyle?>(factory)
    private val prefs = "feature_desk_style_test"
    private val ids = FeatureTile.shortcuts.map { it.name }
    private lateinit var stack: NavBackStack<NavKey>

    private fun mount(layout: DeskLayout, dark: Boolean = true, style: UiStyle = UiStyle.COUI) {
        val activity = rule.activity
        activity.deleteSharedPreferences(prefs)
        val storage = DeskStorage(activity, prefs).apply { save(layout) }
        rule.runOnUiThread {
            activity.setContent {
                val appearance = Appearance(style = style, flowBackground = false)
                val kit = appearance.style.kit
                CompositionLocalProvider(
                    LocalAppearance provides appearance,
                    LocalDensity provides appearance.style.pageDensity(LocalDensity.current),
                    LocalDeskStorage provides storage,
                    LocalDeskSystemStyle provides system.value,
                ) {
                    kit.Theme(dark = dark, accent = appearance.accent) {
                        CompositionLocalProvider(LocalPalette provides kit.palette) {
                            stack = rememberNavBackStack(Page.Main)
                            val pager = rememberPagerState(MainTab.Features.ordinal) { MainTab.entries.size }
                            val scrolls = MainTab.entries.associateWith { key(it) { rememberCouiOpen17PageScroll() } }
                            MainNavigation(kit, stack, pager, scrolls, rememberTextFieldState(), dark, {}) { page, _, pop ->
                                check(page == Page.DeskStyle)
                                DeskStylePage(kit, dark, pop)
                            }
                        }
                    }
                }
            }
        }
        node("deskSurface").assertIsDisplayed()
    }

    @After fun cleanup() {
        rule.activity.deleteSharedPreferences(prefs)
    }

    private fun node(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true)

    // Both grids may remain composed while the style page is visible.
    private fun grid(tag: String, preview: Boolean = false) = rule.onNode(
        hasTestTag(tag) and hasAnyAncestor(hasTestTag(if (preview) "deskPreview" else "deskSurface")),
        useUnmergedTree = true,
    )

    private fun plate(preview: Boolean = false) =
        grid(if (preview) "deskDemoPlate-0" else "deskPlate-Display", preview).assertIsDisplayed().fetchSemanticsNode().size

    private fun cell(preview: Boolean = false) =
        grid(if (preview) "deskDemoCell-0" else "mainFeature-Display", preview).assertIsDisplayed().fetchSemanticsNode().size

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("layoutShots") != "1") return
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        rule.activity.testArtifact("layout-$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun openStyle(manual: Boolean = true) {
        val brush = node("deskStyleButton").assertIsDisplayed()
        val search = node("mainFeatureSearch").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val bounds = brush.fetchSemanticsNode().boundsInRoot
        assertTrue("Brush should be above the search field on the right", bounds.center.x > search.center.x && bounds.bottom <= search.top)
        brush.performTouchInput { click() }
        node("deskPreview").assertIsDisplayed()
        rule.runOnIdle { assertEquals(listOf(Page.Main, Page.DeskStyle), stack.toList()) }
        if (manual && DeskStorage(rule.activity, prefs).followSystem) tap("deskFollowSystem")
    }

    private fun back() {
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        node("deskPreview").assertDoesNotExist()
        rule.runOnIdle { assertEquals(listOf(Page.Main), stack.toList()) }
    }

    private fun tap(tag: String, fraction: Float = .5f) {
        node(tag).performScrollTo().assertIsDisplayed().performTouchInput {
            click(Offset((width * fraction).coerceIn(1f, width - 1f), center.y))
        }
    }

    private fun assertSaved(style: DeskStyle, layout: DeskLayout) {
        rule.waitForIdle()
        val reloaded = DeskStorage(rule.activity, prefs)
        assertEquals(style, reloaded.effectiveStyle(checkNotNull(system.value)))
        assertEquals(layout, reloaded.load(layout.columns, ids))
    }

    @Test fun materialDeskKeepsCustomColumnsAcrossSearch() {
        val layout = DeskLayout.initial(4, ids)
        mount(layout, style = UiStyle.MD3E)
        val original = cell()
        capture("md3e")
        openStyle()
        node("deskFolderBlur").assertDoesNotExist()
        node("deskFolderLight").assertDoesNotExist()
        tap("deskColumns", 1f / 6f)
        node("deskDemoCell-5").assertIsDisplayed()
        node("deskDemoCell-6").assertDoesNotExist()
        capture("md3e-preview")
        back()
        val customised = cell()
        assertTrue(customised.width > original.width)
        rule.onNode(hasSetTextAction(), true).performClick()
            .performTextReplacement(rule.activity.getString(R.string.display_theme))
        node("mainFeature-Display").assertIsDisplayed()
        node("mainFeature-Update").assertDoesNotExist()
        back()
        node("deskPlate-Update").assertIsDisplayed()
        assertEquals(customised, cell())
        assertSaved(factory.copy(columns = 3), layout)
    }

    @Test fun materialDeskCanGroupIconsAndResetOnlyAfterConfirmation() {
        val layout = DeskLayout.initial(4, ids)
        mount(layout, dark = false, style = UiStyle.MD3E)
        fun hold(tag: String) = node(tag).performTouchInput {
            longClick(center, android.view.ViewConfiguration.getLongPressTimeout() + 300L)
        }
        fun tapItem(tag: String) = node(tag).assertIsDisplayed().performTouchInput { click() }
        hold("deskPlate-Display")
        rule.waitUntil(2_000) { node("deskMulti").isDisplayed() }
        tapItem("deskMulti")
        tapItem("deskPlate-Update")
        tapItem("deskGroup")
        back()
        tapItem("deskFolder")
        node("folderPanel").assertIsDisplayed()
        back()
        node("deskFolder").assertIsDisplayed()
        hold("deskStyleButton")
        rule.onNodeWithText(rule.activity.getString(R.string.desk_reset_layout)).assertIsDisplayed()
        val folder = DeskStorage(rule.activity, prefs).load(4, ids).items.single { it.folder }
        assertEquals(setOf("Display", "Update"), folder.members.toSet())
        val confirm = rule.activity.getString(R.string.desk_reset_confirm)
        rule.onNode(hasAnyAncestor(isDialog()) and hasText(confirm) and hasClickAction()).performClick()
        node("deskFolder").assertDoesNotExist()
        node("deskPlate-Display").assertIsDisplayed()
        node("deskPlate-Update").assertIsDisplayed()
        assertSaved(factory, layout)
    }

    @Test fun brushOpensLivePreviewAndSettingsSurviveBackUntilReset() {
        val initial = DeskLayout.initial(4, ids)
        mount(initial)
        val originalCell = cell()
        val originalIcon = plate()
        openStyle()
        fun frame() = node("deskPreviewBackground").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val fixed = frame()
        val reset = node("deskReset").fetchSemanticsNode()
        assertEquals(reset.size.width.toFloat(), fixed.width, 1f)
        assertEquals(originalCell, cell(true))
        assertEquals(originalIcon, plate(true))

        tap("deskColumns", 1f / 6f)
        assertEquals(fixed, frame())
        assertSaved(factory.copy(columns = 3), initial)
        node("deskDemoCell-5").assertIsDisplayed()
        node("deskDemoCell-6").assertDoesNotExist()
        assertTrue(cell(true).width > originalCell.width)
        tap("deskColumns", 5f / 6f)
        assertSaved(factory.copy(columns = 5), initial)
        node("deskDemoCell-9").assertIsDisplayed()
        assertTrue(cell(true).width < originalCell.width)
        val fiveColumnIcon = plate(true)
        tap("deskSize", 0f)
        assertTrue(plate(true).width < fiveColumnIcon.width)
        tap("deskRadius")
        assertSaved(factory.copy(columns = 5, iconSize = 0, corner = 1), initial)
        tap("deskRadius", 1f)
        tap("deskFont", 1f)
        val chosen = factory.copy(columns = 5, iconSize = 0, corner = 2, fontIndex = 4)
        assertSaved(chosen, initial)
        val label = hasAnyAncestor(hasTestTag("deskDemoCell-0")) and
            hasAnyAncestor(hasTestTag("deskPreview")) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)
        node("deskPreview").performScrollTo()
        rule.onNode(label, useUnmergedTree = true).assertIsDisplayed()
        tap("deskHideLabels")
        node("deskPreview").performScrollTo()
        assertEquals(fixed.width, frame().width, 1f)
        node("deskFont").assertIsNotEnabled()
        rule.onNode(label, useUnmergedTree = true).assertDoesNotExist()
        val previewCell = cell(true)
        val previewIcon = plate(true)
        back()
        assertSaved(chosen.copy(hideLabels = true), initial)
        assertEquals(previewCell, cell())
        assertEquals(previewIcon, plate())
        grid("mainFeature-Display").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription))

        openStyle()
        node("deskFont").assertIsNotEnabled()
        tap("deskReset")
        node("deskFont").assertDoesNotExist()
        assertTrue(DeskStorage(rule.activity, prefs).followSystem)
        assertEquals(originalCell, cell(true))
        assertEquals(originalIcon, plate(true))
        back()
        assertSaved(factory, initial)
        assertEquals(originalCell, cell())
        assertEquals(originalIcon, plate())
    }

    @Test fun eachNameStopShowsItsOwnValueAndRendersTheSameSizeInBothGrids() {
        val layout = DeskLayout.initial(4, ids)
        mount(layout)
        openStyle()
        fun checkText(preview: Boolean, index: Int) {
            val parent = if (preview) "deskDemoCell-0" else "mainFeature-Display"
            val label = rule.onNode(hasAnyAncestor(hasTestTag(parent)) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
            val results = mutableListOf<TextLayoutResult>()
            label.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { check(it(results)) }
            val input = results.single().layoutInput
            val base = (12 * input.density.density).roundToInt()
            val px = base * listOf(11, 12, 13, 14, 16)[index] / 12
            assertEquals(px.toFloat(), with(input.density) { input.style.fontSize.toPx() }, .1f)
        }
        listOf(11, 12, 13, 14, 16).forEachIndexed { index, dp ->
            tap("deskFont", index / 4f)
            assertSaved(factory.copy(fontIndex = index), layout)
            rule.onNodeWithText("$dp dp", useUnmergedTree = true).assertIsDisplayed()
            if (index == 1) capture("name-default")
            node("deskPreview").performScrollTo()
            checkText(preview = true, index)
        }
        back()
        checkText(preview = false, 4)
        openStyle()
        resetButton(R.string.desk_label_size).performScrollTo().performClick()
        assertSaved(factory, layout)
        back()
        checkText(preview = false, 1)
    }

    @Test fun defaultNameUsesTheLauncherGapAndFullFontPaddingInBothGrids() {
        mount(DeskLayout.initial(4, ids))
        fun measure(preview: Boolean): Float {
            val rootTag = if (preview) "deskPreview" else "deskSurface"
            val label = rule.onNode(hasAnyAncestor(hasTestTag(rootTag)) and
                hasAnyAncestor(hasTestTag(if (preview) "deskDemoCell-0" else "mainFeature-Display")) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
            val results = mutableListOf<TextLayoutResult>()
            label.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { check(it(results)) }
            val text = results.single()
            val density = text.layoutInput.density.density
            val locale = rule.activity.resources.configuration.locales[0]
            val compact = locale.language in setOf("zh", "yue") && locale.country in setOf("CN", "HK", "TW")
            val gap = ((if (compact) 2.5f else 4f) * density).roundToInt()
            val plate = grid(if (preview) "deskDemoPlate-0" else "deskPlate-Display", preview).fetchSemanticsNode().boundsInRoot
            val top = label.fetchSemanticsNode().boundsInRoot.top
            val baseline = top + text.firstBaseline - plate.bottom
            val font = android.graphics.Paint().apply {
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                textSize = factory.namePx(density).toFloat()
            }.fontMetricsInt
            assertEquals(true, text.layoutInput.style.platformStyle?.paragraphStyle?.includeFontPadding)
            assertEquals("plate to name baseline", (gap - font.top).toFloat(), baseline, 1f)
            return baseline
        }
        val distance = measure(false)
        openStyle()
        assertEquals(distance, measure(true), 1f)
        back()
    }

    @Test fun draggingAcrossRadiusStopsUpdatesTheShapeWithoutResizingThePreview() {
        val layout = DeskLayout.initial(4, ids)
        mount(layout)
        openStyle()
        val fixed = node("deskPreviewBackground").fetchSemanticsNode().boundsInRoot
        val icon = plate(true)
        node("deskRadius").performScrollTo().performTouchInput {
            swipe(Offset(1f, center.y), Offset(width - 1f, center.y), durationMillis = 400L)
        }
        assertSaved(factory.copy(corner = 2), layout)
        node("deskPreview").performScrollTo()
        assertEquals(fixed.size, node("deskPreviewBackground").fetchSemanticsNode().boundsInRoot.size)
        assertEquals(icon, plate(true))
        back()
        assertEquals(icon, plate())
    }

    @Test fun twoByTwoKeepsItsSquareBackgroundAndNeverReplacesASample() {
        val layout = checkNotNull(DeskLayout.initial(4, ids).resize("Display", 2, 2))
        mount(layout)
        val large = plate()
        val single = grid("deskPlate-AppSettings").fetchSemanticsNode().size
        val pitch = grid("mainFeature-AppSettings").fetchSemanticsNode().size
        assertEquals(single.height + pitch.height, large.height)
        assertTrue("2×2 background is stretched: $large", abs(large.height - large.width) <= large.height * .06f)
        assertTrue("2×2 must extend past the single-icon insets", large.width > pitch.width + single.width)
        openStyle()
        assertEquals(single, plate(true))
        back()
        assertEquals(large, plate())
        assertSaved(factory, layout)
    }

    @Test fun twoRowsOfIllustrationsScrollWithThePageWithoutOpeningOrDraggingTiles() {
        val small = checkNotNull(DeskLayout.initial(4, ids).merge(listOf("AppSettings"), "Update"))
        val layout = checkNotNull(small.resize("folder:1", 2, 2))
        mount(layout)
        openStyle()
        val action = hasAnyAncestor(hasTestTag("deskPreview")) and hasClickAction()
        rule.onAllNodes(action, useUnmergedTree = true).assertCountEquals(0)
        grid("deskPlate-folder:1", true).assertDoesNotExist()
        grid("mainFeature-Display", true).assertDoesNotExist()
        val folder = node("deskDemoFolder").assertIsDisplayed()
        val start = folder.fetchSemanticsNode().boundsInRoot
        val cells = (0..7).map { node("deskDemoCell-$it").fetchSemanticsNode().boundsInRoot }
        assertTrue(cells[0].bottom <= cells[4].top + 1f)
        repeat(8) { i ->
            val art = node("deskDemoPlate-$i").assertIsDisplayed().fetchSemanticsNode()
            assertEquals(cells[i / 4 * 4].top, cells[i].top, 1f)
            assertTrue(cells[i].contains(art.boundsInRoot.center))
        }
        node("deskDemoCell-8").assertDoesNotExist()
        folder.performTouchInput { click(center) }
        assertEquals(start, folder.fetchSemanticsNode().boundsInRoot)
        node("deskPreview").performTouchInput { swipeUp() }
        assertTrue(folder.fetchSemanticsNode().boundsInRoot.top < start.top)
        node("deskReset").performScrollTo()
        node("deskPreview").assertIsNotDisplayed()
        back()
        assertSaved(factory, layout)
    }

    @Test fun folderBlurLightingAndGlowPersistIndependentlyAndResetTogether() {
        val layout = checkNotNull(DeskLayout.initial(4, ids).merge(listOf("AppSettings"), "Update"))
        mount(layout)
        openStyle()
        val initialTop = node("deskPreview").fetchSemanticsNode().boundsInRoot.top
        tap("deskFolderBlur")
        assertSaved(factory.copy(folderBlur = !factory.folderBlur), layout)
        tap("deskFolderLight")
        assertSaved(factory.copy(folderBlur = !factory.folderBlur, folderLight = !factory.folderLight), layout)
        tap("deskIconGlow")
        capture("scrolled-glow")
        // performScrollTo only reveals its target. With the shorter toggle rows
        // a sliver of preview can still fit above the glow switch.
        val preview = node("deskPreview")
        assertTrue(preview.fetchSemanticsNode().boundsInRoot.top < initialTop)
        node("deskReset").performScrollTo()
        preview.assertIsNotDisplayed()
        back()
        assertSaved(factory.copy(folderBlur = !factory.folderBlur, folderLight = !factory.folderLight, iconGlow = false), layout)
        openStyle()
        tap("deskFolderBlur")
        assertSaved(factory.copy(folderLight = !factory.folderLight, iconGlow = false), layout)
        tap("deskReset")
        back()
        assertSaved(factory, layout)
    }

    @Test fun followTracksSystemAndRetainsManualValuesAndIndependentGlow() {
        val layout = DeskLayout.initial(4, ids)
        val initial = factory.copy(columns = 5, corner = 2, iconSize = 100, fontIndex = 2)
        system.value = initial
        mount(layout)
        openStyle(manual = false)
        node("deskColumns").assertDoesNotExist()
        node("deskDemoCell-9").assertIsDisplayed()
        tap("deskIconGlow")
        assertSaved(initial.copy(iconGlow = false), layout)
        tap("deskFollowSystem")
        assertSaved(factory.copy(iconGlow = false), layout)
        node("deskDemoCell-8").assertDoesNotExist()
        tap("deskColumns", 5f / 6f)
        tap("deskRadius")
        tap("deskFollowSystem")
        node("deskRadius").assertDoesNotExist()
        val changed = factory.copy(columns = 3, hideLabels = true, folderBlur = !factory.folderBlur)
        rule.runOnIdle { system.value = changed }
        node("deskDemoCell-6").assertDoesNotExist()
        assertSaved(changed.copy(iconGlow = false), layout)
        back()
        openStyle(manual = false)
        node("deskSize").assertDoesNotExist()
        tap("deskFollowSystem")
        node("deskDemoCell-9").assertIsDisplayed()
        assertSaved(factory.copy(columns = 5, corner = 1, iconGlow = false), layout)
        tap("deskReset")
        node("deskColumns").assertDoesNotExist()
        assertSaved(changed, layout)
        tap("deskFollowSystem")
        node("deskFont").assertIsEnabled()
        assertSaved(factory, layout)
    }

    private fun resetButton(title: Int): SemanticsNodeInteraction {
        val action = rule.activity.getString(R.string.season_restore)
        val name = rule.activity.getString(title)
        return rule.onNodeWithContentDescription("$action · $name", useUnmergedTree = true)
    }

    @Test fun onlySlidersHaveFactoryResetsEvenWhenManualValuesMatchTheLauncher() {
        val layout = DeskLayout.initial(4, ids)
        val launcher = factory.copy(columns = 5, iconSize = 100, corner = 2, fontIndex = 4,
            hideLabels = true, folderBlur = !factory.folderBlur, folderLight = !factory.folderLight)
        system.value = launcher
        mount(layout)
        openStyle()
        assertSaved(factory, layout)
        val titles = listOf(R.string.desk_icon_size, R.string.desk_radius, R.string.desk_label_size)
        val plain = listOf(R.string.desk_width, R.string.desk_hide_labels, R.string.desk_folder_blur, R.string.desk_folder_light)
        plain.forEach { resetButton(it).assertDoesNotExist() }
        titles.forEach { resetButton(it).assertHasNoClickAction() }
        tap("deskColumns", 5f / 6f)
        tap("deskSize", 1f)
        tap("deskRadius", 1f)
        tap("deskFont", 1f)
        tap("deskHideLabels")
        tap("deskFolderBlur")
        tap("deskFolderLight")
        tap("deskIconGlow")
        var expected = launcher.copy(iconGlow = false)
        assertSaved(expected, layout)
        fun reset(title: Int, next: DeskStyle) {
            val button = resetButton(title)
            button.performScrollTo().assertHasClickAction().performTouchInput { click() }
            button.assertHasNoClickAction()
            assertSaved(next, layout)
            expected = next
        }
        plain.forEach { resetButton(it).assertDoesNotExist() }
        tap("deskHideLabels")
        expected = expected.copy(hideLabels = false)
        assertSaved(expected, layout)
        reset(R.string.desk_icon_size, expected.copy(iconSize = 80))
        assertEquals(50f, expected.iconDp, 0f)
        tap("deskColumns", .5f)
        expected = expected.copy(columns = 4)
        assertSaved(expected, layout)
        assertEquals(56f, expected.iconDp, 0f)
        reset(R.string.desk_radius, expected.copy(corner = 0))
        reset(R.string.desk_label_size, expected.copy(fontIndex = 1))
        assertEquals(factory.copy(folderBlur = !factory.folderBlur, folderLight = !factory.folderLight, iconGlow = false), expected)
        rule.runOnIdle { system.value = launcher.copy(columns = 3, iconSize = 0) }
        titles.forEach { resetButton(it).assertHasNoClickAction() }
        assertSaved(expected, layout)
        node("deskColumns").assertExists()
        assertTrue(!DeskStorage(rule.activity, prefs).followSystem)
    }

    @Test fun widthControlKeepsItsDarkTrackDuringExpandAndCollapse() = checkTrack(dark = true)

    @Test fun widthControlKeepsItsLightTrackDuringExpandAndCollapse() = checkTrack(dark = false)

    private fun checkTrack(dark: Boolean) {
        mount(DeskLayout.initial(4, ids), dark)
        openStyle()
        val track = node("deskColumns").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val x = track.left.roundToInt()
        val y = track.top.roundToInt()
        val w = track.width.roundToInt()
        val h = track.height.roundToInt()
        val readings = linkedMapOf<String, List<Int>>()
        fun sample(name: String) {
            val image = rule.onRoot().captureToImage().asAndroidBitmap()
            val band = android.graphics.Bitmap.createBitmap(image, x, y, w, h)
            if (InstrumentationRegistry.getArguments().getString("layoutShots") == "1") {
                val prefix = if (dark) "segment" else "segment-light"
                rule.activity.testArtifact("$prefix-$name.png").outputStream().use {
                    band.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            }
            // The glow switch scrolls into the very same strip when collapsed.
            val control = node("deskColumns")
            if (!control.isDisplayed()) return
            val visible = control.fetchSemanticsNode().boundsInRoot
            if (!visible.contains(Offset(track.center.x, (y + h * 3 / 7).toFloat()))) return
            // Stay away from the labels and the rim. Compare the track and the thumb.
            readings[name] = listOf(.26f, .41f, .59f, .75f).map { fraction ->
                android.graphics.Color.green(band.getPixel((w * fraction).roundToInt(), h * 3 / 7))
            }
        }
        sample("rest")
        rule.mainClock.autoAdvance = false
        try {
            for (pass in listOf("close", "open")) {
                node("deskFollowSystem").performTouchInput { click() }
                var time = 0L
                for (next in listOf(48L, 80L, 112L, 144L, 176L, 208L, 240L, 320L)) {
                    rule.mainClock.advanceTimeBy(next - time)
                    time = next
                    sample("$pass-$time")
                }
                rule.mainClock.advanceTimeBy(300)
            }
        } finally {
            rule.mainClock.autoAdvance = true
        }
        node("deskColumns").assertIsDisplayed()
        assertTrue(readings.keys.any { it.startsWith("close-") })
        assertTrue(readings.keys.any { it.startsWith("open-") && it != "open-320" })
        val baseline = readings.getValue("rest")
        assertTrue("Unexpected brightness in width control: $readings", readings.values.all { row ->
            row.indices.all { if (dark) row[it] <= baseline[it] + 6 else row[it] >= baseline[it] - 6 }
        })
    }

    @Test fun gridMovesExistingSamplesAndResizesThemBeforeSettling() {
        mount(DeskLayout.initial(4, ids))
        openStyle()
        fun bounds() = node("deskDemoPlate-0").fetchSemanticsNode().boundsInRoot
        val start = bounds().center
        rule.mainClock.autoAdvance = false
        try {
            tap("deskColumns", 5f / 6f)
            rule.mainClock.advanceTimeBy(96)
            val moving = bounds().center
            capture("motion-columns")
            rule.mainClock.advanceTimeBy(400)
            val end = bounds().center
            assertTrue((moving - start).getDistance() > 1f)
            assertTrue((end - moving).getDistance() > 1f)
            val large = bounds().width
            tap("deskSize", 0f)
            rule.mainClock.advanceTimeBy(64)
            val middle = bounds().width
            capture("motion-size")
            rule.mainClock.advanceTimeBy(400)
            val small = bounds().width
            assertTrue("plate widths $large -> $middle -> $small", middle < large && middle > small)
            tap("deskRadius", 1f)
            rule.mainClock.advanceTimeBy(80)
            capture("motion-corner")
        } finally {
            rule.mainClock.autoAdvance = true
        }
        node("deskDemoCell-9").assertIsDisplayed()
    }

    @Test fun rapidPreviewChangesAndFollowReversalKeepTheManualGrid() {
        val layout = DeskLayout.initial(4, ids)
        system.value = factory.copy(columns = 3, hideLabels = true, iconSize = 0, corner = 1)
        mount(layout)
        openStyle()
        val original = node("deskPreviewBackground").fetchSemanticsNode().size
        fun interrupt(block: () -> Unit) {
            rule.waitForIdle()
            rule.mainClock.autoAdvance = false
            try {
                block()
            } finally {
                rule.mainClock.autoAdvance = true
            }
            rule.waitForIdle()
        }
        fun press(tag: String, portion: Float = .5f) {
            node(tag).assertIsDisplayed().performTouchInput {
                click(Offset((width * portion).coerceIn(1f, width - 1f), center.y))
            }
            rule.mainClock.advanceTimeBy(64)
        }
        // First let the old tail cells leave composition completely. Bringing
        // them back used to assign a remembered Float to an Offset, or vice versa.
        tap("deskColumns", 1f / 6f)
        node("deskDemoCell-6").assertDoesNotExist()
        interrupt {
            for (count in listOf(5, 3, 4, 3, 5, 3, 4)) {
                press("deskColumns", (count - 2.5f) / 3f)
                assertEquals(count, DeskStorage(rule.activity, prefs).style.columns)
                node("deskDemoFolder").assertExists()
            }
        }
        node("deskDemoCell-7").assertIsDisplayed()
        node("deskDemoCell-8").assertDoesNotExist()
        node("deskRadius").performScrollTo()
        interrupt {
            for (fraction in listOf(1f, 0f, .5f, 1f)) press("deskRadius", fraction)
        }
        node("deskSize").performScrollTo()
        interrupt {
            // Split a single drag across frames. A batched swipe may deliver
            // every intermediate value before the first preview frame is drawn.
            val slider = node("deskSize")
            slider.performTouchInput { down(center) }
            for (fraction in listOf(.15f, .8f, .35f, .65f, .1f, 1f)) {
                slider.performTouchInput { moveTo(Offset((width - 1) * fraction, center.y), 32) }
                rule.mainClock.advanceTimeBy(32)
            }
            slider.performTouchInput { advanceEventTime(150); up() }
        }
        node("deskHideLabels").performScrollTo()
        interrupt {
            press("deskHideLabels")
            node("deskFont").assertIsNotEnabled()
            press("deskHideLabels")
            node("deskFont").assertIsEnabled()
        }
        node("deskPreview").performScrollTo()
        interrupt {
            press("deskFollowSystem")
            assertTrue(DeskStorage(rule.activity, prefs).followSystem)
            press("deskFollowSystem")
            assertTrue(!DeskStorage(rule.activity, prefs).followSystem)
        }
        val expected = factory.copy(iconSize = 100, corner = 2)
        assertSaved(expected, layout)
        node("deskDemoCell-7").assertIsDisplayed()
        node("deskDemoCell-8").assertDoesNotExist()
        node("deskFont").assertIsEnabled()
        assertEquals(original, node("deskPreviewBackground").fetchSemanticsNode().size)
        val previewPlate = plate(true)
        back()
        assertEquals(previewPlate, plate())
    }

    @Test fun deviceLayoutCanBeOpenedAdjustedAndReset() {
        system.value = null
        val layout = DeskLayout.initial(4, ids)
        mount(layout)
        val actual = readDeskSystemLayout(rule.activity.contentResolver)
        openStyle(manual = false)
        node("deskColumns").assertDoesNotExist()
        capture("factory-follow")
        tap("deskFollowSystem")
        assertEquals(DeskFactoryStyle, DeskStorage(rule.activity, prefs).style)
        tap("deskSize", 1f)
        tap("deskRadius", 1f)
        capture("factory-before")
        for (title in listOf(R.string.desk_icon_size, R.string.desk_radius)) {
            resetButton(title).performScrollTo().assertHasClickAction().performTouchInput { click() }
            resetButton(title).assertHasNoClickAction()
        }
        assertEquals(DeskFactoryStyle, DeskStorage(rule.activity, prefs).style)
        capture("factory-after")
        tap("deskFolderBlur")
        node("deskReset").performScrollTo()
        tap("deskReset")
        node("deskColumns").assertDoesNotExist()
        val reloaded = DeskStorage(rule.activity, prefs)
        assertTrue(reloaded.followSystem)
        assertEquals(actual, reloaded.effectiveStyle(actual))
        assertEquals(layout, reloaded.load(4, ids))
        back()
    }
}
