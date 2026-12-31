package com.mi.oruviax

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.LayerDrawable
import androidx.compose.ui.geometry.Size
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.oruviax.ui.DeskIconLayers
import com.mi.oruviax.ui.deskFolderIconProgress
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeskIconLayerTest {
    @Test fun boundsAlphaAndOrderMatchPlatformLayerDrawableForAllExpandedFormats() {
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        fun blank(w: Int, h: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        fun source(w: Int, h: Int, color: Int) = blank(w, h).apply {
            Canvas(this).drawCircle(w / 2f, h / 2f, 40f, Paint(3).also { it.color = color })
        }
        fun layer(image: Bitmap) = BitmapDrawable(resources, image).apply {
            paint.flags = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
        }
        val single = source(100, 100, Color.BLUE)
        val renderer = DeskIconLayers()
        for ((w, h) in listOf(264 to 100, 100 to 264, 264 to 264)) {
            val expanded = source(w, h, Color.RED)
            val lower = layer(single)
            val upper = layer(expanded)
            val reference = LayerDrawable(arrayOf(lower, upper))
            for (ms in listOf(0, 48, 80, 144, 300, 460, 600)) {
                val t = deskFolderIconProgress(ms / 1000f)
                val width = (w + (36 - w) * t).toInt()
                val height = (h + (36 - h) * t).toInt()
                reference.setBounds(0, 0, width, height)
                lower.alpha = (255f * t).toInt()
                upper.alpha = (255f * (1f - t)).toInt()
                val expected = blank(width, height)
                val actual = blank(width, height)
                reference.draw(Canvas(expected))
                renderer.draw(Canvas(actual), Size(width.toFloat(), height.toFloat()), single, expanded, t)
                fun pixels(image: Bitmap) = IntArray(width * height).also {
                    image.getPixels(it, 0, width, 0, 0, width, height)
                }
                assertArrayEquals("$w × $h at $ms ms", pixels(expected), pixels(actual))
            }
        }
    }
}
