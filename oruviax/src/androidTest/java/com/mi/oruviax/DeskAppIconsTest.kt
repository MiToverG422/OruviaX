package com.mi.oruviax

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.oruviax.ui.DeskAppIcons
import com.mi.oruviax.ui.deskAppCover
import com.mi.oruviax.ui.deskAppMask
import com.mi.oruviax.ui.deskCoverColor
import com.mi.oruviax.ui.renderDeskPlate
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeskAppIconsTest {
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val settings = "com.android.settings"
    private val root = File("/my_product/media/theme/uxicons/hdpi/$settings")
    private val spans = listOf(2 to 1, 1 to 2, 2 to 2)

    @Test fun singleAndNestedAdaptiveLayersCanFillANewMaskAndKeepTheirBounds() {
        val layers = listOf(
            AdaptiveIconDrawable(ColorDrawable(Color.BLUE), null),
            AdaptiveIconDrawable(null, ColorDrawable(Color.BLUE)),
            AdaptiveIconDrawable(AdaptiveIconDrawable(ColorDrawable(Color.BLUE), null), null),
        )
        val bounds = Rect(10, 12, 133, 135)
        for (drawable in layers) {
            drawable.bounds = bounds
            val plate = drawable.renderDeskPlate(196, 196, systemCorner = 2, corner = 0)
            assertEquals(Color.BLUE, plate.getPixel(0, 0))
            assertEquals(Color.BLUE, plate.getPixel(195, 195))
            assertEquals(bounds, drawable.bounds)
        }
    }

    @Test fun aFlattenedCircleCanBecomeARoundedSquareWithoutChangingTheGlyph() {
        val icon = Bitmap.createBitmap(196, 196, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        Canvas(icon).apply {
            drawCircle(98f, 98f, 98f, paint.apply { color = Color.BLUE })
            drawRect(74f, 74f, 122f, 122f, paint.apply { color = Color.WHITE })
        }
        val drawable = BitmapDrawable(app.resources, icon)
        val original = drawable.renderDeskPlate(196, 196, systemCorner = 0, corner = 0)
        assertEquals(0, Color.alpha(original.getPixel(24, 24)))
        val complete = drawable.renderDeskPlate(196, 196, systemCorner = 2, corner = 0) {
            AdaptiveIconDrawable(ColorDrawable(Color.GREEN), null)
        }
        assertEquals(Color.GREEN, complete.getPixel(0, 0))
        val plate = drawable.renderDeskPlate(196, 196, systemCorner = 2, corner = 0)
        val masked = Bitmap.createBitmap(196, 196, Bitmap.Config.ARGB_8888)
        Canvas(masked).apply {
            clipPath(deskAppMask(196, 196, 70f, 0, false))
            drawBitmap(plate, null, Rect(0, 0, 196, 196), null)
        }
        assertEquals(0, Color.alpha(masked.getPixel(0, 0)))
        assertEquals(Color.BLUE, masked.getPixel(24, 24))
        assertEquals(Color.BLUE, masked.getPixel(73, 98))
        assertEquals(Color.WHITE, masked.getPixel(74, 98))
    }

    @Test fun settingsUsesBothOriginalLayersForEverySpan() {
        assumeTrue(File(root, "recfg_2x1.png").canRead() && File(root, "recbg_2x1.png").canRead())
        val loader = DeskAppIcons(app, settings, ".Settings", 0x20L, dark = true)
        assertNotNull(loader.load(1, 1, 180, 180, 64f, 0))
        assertTrue(loader.lastSource in listOf("launcher", "package"))
        for ((w, h) in spans) {
            val width = if (w == 1) 180 else 514
            val height = if (h == 1) 180 else 514
            val bitmap = checkNotNull(loader.load(w, h, width, height, 90f, if (w == h) 0 else 2))
            Log.i("DeskAppIcons", "system ${w}x$h from ${loader.lastSource}")
            assertEquals("recfg_${w}x$h", loader.lastSource)
            assertEquals(width, bitmap.width)
            assertEquals(height, bitmap.height)
            assertEquals(0, Color.alpha(bitmap.getPixel(0, 0)))
            assertEquals(255, Color.alpha(bitmap.getPixel(width / 2, height / 2)))
        }
    }

    @Test fun iconThemeSelectsMonochromeAndNightAssetsWithoutChangingSystemSettings() {
        assumeTrue(File(root, "monochrome_2x1.png").canRead() && File(root, "rec_night_2x1.png").canRead())
        fun source(config: Long, dark: Boolean): String? {
            val loader = DeskAppIcons(app, settings, "$settings.Settings", config, dark, native = false)
            assertNotNull(loader.load(2, 1, 320, 120, 48f, 0))
            return loader.lastSource
        }
        val darkIcons = 0x20L or (1L shl 61)
        assertEquals("monochrome", source(0x30L, false))
        assertEquals("recfg_2x1", source(darkIcons, false))
        assertEquals("rec_night_2x1", source(darkIcons, true))
        assertEquals("rec_night_2x1", source(darkIcons or (1L shl 10), false))
        assertEquals("rec_night_2x1", source(0x70L, false))
        assertEquals("coverup", source(0x90L, false))
    }

    @Test fun applicationWithoutDedicatedResourcesUsesItsOwnIconAndLauncherUnderlay() {
        val loader = DeskAppIcons(app, app.packageName, null, 0x20L, dark = false, native = false)
        assertNotNull(loader.load(1, 1, 180, 180, 90f, 2))
        assertTrue(loader.lastSource in listOf("launcher", "package"))
        for ((w, h) in spans) {
            val bitmap = checkNotNull(loader.load(w, h, if (w == 1) 180 else 514, if (h == 1) 180 else 514, 64f, 0))
            Log.i("DeskAppIcons", "app ${w}x$h from ${loader.lastSource}")
            assertEquals("coverup", loader.lastSource)
            assertEquals(0, Color.alpha(bitmap.getPixel(0, 0)))
            assertEquals(255, Color.alpha(bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)))
            if (root.isDirectory) {
                val launcher = app.packageManager.getResourcesForApplication("com.android.launcher")
                assertTrue(launcher.getIdentifier("ux_icon_mt_layer_${w}x$h", "drawable", "com.android.launcher") != 0)
            }
        }
        assertNull(loader.load(0, 1, 100, 100, 30f, 0))
        assertNull(loader.lastSource)
        assertNull(DeskAppIcons(app, "../settings", null, null, false).load(2, 1, 200, 100, 30f, 0))
    }

    @Test fun coverColorKeepsTheOriginalNeighbourThresholdAtTransparentEdges() {
        // Both colours belong to the same bin. Vary the red channel across the
        // contrast cut-off and compare with a full scan, including clipped windows.
        val random = kotlin.random.Random(17)
        for (delta in 43..45) repeat(10) {
            val icon = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888)
            for (y in 0..11) for (x in 0..11) {
                val red = when (random.nextInt(10)) {
                    0, 1 -> continue
                    2 -> 4 + delta
                    else -> 4
                }
                icon.setPixel(x, y, Color.rgb(red, 5, 6))
            }
            val accepted = mutableListOf<Int>()
            for (y in 0..11) for (x in 0..11) {
                val red = Color.red(icon.getPixel(x, y))
                if (red == 0) continue
                var total = 0
                var close = 0
                for (v in maxOf(0, y - 3)..minOf(11, y + 3)) for (u in maxOf(0, x - 3)..minOf(11, x + 3)) {
                    val other = Color.red(icon.getPixel(u, v))
                    if (other == 0 || x == u && y == v) continue
                    total++
                    if (kotlin.math.abs(red - other) < 44) close++
                }
                if (total == 0 || close.toFloat() / total >= .85f) accepted += red
            }
            assertEquals(Color.rgb(accepted.sum() / accepted.size, 5, 6), deskCoverColor(icon))
        }
    }

    @Test fun coverupCentersTheCompleteIconAtC17Scale() {
        val icon = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        icon.eraseColor(Color.RED)
        assertEquals(Color.RED, deskCoverColor(icon))
        for ((w, h) in spans) {
            val width = w * 100
            val height = h * 100
            val cover = deskAppCover(null, icon, "_${w}x$h", width, height, Color.BLUE, true)
            val radius = if (w == h) 49 else 37
            val cx = width / 2
            val cy = height / 2
            assertEquals(Color.RED, cover.getPixel(cx + radius - 2, cy))
            assertEquals(Color.BLUE, cover.getPixel(cx + radius + 1, cy))
            assertEquals(Color.BLUE, cover.getPixel(cx + radius - 2, cy + radius - 2))
        }
    }
}
