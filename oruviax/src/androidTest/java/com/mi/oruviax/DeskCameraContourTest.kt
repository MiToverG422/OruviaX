package com.mi.oruviax

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import androidx.activity.compose.setContent
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.graphics.get
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.couiopen17.rememberCouiOpen17PageScroll
import com.mi.oruviax.ui.*
import com.mi.oruviax.ui.navigation.Page
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeskCameraContourTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val prefs = "test_desk_camera_contour"
    private val depth = DeskDepth()
    private lateinit var camera: DeskAppTarget

    @After fun cleanup() {
        rule.activity.deleteSharedPreferences(prefs)
    }

    private fun node(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true)

    private fun save(name: String, image: Bitmap) {
        rule.activity.testArtifact("contour-$name.png").outputStream().use {
            check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    @Test fun cameraPlateAndLongPressUseTheManualRectangle() = checkCamera(100, 60f, "camera")

    @Test fun factorySizeCameraFillsTheFrame() = checkCamera(80, 56f, "camera-56")

    @Test fun homePreparesSavedWidthsAndReusesThemAcrossTabs() {
        val activity = rule.activity
        activity.deleteSharedPreferences(prefs)
        val storage = DeskStorage(activity, prefs, preview = true)
        storage.changeStyle(DeskFactoryStyle)
        val ids = storage.tiles.map { it.name }
        val wide = ids.last { FeatureTile.valueOf(it).feature == ONextBoxFeature.Settings }
        val layout = DeskLayout(4, listOf(
            DeskItem(wide, 0, 0, 2, 1),
            DeskItem("folder:1", 2, 0, members = ids.filterNot { it == wide }.take(16)),
        )).fit(4, ids)
        storage.save(layout)
        lateinit var sources: Map<FeatureTile, DeskAppTarget>
        rule.runOnUiThread {
            activity.setContent {
                val appearance = Appearance(flowBackground = false)
                val kit = appearance.style.kit
                val targets = rememberONextBoxTargets(storage.tiles)
                SideEffect { sources = targets }
                CompositionLocalProvider(
                    LocalAppearance provides appearance,
                    LocalDensity provides appearance.style.pageDensity(LocalDensity.current),
                    LocalDeskStorage provides storage, LocalDeskTargets provides targets, LocalDeskDepth provides depth,
                ) {
                    kit.Theme(dark = true, accent = appearance.accent) {
                        CompositionLocalProvider(LocalPalette provides kit.palette) {
                            val stack = rememberNavBackStack(Page.Main)
                            val pager = rememberPagerState(MainTab.Home.ordinal) { MainTab.entries.size }
                            val scrolls = MainTab.entries.associateWith { key(it) { rememberCouiOpen17PageScroll() } }
                            MainNavigation(kit, stack, pager, scrolls, rememberTextFieldState(), true, {}) { _, _, _ -> }
                        }
                    }
                }
            }
        }
        node("homeHero").assertIsDisplayed()
        val targets = rule.runOnIdle { sources.values.distinct() }
        val tile = sources.getValue(FeatureTile.valueOf(wide))
        rule.waitUntil(8000) { tile.icons?.extended == true && targets.all { it.icons != null } }
        node("deskSurface").assertDoesNotExist()
        val original = rule.runOnIdle { targets.associateWith { checkNotNull(it.icons) } }
        assertEquals(1, original.values.count { it.extended })
        fun switchTo(tab: MainTab) {
            rule.onNodeWithContentDescription(activity.getString(tab.title)).performClick()
            rule.waitForIdle()
        }
        switchTo(MainTab.Features)
        val plate = node("deskPlate-$wide").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(plate.width.roundToInt(), original.getValue(tile).wide.width)
        node("deskFolder").assertIsDisplayed()
        rule.runOnIdle { assertTrue(targets.all { it.icons === original[it] }) }
        switchTo(MainTab.Home)
        rule.runOnIdle { tile.iconVersion++ }
        rule.waitUntil(8000) { tile.icons !== original[tile] && tile.icons?.extended == true }
        switchTo(MainTab.Features)
        rule.runOnIdle {
            assertEquals(tile.iconVersion, tile.rendered?.version)
            assertTrue(targets.filterNot { it === tile }.all { it.icons === original[it] })
            assertEquals(layout, storage.load(4, ids))
        }
    }

    private fun checkCamera(progress: Int, expectedDp: Float, name: String) {
        val activity = rule.activity
        val pkg = ONextBoxFeature.Camera.packages.first()
        assumeTrue("Requires the original Oplus camera", runCatching {
            activity.packageManager.getApplicationInfo(pkg, 0)
        }.isSuccess)
        activity.deleteSharedPreferences(prefs)
        val storage = DeskStorage(activity, prefs, preview = true)
        val style = DeskStyle(columns = 4, iconSize = progress, corner = 0)
        storage.changeStyle(style)
        val tile = storage.tiles.single { it.feature == ONextBoxFeature.Camera }
        assertEquals(ONextBoxFeature.entries.size, storage.tiles.size)
        // Place the camera at the same inner column as the reported screenshot.
        val ids = storage.tiles.map { it.name }.toMutableList()
        ids.add(9, ids.removeAt(ids.indexOf(tile.name)))
        val layout = DeskLayout.initial(4, ids)
        storage.save(layout)
        rule.runOnUiThread {
            activity.setContent {
                val appearance = Appearance(flowBackground = true)
                val kit = appearance.style.kit
                val targets = rememberONextBoxTargets(storage.tiles)
                SideEffect { camera = targets.getValue(tile) }
                CompositionLocalProvider(
                    LocalAppearance provides appearance,
                    LocalDensity provides appearance.style.pageDensity(LocalDensity.current),
                    LocalDeskStorage provides storage,
                    LocalDeskTargets provides targets,
                    LocalDeskDepth provides depth,
                ) {
                    kit.Theme(dark = true, accent = appearance.accent) {
                        CompositionLocalProvider(LocalPalette provides kit.palette) {
                            val stack = rememberNavBackStack(Page.Main)
                            val pager = rememberPagerState(MainTab.Features.ordinal) { MainTab.entries.size }
                            val scrolls = MainTab.entries.associateWith { key(it) { rememberCouiOpen17PageScroll() } }
                            MainNavigation(kit, stack, pager, scrolls, rememberTextFieldState(), true, {}) { _, _, _ ->
                                error("Long press launched a page")
                            }
                        }
                    }
                }
            }
        }
        val plate = node("deskPlate-${tile.name}").assertIsDisplayed()
        rule.waitUntil(8000) { camera.icons != null }
        plate.performTouchInput { longClick() }
        rule.waitUntil(8000) { depth.id == tile.name && depth.lift > .99f && camera.icons?.extended == true }
        node("deskOpen").assertIsDisplayed()
        node("deskHandle").assertIsDisplayed()
        assertEquals(tile.name, rule.runOnIdle { depth.editor?.focus })
        val screen = rule.onRoot().captureToImage().asAndroidBitmap()
        save(name, screen)
        val image = rule.runOnIdle { checkNotNull(camera.icons).single }
        save("$name-plate", image)
        val request = rule.runOnIdle { checkNotNull(camera.rendered) }
        assertTrue(request.manualShape)
        assertEquals(0, request.corner)
        assertEquals(expectedDp, request.iconDp, 0f)
        assertEquals(image.width, image.height)
        assertEquals(layout, storage.load(4, ids))
        // Check the pixels actually composited on the device, not a second copy
        // of the CPU mask. At 8.6% from either edge G2 already covers the plate
        // whereas a circular arc of radius 20/56 still exposes the background.
        val bounds = plate.fetchSemanticsNode().boundsInRoot
        val shown = image.width + 6f * request.density
        val sampleOffset = shown * (.5f - .086f)
        val corners = listOf(-1 to -1, 1 to -1, -1 to 1) // skip the white grip
        val sample = (image.width * .086f).roundToInt()
        val errors = corners.map { (dx, dy) ->
            val x = (bounds.center.x + dx * sampleOffset).roundToInt()
            val y = (bounds.center.y + dy * sampleOffset).roundToInt()
            val actual = screen[x, y]
            val expected = image[if (dx < 0) sample else image.width - sample - 1,
                if (dy < 0) sample else image.height - sample - 1]
            val reference = if (Color.alpha(expected) == 255) expected else image[image.width / 2, sample]
            maxOf(abs(Color.red(actual) - Color.red(reference)),
                abs(Color.green(actual) - Color.green(reference)), abs(Color.blue(actual) - Color.blue(reference)))
        }
        val info = "$name bounds=$bounds native=${request.native} side=$shown errors=$errors"
        Log.i("DeskContour", info)
        activity.testArtifact("contour-$name-info.txt").writeText(info)
        assertTrue(info, errors.all { it < 55 })
    }
}
