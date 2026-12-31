package com.mi.oruviax

import android.app.Notification
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.oruviax.ui.Appearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotificationIconTest {
    private fun notificationIcon(classic: Boolean): android.graphics.drawable.Drawable {
        // Building a notification locally exercises resource loading without posting it.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val notification = Notification.Builder(context, "icon-test")
            .setSmallIcon(Appearance(classicIcon = classic).icons.notification)
            .build()
        val icon = requireNotNull(notification.smallIcon)
        return requireNotNull(icon.loadDrawable(context)).mutate()
    }

    @Test fun classicSmallIconKeepsTheTransparentInsetAndSolidGear() {
        val drawable = notificationIcon(classic = true)
        drawable.setTint(Color.CYAN)
        drawable.setBounds(0, 0, 96, 96)
        val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        drawable.draw(Canvas(bitmap))
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(48, 48))
        assertEquals(Color.CYAN, bitmap.getPixel(48, 10))
        assertEquals(Color.CYAN, bitmap.getPixel(48, 63))
    }

    @Test fun systemSmallIconRetainsItsSignalAndEyeCutoutsWhenTinted() {
        val drawable = notificationIcon(classic = false)
        for (scale in listOf(1, 4)) {
            val size = 24 * scale
            val tint = if (scale == 1) Color.CYAN else Color.BLACK
            drawable.setTint(tint)
            drawable.setBounds(0, 0, size, size)
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            drawable.draw(Canvas(bitmap))
            fun pixel(x: Float, y: Float) = bitmap.getPixel((x * scale).toInt(), (y * scale).toInt())
            assertEquals(tint, pixel(12f, 12f))
            assertEquals(tint, pixel(19.1f, 4.9f))
            assertEquals(Color.TRANSPARENT, pixel(0f, 0f))
            assertEquals(Color.TRANSPARENT, pixel(12f, 7f))
            assertTrue(Color.alpha(pixel(9.65f, 12.8f)) < 48)
            assertTrue(Color.alpha(pixel(14.35f, 12.8f)) < 48)
        }
    }
}
