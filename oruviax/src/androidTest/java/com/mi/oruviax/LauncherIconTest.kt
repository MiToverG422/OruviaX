package com.mi.oruviax

import android.animation.AnimatorInflater
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.AnimatedVectorDrawable
import android.util.TypedValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.oruviax.ui.AppearanceStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LauncherIconTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun onlyTheSavedLauncherIsVisibleAndTheHostStaysEnabled() {
        val saved = AppearanceStore(context.getSharedPreferences("appearance", Context.MODE_PRIVATE)).read().icons
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)
        val pm = context.packageManager
        val entries = pm.queryIntentActivities(intent, 0).map { it.activityInfo.name }
        val expected = if (saved == AppIcons.Classic) ClassicLauncher::class.java else Launcher::class.java
        assertEquals(if (context.moduleIconHidden()) emptyList() else listOf(expected.name), entries)
        val host = android.content.ComponentName(context, MainActivity::class.java)
        val info = pm.getActivityInfo(host, 0)
        assertTrue(info.enabled)
        assertFalse(info.exported)
    }

    @Test fun managerCanAlwaysResolveThePermanentSettingsEntry() {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory("de.robv.android.xposed.category.MODULE_SETTINGS")
            .setPackage(context.packageName)
        val entry = context.packageManager.queryIntentActivities(intent, 0).single().activityInfo
        assertEquals(ModuleSettings::class.java.name, entry.name)
        assertTrue(entry.enabled && entry.exported)
    }

    @Test fun classicResourcesRetainTheOriginalGearAndThemedCutout() {
        for (id in listOf(R.mipmap.ic_launcher_classic, R.mipmap.ic_launcher_classic_round, AppIcons.Classic.logo)) {
            val icon = requireNotNull(context.getDrawable(id)).mutate()
            val image = Bitmap.createBitmap(500, 500, Bitmap.Config.ARGB_8888)
            icon.setBounds(0, 0, 500, 500)
            icon.draw(Canvas(image))
            assertEquals(0xFFE8E0F0.toInt(), image.getPixel(250, 250))
            assertEquals(0xFFB9AAC9.toInt(), image.getPixel(250, 84))
            assertEquals(0xFF887798.toInt(), image.getPixel(250, 302))
            if (id != AppIcons.Classic.logo) {
                val adaptive = icon as AdaptiveIconDrawable
                val mono = requireNotNull(adaptive.monochrome).mutate()
                mono.bounds = requireNotNull(adaptive.foreground).bounds
                mono.setTint(Color.CYAN)
                image.eraseColor(Color.TRANSPARENT)
                mono.draw(Canvas(image))
                assertEquals(Color.TRANSPARENT, image.getPixel(250, 250))
                assertEquals(Color.CYAN, image.getPixel(250, 84))
                assertEquals(Color.CYAN, image.getPixel(250, 302))
            }
        }
    }

    @Test fun bothLauncherShapesAndAboutKeepTheSameSignalAndMatrix() {
        for (id in listOf(R.mipmap.ic_launcher, R.mipmap.ic_launcher_round, R.drawable.ic_oruviax_logo)) {
            val icon = requireNotNull(context.getDrawable(id)).mutate()
            val image = Bitmap.createBitmap(500, 500, Bitmap.Config.ARGB_8888)
            icon.setBounds(0, 0, image.width, image.height)
            icon.draw(Canvas(image))
            // Sample the centers of the upper-right light, top rail, face and eye.
            assertEquals(0xFFFF4938.toInt(), image.getPixel(381, 118))
            assertEquals(0xFFF5F3E9.toInt(), image.getPixel(250, 64))
            assertEquals(0xFFF5F3E9.toInt(), image.getPixel(250, 250))
            assertTrue(Color.red(image.getPixel(214, 262)) < 64)
            if (icon is AdaptiveIconDrawable) {
                val mono = requireNotNull(icon.monochrome).mutate()
                mono.bounds = requireNotNull(icon.foreground).bounds
                mono.setTint(Color.MAGENTA)
                image.eraseColor(Color.TRANSPARENT)
                mono.draw(Canvas(image))
                assertEquals(Color.MAGENTA, image.getPixel(381, 118))
                assertEquals(Color.MAGENTA, image.getPixel(250, 64))
                assertEquals(Color.MAGENTA, image.getPixel(250, 250))
                assertEquals(Color.TRANSPARENT, image.getPixel(214, 262))
            }
        }
    }

    @Test fun bothLauncherShapesExposeATintableMask() {
        val icons = listOf(R.mipmap.ic_launcher, R.mipmap.ic_launcher_round)
        assertTrue(context.applicationInfo.icon in icons)
        for (id in icons) {
            val icon = context.getDrawable(id) as AdaptiveIconDrawable
            assertNotNull(icon.background)
            assertNotNull(icon.foreground)
            val mask = requireNotNull(icon.monochrome).mutate()
            mask.setTint(Color.GREEN)
            mask.setBounds(0, 0, 150, 150)
            val image = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888)
            mask.draw(Canvas(image))
            val pixels = IntArray(150 * 150)
            image.getPixels(pixels, 0, 150, 0, 0, 150, 150)
            assertTrue(pixels.count { it == Color.GREEN } > 1000)
            assertTrue(pixels.count { it == Color.TRANSPARENT } > pixels.size / 2)
        }
    }

    @Test fun launchThemeUsesAnimatedGear() {
        val theme = context.resources.newTheme().apply { applyStyle(R.style.Theme_OruviaX, true) }
        val value = TypedValue()
        assertTrue(theme.resolveAttribute(android.R.attr.windowSplashScreenAnimatedIcon, value, true))
        assertEquals(R.drawable.ic_launcher_splash, value.resourceId)
        assertTrue(context.getDrawable(value.resourceId) is AnimatedVectorDrawable)
        theme.applyStyle(AppIcons.Classic.splashTheme, true)
        assertTrue(theme.resolveAttribute(android.R.attr.windowSplashScreenAnimatedIcon, value, true))
        assertEquals(R.drawable.ic_launcher_classic_splash, value.resourceId)
        assertTrue(context.getDrawable(value.resourceId) is AnimatedVectorDrawable)
        assertEquals(500L, AnimatorInflater.loadAnimator(context, R.animator.launch_gear_turn).totalDuration)
        assertEquals(500L, AnimatorInflater.loadAnimator(context, R.animator.launch_mark_enter).totalDuration)
    }
}
