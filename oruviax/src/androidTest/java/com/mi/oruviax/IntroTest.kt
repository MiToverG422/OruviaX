package com.mi.oruviax

import android.app.LocaleManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.LocaleList
import android.os.SystemClock
import android.view.ViewGroup
import androidx.activity.BackEventCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.oruviax.ui.intro.IntroActivity
import com.mi.oruviax.ui.intro.IntroClock
import com.mi.oruviax.ui.intro.IntroLiquid
import com.mi.oruviax.ui.intro.IntroTiming
import com.mi.oruviax.ui.intro.IntroTitles
import com.mi.oruviax.ui.intro.IntroView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IntroTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun localizedGreetingAndFreshTitle() {
        val greetings = mapOf(
            "zh-CN" to "你好", "zh-TW" to "你好", "zh-HK" to "你好",
            "yue-Hans" to "你好", "yue-Hant" to "你好", "en" to "Hello",
            "ja" to "こんにちは", "ko" to "안녕하세요", "vi" to "Xin chào", "ru" to "Привет",
        )
        val bitmap = Bitmap.createBitmap(530, 1155, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { translate(265f, 577.5f); scale(.5f, .5f) }
        for ((tag, greeting) in greetings) {
            val translated = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
                setLocales(LocaleList.forLanguageTags(tag))
            })
            assertEquals(tag, greeting, translated.getString(R.string.intro_greeting))
            val titles = IntroTitles(translated)
            val rest = (IntroTiming.OldGone + IntroTiming.Write) * .5f
            for (at in floatArrayOf(IntroTiming.Greeting + 2f, IntroTiming.Dial + 2f,
                    IntroTiming.Rewind + 1f, rest, IntroTiming.Write + .75f,
                    IntroTiming.NewSet + .74f, IntroTiming.Fresh + 2.22f)) {
                bitmap.eraseColor(0)
                titles.draw(canvas, at)
                // The center of the dial must be empty between the two sweeps, apart from the hand.
                if (at == rest) {
                    for (i in 80..450 step 10) if (i !in 250..280) assertEquals(0, bitmap.getPixel(i, 577))
                }
            }
        }
        bitmap.recycle()
    }

    @Test fun burstClearsBefore750msOfBlackAndGreeting() {
        val drops = IntroLiquid()
        val titles = IntroTitles(context)
        val bitmap = Bitmap.createBitmap(424, 924, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { translate(212f, 462f); scale(.4f, .4f) }
        val pixels = IntArray(bitmap.width * bitmap.height)
        fun light(at: Float): Int {
            bitmap.eraseColor(0xff000000.toInt())
            drops.draw(canvas, at / IntroTiming.LiquidRate)
            titles.draw(canvas, at)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            return pixels.count { (it and 0xffffff) != 0 }
        }
        assertTrue(light(IntroTiming.Burst) > light(IntroTiming.Burst - .16f))
        assertTrue(light(IntroTiming.Burst + .52f) > 100)
        for (i in 0..15) assertEquals(0, light(IntroTiming.Quiet + i * .05f))
        assertTrue(light(IntroTiming.Greeting + .55f) > 100)
        bitmap.recycle()
    }

    @Test fun finalRingMovesAndStretchesAroundAStationaryLogo() {
        val clock = IntroClock(context)
        val bitmap = Bitmap.createBitmap(480, 480, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { translate(240f, 449f) }
        val pixels = IntArray(480 * 480)
        fun litArc(idle: Float): Set<Int> {
            // Composite over the real plate. On a transparent bitmap, even the dim
            // guide returns unpremultiplied white RGB outside the filled gear.
            bitmap.eraseColor(0xff202022.toInt())
            clock.draw(canvas, 9f, idle)
            bitmap.getPixels(pixels, 0, 480, 0, 0, 480, 480)
            assertEquals(0xffff4938.toInt(), bitmap.getPixel(375, 105))
            return pixels.indices.filterTo(HashSet()) {
                val x = it % 480 - 240
                val y = it / 480 - 240
                x * x + y * y > 132 * 132 && (pixels[it] and 255) > 190
            }
        }
        val stroke = IntroTiming.RingStroke
        val original = litArc(0f)
        val dots = pixels.indices.filter {
            val x = it % 480 - 240
            val y = it / 480 - 240
            x * x + y * y < 120 * 120 && (pixels[it] and 255) > 215
        }
        assertTrue(dots.isNotEmpty())
        fun dotLight() = dots.map { pixels[it] and 255 }.average()
        val short = litArc(stroke)
        val bright = dotLight()
        litArc(stroke + IntroTiming.DotPeriod / 2)
        assertTrue("dots should dim slowly", dotLight() < bright - 40)
        assertTrue("no dot disappears", dots.all { (pixels[it] and 255) > 115 })
        for (frame in 1..30) {
            litArc(stroke + frame * stroke / 15f)
            assertTrue("guide moved on frame $frame", original.all { (pixels[it] and 255) > 60 })
        }
        val long = litArc(stroke * 1.5f)
        val opposite = litArc(stroke * 2)
        assertTrue("lit area ${short.size} -> ${long.size}", short.isNotEmpty() && long.size > 3 * short.size)
        assertTrue("opposite arcs overlap", short.intersect(opposite).isEmpty())
        assertTrue("path did not close after one lap", short == litArc(stroke * 3))
        bitmap.recycle()
    }

    @Test fun newNameAndSignatureUseTheSameRedX() {
        val titles = IntroTitles(context)
        val bitmap = Bitmap.createBitmap(1060, 800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { translate(530f, 400f) }
        fun check(width: Float, y: Float) {
            val x = (530f + (421 - 231) * width / 462f).toInt()
            assertEquals(0xfff50514.toInt(), bitmap.getPixel(x, (400 + y).toInt()))
        }
        titles.draw(canvas, IntroTiming.Fresh - .13f)
        check(751f, 0f)
        bitmap.eraseColor(0)
        titles.draw(canvas, IntroTiming.Fresh + 2.17f)
        check(751f * .945f, -98f)
        bitmap.eraseColor(0)
        titles.signature(canvas, 9f)
        check(618f, 202f)
        bitmap.recycle()
    }

    @Test fun replayPausesAndReturnsWithoutCompletingSetup() {
        val pendingBefore = IntroActivity.pending(context)
        val manager = requireNotNull(context.getSystemService(LocaleManager::class.java))
        val original = manager.applicationLocales
        ActivityScenario.launch<IntroActivity>(IntroActivity.replay(context)).use { scenario ->
            fun IntroActivity.scene() = findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as IntroView
            SystemClock.sleep(650)
            var before = 0f
            scenario.onActivity { before = it.scene().seconds }
            assertTrue(before > 0f)
            scenario.moveToState(Lifecycle.State.CREATED)
            SystemClock.sleep(650)
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity {
                val view = it.scene()
                assertTrue(view.seconds - before < .5f)
                if (view.seconds < IntroTiming.Finish) view.performClick()
            }
            SystemClock.sleep(800)
            scenario.onActivity {
                val view = it.scene()
                assertTrue(view.seconds >= IntroTiming.Finish)
                val arrow = view.getChildAt(1)
                assertTrue(arrow.isShown)
                arrow.performClick()
                arrow.performClick()
            }
            SystemClock.sleep(1100)
            scenario.onActivity {
                assertTrue(it.scene().language.isShown)
                assertEquals(it.getString(R.string.intro_next), it.scene().getChildAt(1).contentDescription)
                val back = it.onBackPressedDispatcher
                back.dispatchOnBackStarted(BackEventCompat(0f, 600f, 0f, 0))
                back.dispatchOnBackProgressed(BackEventCompat(500f, 600f, .62f, 0))
                back.dispatchOnBackCancelled()
            }
            SystemClock.sleep(390)
            scenario.onActivity {
                assertTrue(it.scene().language.isShown && it.scene().getChildAt(1).isEnabled)
            }
            scenario.recreate()
            SystemClock.sleep(380)
            scenario.onActivity {
                assertTrue(it.scene().language.isShown)
                it.onBackPressedDispatcher.onBackPressed()
            }
            SystemClock.sleep(760)
            scenario.onActivity {
                assertTrue(!it.scene().language.isShown)
                assertTrue(it.scene().seconds >= IntroTiming.Finish)
                it.scene().getChildAt(1).performClick()
            }
            SystemClock.sleep(980)
            scenario.onActivity {
                assertTrue(it.scene().language.isShown)
                it.scene().getChildAt(1).performClick()
            }
        }
        assertEquals(original, manager.applicationLocales)
        assertEquals(pendingBefore, IntroActivity.pending(context))
    }
}
