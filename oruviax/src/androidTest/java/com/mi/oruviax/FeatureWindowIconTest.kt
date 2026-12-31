package com.mi.oruviax

import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.ui.FeatureTile
import com.mi.oruviax.ui.LauncherIcon
import com.mi.oruviax.ui.navigation.FeatureAnchor
import com.mi.oruviax.ui.navigation.FeatureFlight
import com.mi.oruviax.ui.navigation.FeatureLaunchHost
import com.mi.oruviax.ui.navigation.FeatureOwner
import com.mi.oruviax.ui.navigation.FeatureWindow
import com.mi.oruviax.ui.navigation.FeatureWindowIcon
import com.mi.oruviax.ui.navigation.Page
import com.mi.oruviax.ui.navigation.featureIconGlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class FeatureWindowIconTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun physicalLeftIsIndependentOfLayoutDirection() =
        checkPlacement(Size(1272f, 1100f), Rect(997f, 780f, 1186f, 969f))

    @Test fun oversizedSquareStaysAtTheTopOfTheWideCrop() =
        checkPlacement(Size(1272f, 572f), Rect(75f, 108f, 700f, 500f))

    private fun checkPlacement(viewport: Size, frame: Rect) {
        val children = mutableMapOf<LayoutDirection, LayoutCoordinates>()
        lateinit var parent: LayoutCoordinates
        rule.runOnUiThread {
            rule.activity.setContent {
                val stack = rememberNavBackStack(Page.Main)
                // Use an unattached anchor so a real grid reflow cannot replace our test rectangle.
                val flight = remember(stack) {
                    val owner = FeatureOwner(FeatureLaunchHost(stack), Page.Main.toString())
                    FeatureFlight(FeatureAnchor(owner), Page.Display.toString(), frame, 1) {
                        val direction = LocalLayoutDirection.current
                        Box(Modifier.fillMaxSize().onGloballyPositioned { children[direction] = it })
                    }
                }
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    Box(Modifier.requiredSize(viewport.width.dp, viewport.height.dp)
                        .onGloballyPositioned { parent = it }) {
                        for (direction in LayoutDirection.entries) {
                            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                                FeatureWindowIcon(flight, viewport, 30.dp, haloColor = Color.Blue)
                            }
                        }
                    }
                }
            }
        }
        rule.runOnIdle {
            for (direction in LayoutDirection.entries) {
                val child = children.getValue(direction)
                val actual = child.positionInRoot() - parent.positionInRoot()
                assertEquals("$direction left", frame.left, actual.x, .5f)
                assertEquals("$direction top", frame.top, actual.y, .5f)
                assertEquals(frame.width.toInt(), child.size.width)
                assertEquals(maxOf(frame.width, frame.height).toInt(), child.size.height)
            }
        }
    }

    @Test fun openingSpringMovesAndResizesTheIconWithoutRecomposingIt() {
        val viewport = Size(400f, 760f)
        val start = Rect(275f, 242f, 329f, 296f)
        lateinit var flight: FeatureFlight
        lateinit var scope: CoroutineScope
        lateinit var parent: LayoutCoordinates
        lateinit var child: LayoutCoordinates
        var compositions = 0
        rule.runOnUiThread {
            rule.activity.setContent {
                val stack = rememberNavBackStack(Page.Main)
                scope = rememberCoroutineScope()
                flight = remember(stack) {
                    val owner = FeatureOwner(FeatureLaunchHost(stack), Page.Main.toString())
                    FeatureFlight(FeatureAnchor(owner), Page.Display.toString(), start, 1) {
                        SideEffect { compositions++ }
                        LauncherIcon(FeatureTile.Display, Color.Blue,
                            Modifier.fillMaxSize().onGloballyPositioned { child = it }, floating = true)
                    }
                }
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    Box(Modifier.requiredSize(viewport.width.dp, viewport.height.dp)
                        .onGloballyPositioned { parent = it }) {
                        FeatureWindowIcon(flight, viewport, 30.dp, haloColor = Color.Blue)
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        try {
            val initialCompositions = rule.runOnIdle {
                check(compositions > 0 && child.size.width == start.width.toInt())
                scope.launch { flight.settle(closing = false, preview = null) }
                compositions
            }
            // Stay in the first part of the real opening spring, before the page hides the icon.
            val widths = mutableSetOf<Int>()
            val lefts = mutableSetOf<Float>()
            repeat(5) {
                rule.mainClock.advanceTimeByFrame()
                rule.runOnIdle {
                    val expected = flight.frame(viewport)
                    val actual = child.positionInRoot() - parent.positionInRoot()
                    assertEquals(expected.left, actual.x, .51f)
                    assertEquals(expected.top, actual.y, .51f)
                    assertEquals(expected.width, child.size.width.toFloat(), .51f)
                    assertEquals(expected.height, child.size.height.toFloat(), .51f)
                    widths += child.size.width
                    lefts += actual.x
                    assertEquals(initialCompositions, compositions)
                }
            }
            check(widths.size >= 3 && lefts.size >= 3) { "Static icon: widths=$widths lefts=$lefts" }
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun portraitReturnKeepsItsOuterGlowDuringTheNegativeSpringOvershoot() {
        val samples = movingGlow(Size(400f, 760f), true, 208, 320, 480, 640, 1024)
        val (rising, before, overshoot, late, settled) = samples
        check(before.progress > 0f && overshoot.progress < 0f && late.progress < 0f) { samples }
        check(settled.progress == 0f && settled.glow > .12f) { samples }
        check(rising.glow > .03f && rising.glow < before.glow) { samples }
        check(overshoot.squareOverhang > 0f) { samples }
        // A subpixel aspect-ratio inversion at the end used to clip the entire glow.
        for (sample in listOf(before, overshoot, late)) {
            check(sample.glow > .65f * settled.glow) { samples }
        }
    }

    @Test fun wideReturnCropsTheSquareButLeavesItsSideGlowVisible() {
        val sample = movingGlow(Size(400f, 200f), true, 208).single()
        check(sample.taskAlpha == 0f && sample.squareOverhang > 6f) { sample }
        check(sample.glow > .03f && sample.inside > .95f && sample.outside < .8f) { sample }
    }

    @Test fun whiteGlyphTracksThePlateCenterAcrossOddAndEvenReboundWidths() {
        movingGlow(Size(400f, 760f), true, 288, 320, 336, 352, 368, 384, 416, 480, 528, 560, 624, 672)
    }

    @Test fun openingGlowOutlivesTheMovingArtworkThenFadesOut() {
        val samples = movingGlow(Size(400f, 760f), false, 0, 48, 96, 112, 192)
        val first = samples.first()
        val middle = samples[1]
        val covered = samples.first { it.taskAlpha == 1f }
        check(first.glow > middle.glow && middle.glow > covered.glow) { samples }
        check(covered.progress < .8f && covered.glow > 0f) { samples }
        check(samples.last().progress >= .8f && samples.last().glow < .01f) { samples }
    }

    private data class GlowSample(
        val progress: Float, val taskAlpha: Float, val glow: Float,
        val squareOverhang: Float, val inside: Float, val outside: Float,
    )

    // Render the moving icon and the actual page crop into one synthetic layer. Sample
    // relative to the moving edge, never the initial grid cell or the phone screen.
    private fun movingGlow(viewport: Size, closing: Boolean, vararg times: Long): List<GlowSample> {
        lateinit var sample: GraphicsLayer
        lateinit var flight: FeatureFlight
        lateinit var scope: CoroutineScope
        rule.runOnUiThread {
            rule.activity.setContent {
                val stack = rememberNavBackStack(Page.Main)
                scope = rememberCoroutineScope()
                flight = remember(stack) {
                    val owner = FeatureOwner(FeatureLaunchHost(stack), Page.Main.toString())
                    FeatureFlight(
                        FeatureAnchor(owner), Page.Display.toString(), Rect(166f, 48f, 220f, 102f), 1,
                        icon = { LauncherIcon(FeatureTile.Display, Color.Blue, floating = true) },
                        restored = closing,
                    ).also {
                        it.mounted = true
                        owner.host.flights.add(it)
                    }
                }
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    sample = rememberGraphicsLayer()
                    Box(Modifier.requiredSize(viewport.width.dp, viewport.height.dp).drawWithContent {
                        sample.record { this@drawWithContent.drawContent() }
                        drawLayer(sample)
                    }.background(Color.Black)) {
                        FeatureWindowIcon(flight, viewport, 30.dp, haloColor = Color.Blue)
                        FeatureWindow(flight, viewport, 30.dp, showIcon = false) {
                            Box(Modifier.fillMaxSize().background(Color.Black))
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnIdle { scope.launch { flight.settle(closing = closing, preview = null) } }
            rule.mainClock.advanceTimeByFrame()
            var previous = 0L
            return times.map { time ->
                if (time > previous) rule.mainClock.advanceTimeBy(time - previous)
                previous = time
                val (frame, progress, alpha) = rule.runOnIdle {
                    Triple(flight.frame(viewport), flight.geometryProgress, flight.taskAlpha)
                }
                val pixels = runBlocking { sample.toImageBitmap() }.toPixelMap()
                val left = frame.left.roundToInt()
                val y = (frame.top + frame.width / 2f).roundToInt()
                val x = frame.center.x.roundToInt()
                val bottom = frame.bottom.roundToInt()
                if (closing && progress < .05f && viewport.height > viewport.width) {
                    // Only the symmetric white phone glyph contributes red on this
                    // blue plate. Its centroid must match the unrounded spring center.
                    var red = 0f
                    var moment = 0f
                    for (py in frame.top.roundToInt() until bottom) {
                        for (px in left until frame.right.roundToInt()) {
                            val weight = pixels[px, py].red
                            red += weight
                            moment += weight * (px + .5f - frame.center.x)
                        }
                    }
                    check(red > 0f)
                    assertEquals("glyph drift at ${time}ms, width=${frame.width}", 0f, moment / red, .18f)
                }
                GlowSample(progress, alpha, pixels[left - 2, y].blue - pixels[left - 12, y].blue,
                    frame.width - frame.height, pixels[x, bottom - 3].blue, pixels[x, bottom + 3].blue)
            }.also { android.util.Log.i("FeatureGlowTest", "moving $viewport closing=$closing $it") }
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun glowFadesBothWaysWithoutDimmingThePlateOrChangingThePressMask() {
        val travel = mutableFloatStateOf(0f)
        val press = mutableFloatStateOf(0f)
        lateinit var sample: GraphicsLayer
        rule.runOnUiThread {
            rule.activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    sample = rememberGraphicsLayer()
                    Box(Modifier.requiredSize(86.dp, 86.dp).drawWithContent {
                        sample.record { this@drawWithContent.drawContent() }
                        drawLayer(sample)
                    }.background(Color.Black).padding(16.dp)) {
                        LauncherIcon(FeatureTile.Display, Color.Blue, Modifier.size(54.dp),
                            glow = { featureIconGlow(travel.floatValue) }, pressed = { press.floatValue })
                    }
                }
            }
        }
        fun sampleAt(progress: Float, pressed: Float = 0f): Float {
            rule.runOnIdle {
                travel.floatValue = progress
                press.floatValue = pressed
            }
            rule.waitForIdle()
            val pixels = runBlocking { sample.toImageBitmap() }.toPixelMap()
            assertEquals(1f - .4f * pressed, pixels[43, 43].blue, .01f)
            return pixels[14, 43].blue
        }
        val open = listOf(0f, .2f, .4f, .6f, .8f).map { sampleAt(it) }
        val close = listOf(.8f, .6f, .4f, .2f, 0f).map { sampleAt(it) }
        android.util.Log.i("FeatureGlowTest", "halo open=$open close=$close")
        check(open.zipWithNext().all { (a, b) -> a > b } && open.last() < .01f) { "halo=$open" }
        open.zip(close.asReversed()).forEach { (a, b) -> assertEquals(a, b, .01f) }
        assertEquals(open[2], sampleAt(.4f, 1f), .01f)
    }

    @Test fun extendedPlateOnlyCastsTheSquareIconHalo() {
        lateinit var sample: GraphicsLayer
        rule.runOnUiThread {
            rule.activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    sample = rememberGraphicsLayer()
                    Box(Modifier.requiredSize(86.dp, 146.dp).drawWithContent {
                        sample.record { this@drawWithContent.drawContent() }
                        drawLayer(sample)
                    }.background(Color.Black).padding(16.dp)) {
                        LauncherIcon(FeatureTile.Display, Color.Blue, Modifier.size(54.dp, 114.dp))
                    }
                }
            }
        }
        rule.waitForIdle()
        val pixels = runBlocking { sample.toImageBitmap() }.toPixelMap()
        check(pixels[14, 43].blue > .03f) { "Missing square halo" }
        check(pixels[43, 103].blue > .95f) { "Extended plate is absent" }
        check(pixels[14, 103].blue < .01f && pixels[43, 132].blue < .01f) {
            "The tail of the opening window cast its own shadow"
        }
    }
}
