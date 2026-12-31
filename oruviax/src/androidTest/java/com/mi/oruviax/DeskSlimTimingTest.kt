package com.mi.oruviax

import android.app.Instrumentation
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Window
import androidx.activity.compose.setContent
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.couiopen17.rememberCouiOpen17PageScroll
import com.mi.oruviax.ui.*
import com.mi.oruviax.ui.navigation.Page
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt in with -e deskFrames 1. Use the real display clock and a separate metrics thread.
 * Measure the activity window only. Startup and icon loading are outside the four intervals. */
@RunWith(AndroidJUnit4::class)
class DeskSlimTimingTest {
    private data class Frame(val vsync: Long, val duration: Long, val deadline: Long, val lost: Int)
    private val frames = mutableListOf<Frame>()
    private val intervals = linkedMapOf<String, LongRange>()
    private val listener = Window.OnFrameMetricsAvailableListener { _, metrics, lost ->
        frames += Frame(metrics.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP),
            metrics.getMetric(FrameMetrics.TOTAL_DURATION), metrics.getMetric(FrameMetrics.DEADLINE), lost)
    }

    private suspend fun measure(name: String, action: suspend () -> Unit) {
        val start = withFrameNanos { it }
        action()
        intervals[name] = start until withFrameNanos { it }
    }

    private fun report() {
        for ((name, interval) in intervals) {
            val sample = frames.filter { it.vsync in interval && it.duration > 0 && it.deadline > 0 }
            check(sample.isNotEmpty()) { "No window frames for $name" }
            val times = sample.map { it.duration }.sorted()
            fun ms(q: Float) = (times[(times.lastIndex * q).roundToInt()] / 1000L) / 1000.0
            val missed = sample.count { it.duration > it.deadline }
            val text = "${BuildConfig.BUILD_TYPE} $name frames=${sample.size} missed=$missed " +
                "droppedReports=${sample.sumOf { it.lost }} p50Ms=${ms(.5f)} p95Ms=${ms(.95f)} maxMs=${ms(1f)}"
            Log.i("DeskSlimTiming", text)
            InstrumentationRegistry.getInstrumentation().sendStatus(2, Bundle().apply {
                putString(Instrumentation.REPORT_KEY_STREAMRESULT, "\nDeskSlimTiming $text\n")
            })
        }
    }

    @Test fun compareDeskFrames() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("deskFrames") == "1")
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = "test_desk_slim_frames"
        app.deleteSharedPreferences(prefs)
        val storage = DeskStorage(app, prefs, preview = true)
        storage.changeStyle(DeskFactoryStyle)
        val ids = storage.tiles.map { it.name }
        val folder = DeskItem("folder:1", 0, 0, members = ids.take(8))
        val icon = DeskItem(ids[8], 1, 0)
        // Reserve the next row for a reversible drop without changing the folder.
        storage.save(DeskLayout(4, listOf(folder, icon) + ids.drop(9).mapIndexed { i, id ->
            DeskItem(id, i % 4, 2 + i / 4)
        }))
        val depth = DeskDepth()
        val finished = CountDownLatch(1)
        var failure: Throwable? = null
        val worker = HandlerThread("DeskFrameMetrics").apply { start() }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.window.addOnFrameMetricsAvailableListener(listener, Handler(worker.looper))
                    activity.setContent {
                        val appearance = Appearance(flowBackground = true)
                        val kit = appearance.style.kit
                        val view = LocalView.current
                        val targets = rememberONextBoxTargets(storage.tiles)
                        val pager = rememberPagerState(MainTab.Features.ordinal) { MainTab.entries.size }
                        val scrolls = MainTab.entries.associateWith { key(it) { rememberCouiOpen17PageScroll() } }
                        CompositionLocalProvider(
                            LocalAppearance provides appearance,
                            LocalDensity provides appearance.style.pageDensity(LocalDensity.current),
                            LocalDeskStorage provides storage, LocalDeskTargets provides targets, LocalDeskDepth provides depth,
                        ) {
                            kit.Theme(dark = true, accent = appearance.accent) {
                                CompositionLocalProvider(LocalPalette provides kit.palette) {
                                    MainNavigation(kit, rememberNavBackStack(Page.Main), pager, scrolls,
                                        rememberTextFieldState(), true, {}) { _, _, _ -> error("Unexpected navigation") }
                                }
                            }
                        }
                        LaunchedEffect(Unit) {
                            try {
                                withTimeout(25_000) {
                                    val scroll = scrolls.getValue(MainTab.Features).content
                                    suspend fun ready() {
                                        while (depth.editor?.metrics?.grid?.isAttached != true ||
                                            targets.values.any { it.icons == null }) withFrameNanos { }
                                    }
                                    ready()
                                    measure("tabs") {
                                        repeat(8) {
                                            val tab = if (it % 2 == 0) MainTab.Home else MainTab.Features
                                            pager.animateScrollToPage(tab.ordinal, animationSpec = tween(300, easing = EaseInOut))
                                        }
                                    }
                                    ready()
                                    val bottom = scroll.maxValue
                                    check(bottom in 1 until Int.MAX_VALUE) { "Expected a scrollable grid" }
                                    measure("scroll") {
                                        repeat(8) {
                                            scroll.animateScrollTo(if (it % 2 == 0) bottom else 0, tween(420, easing = EaseInOut))
                                        }
                                    }
                                    val desk = checkNotNull(depth.editor)
                                    measure("folder") {
                                        repeat(3) {
                                            desk.openFolder(folder.id)
                                            while (depth.folderMotion?.outlineReady != true) withFrameNanos { }
                                            checkNotNull(depth.folderMotion).closing = true
                                            while (depth.folderMotion != null) withFrameNanos { }
                                        }
                                    }
                                    val origin = IntArray(2).also(view::getLocationInWindow)
                                    val offset = Offset(origin[0].toFloat(), origin[1].toFloat())
                                    measure("drag") {
                                        repeat(3) { drag(activity, desk, icon.id, offset) }
                                    }
                                    // Allow the render thread to publish the last measured frames.
                                    repeat(4) { withFrameNanos { } }
                                }
                            } catch (t: Throwable) {
                                failure = t
                            } finally {
                                finished.countDown()
                            }
                        }
                    }
                }
                try {
                    check(finished.await(30, TimeUnit.SECONDS)) { "Desk scene stalled after ${intervals.keys}" }
                    failure?.let { throw it }
                } finally {
                    scenario.onActivity { it.window.removeOnFrameMetricsAvailableListener(listener) }
                }
            }
        } finally {
            worker.quitSafely()
            worker.join()
            app.deleteSharedPreferences(prefs)
        }
        report()
    }

    private suspend fun drag(activity: MainActivity, desk: DeskEditor, id: String, offset: Offset) {
        val grid = checkNotNull(desk.metrics)
        val item = checkNotNull(desk.item(id))
        val next = item.copy(y = 1 - item.y)
        val start = grid.plate(item).center + offset
        val end = grid.plate(next).center + offset
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, p: Offset) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, p.x, p.y, 0)
            try {
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                activity.dispatchTouchEvent(event)
            } finally {
                event.recycle()
            }
        }
        send(MotionEvent.ACTION_DOWN, start)
        try {
            while (desk.focus != id) withFrameNanos { }
            val begin = withFrameNanos { it }
            do {
                val t = ((withFrameNanos { it } - begin) / 420_000_000f).coerceAtMost(1f)
                send(MotionEvent.ACTION_MOVE, start + (end - start) * t)
            } while (t < 1f)
            check(desk.drag?.head?.id == id) { "Drag was not captured" }
        } catch (t: Throwable) {
            send(MotionEvent.ACTION_CANCEL, start)
            throw t
        }
        send(MotionEvent.ACTION_UP, end)
        while (desk.drag != null) withFrameNanos { }
        check(desk.item(id) == next) { "Drag missed the empty row" }
    }
}
