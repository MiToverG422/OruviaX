package com.mi.oruviax

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.ui.DawnRenderer
import com.mi.oruviax.ui.DawnTone
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DawnRenderingTest {
    private val bitmap = Bitmap.createBitmap(1160, 819, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap)
    private val blue = Color(0xFF4169E1)

    private fun DawnRenderer.frame(progress: Float) {
        bitmap.eraseColor(0)
        draw(canvas, bitmap.width.toFloat(), bitmap.height.toFloat(), progress)
    }

    private fun pixel(x: Int, y: Int, rgb: Int) {
        val actual = bitmap.getPixel(x, y)
        val message = "($x, $y) expected #${rgb.toString(16)}, got #${actual.toUInt().toString(16)}"
        assertEquals(message, 255, actual ushr 24)
        // Allow rounding differences between browser and Android gradient compositing.
        for (shift in 0..16 step 8) {
            assertEquals(message, ((rgb shr shift) and 255).toDouble(),
                ((actual shr shift) and 255).toDouble(), 5.0)
        }
    }

    @Test fun allSixFinishesMatchTheApprovedPosters() {
        // Samples from design/ota-03-dawn/still, away from labels and corner clips.
        fun check(dark: Boolean, tone: DawnTone, top: Int, left: Int, glint: Int, base: Int, edge: Int) {
            DawnRenderer(dark, tone, blue).frame(1f)
            pixel(1020, 110, top)
            pixel(154, 620, left)
            pixel(746, 761, glint)
            pixel(546, 800, base)
            pixel(975, 773, edge)
        }
        check(false, DawnTone.Red,     0xE7BDC5, 0xF9EDE8, 0xFCE8E3, 0xF79C93, 0xDA706D)
        check(false, DawnTone.Dynamic, 0xBDBFE8, 0xE7F1F9, 0xE2EDFC, 0x91B0F8, 0x6884DC)
        check(false, DawnTone.Grey,    0xD0D1D4, 0xF0F1F1, 0xEFEFF0, 0xC0C4C9, 0x9DA1A7)
        check(true,  DawnTone.Red,     0x2F2C31, 0x493435, 0xAE7064, 0xBF796C, 0x805049)
        check(true,  DawnTone.Dynamic, 0x292C37, 0x2D3A51, 0x6280B0, 0x6A8BC2, 0x455C84)
        check(true,  DawnTone.Grey,    0x2C3033, 0x3A3E43, 0x868A8E, 0x919599, 0x616468)
    }

    @Test fun entranceTracksTheMovingHighlightWithACustomAccent() {
        // design/ota-03-dawn/source/dawn.cjs at 0, 500 and 1000 ms with mint.
        fun check(dark: Boolean, start: Int, middle: Int, end: Int) {
            val renderer = DawnRenderer(dark, DawnTone.Dynamic, Color(0xFF008577))
            renderer.frame(0f)
            pixel(746, 761, start)
            renderer.frame(.5f)
            pixel(746, 761, middle)
            renderer.frame(1f)
            pixel(746, 761, end)
        }
        check(false, 0xBAE3DA, 0x48D6C2, 0xDCF9F0)
        check(true, 0x263133, 0x337569, 0x53A693)
    }
}
