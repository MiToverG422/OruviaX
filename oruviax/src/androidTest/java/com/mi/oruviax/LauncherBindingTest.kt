package com.mi.oruviax

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.FloatArrayEvaluator
import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.annotation.Keep
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.launcher.FolderBinding
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Small host double for the launcher-only API. Exercises Android's actual ObjectAnimator,
 * including its float-array evaluator and the launcher's sole replacement callback. */
@RunWith(AndroidJUnit4::class)
class LauncherBindingTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Keep class Drawing {
        @JvmField var scale = .32f
        @JvmField var transX = 44f
        @JvmField var transY = 61f
    }

    @Keep class Animation {
        @JvmField val mParams = Drawing()
        @JvmField val finalState = floatArrayOf(.32f, 44f, 61f)
        var frame = finalState.copyOf()
        @JvmField val mAnimator = ObjectAnimator.ofObject(this, "frame", FloatArrayEvaluator(),
            frame.copyOf(), finalState).apply { duration = 200 }
    }

    @Keep class Entry(@JvmField val title: String)
    @Keep class Model(val spanX: Int, val spanY: Int) {
        @JvmField val contents = arrayListOf(Entry("Test"))
    }
    @Keep class Icon(context: Context, val folderInfo: Model) : FrameLayout(context) {
        val itemIconPreview = View(context)
        val selfTitle = TextView(context).apply { text = "Folder" }
        val previewBackground get() = this
        fun getBounds(out: Rect) = out.set(40, 40, width - 40, height - 90)
        fun isScrolling() = false
        fun inIconFallenOrConverting() = false
        init {
            addView(itemIconPreview)
            addView(selfTitle)
        }
    }
    @Keep class Manager(val folderIcon: Icon) {
        @JvmField var mPreviewPage = 0
        val intrinsicIconSize = 200f
        val previewCacheDrawables = hashMapOf(0 to ColorDrawable())
        fun createFirstItemAnimation(end: Runnable, destroy: Boolean) = Animation().apply {
            if (destroy) mAnimator.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = end.run()
            })
        }
    }

    @Test fun realFloatEvaluatorMovesOneIconAndInvokesOneCallback() {
        val binding = FolderBinding(object : ClassLoader(javaClass.classLoader) {
            override fun loadClass(name: String): Class<*> = when (name.substringAfterLast('.')) {
                "PreviewItemManager" -> Manager::class.java
                "FolderPreviewItemAnim" -> Animation::class.java
                "PreviewItemDrawingParams" -> Drawing::class.java
                "FlexibleFolderIcon" -> Icon::class.java
                else -> super.loadClass(name)
            }
        })
        rule.runOnUiThread {
            val activity = rule.activity
            with(activity) {
                val root = activity.findViewById<FrameLayout>(android.R.id.content)
                for (x in 1..2) for (y in 1..2) {
                    val model = Model(x, y)
                    val host = Icon(activity, model)
                    root.addView(host)
                    try {
                        host.layout(0, 0, x * 280, y * 330)
                        host.itemIconPreview.layout(40, 40, host.width - 40, host.height - 90)
                        host.selfTitle.layout(0, host.height - 90, host.width, host.height - 30)
                        val manager = Manager(host)
                        var completed = 0
                        val animation = manager.createFirstItemAnimation({ completed++ }, true)
                        model.contents.add(Entry("Second"))
                        binding.repair(manager, animation)
                        assertEquals(.32f, animation.finalState[0], 0f)
                        model.contents.removeAt(1)
                        binding.repair(manager, animation)
                        assertEquals(1f, animation.finalState[0], 0f)
                        val clock = animation.mAnimator
                        clock.start()
                        clock.currentPlayTime = 100
                        assertEquals(.66f, animation.frame[0], .01f)
                        assertEquals(42f, animation.frame[1], .1f)
                        assertEquals(0, completed)
                        clock.end()
                        assertArrayEquals(floatArrayOf(1f, 40f, 40f), animation.frame, .01f)
                        assertEquals(1, completed)
                        assertEquals(1f, host.itemIconPreview.alpha, 0f)
                        assertEquals(1f, host.selfTitle.alpha, 0f)
                    } finally { root.removeView(host) }
                }
            }
        }
    }
}
