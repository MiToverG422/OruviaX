package com.mi.oruviax

import android.animation.ValueAnimator
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.oruviax.launcher.DissolveMotion
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LauncherMotionTest {
    @Test fun cancellationAndEndRestoreOriginalViewsForEverySpan() {
        val runner = InstrumentationRegistry.getInstrumentation()
        runner.runOnMainSync {
            val context = runner.targetContext
            for (x in 1..2) for (y in 1..2) {
                val host = FrameLayout(context)
                host.layout(0, 0, 280*x, 330*y)
                val plate = View(context)
                val title = TextView(context).apply { text = "Folder" }
                host.addView(plate)
                host.addView(title)
                plate.layout(40, 40, 280*x-40, 330*y-90)
                title.layout(0, 330*y-90, 280*x, 330*y-30)
                title.alpha = .7f
                plate.alpha = .8f
                var frames = 0
                val cache = object : ColorDrawable() { override fun invalidateSelf() { frames++ } }
                val motion = DissolveMotion(host, plate, title, cache, floatArrayOf(1f,40f,40f), 200f, x, y, "Test")
                val clock = ValueAnimator.ofFloat(0f,1f)
                clock.setCurrentFraction(.5f)
                motion.onAnimationUpdate(clock)
                assertEquals(.4f, plate.alpha, .001f)
                assertEquals(0f, title.alpha, .001f)
                assertEquals(40f, plate.left + plate.translationX + plate.pivotX * (1f - plate.scaleX), .01f)
                assertEquals(40f, plate.top + plate.translationY + plate.pivotY * (1f - plate.scaleY), .01f)
                assertTrue(frames > 0)
                motion.onAnimationCancel(clock)
                motion.onAnimationEnd(clock)
                assertEquals(.8f, plate.alpha, .001f)
                assertEquals(.7f, title.alpha, .001f)
                assertEquals(1f, plate.scaleX, .001f)
                assertEquals(1f, plate.scaleY, .001f)
                assertEquals(0f, plate.translationX, .001f)
                assertEquals(0f, plate.translationY, .001f)
            }
        }
    }
}
