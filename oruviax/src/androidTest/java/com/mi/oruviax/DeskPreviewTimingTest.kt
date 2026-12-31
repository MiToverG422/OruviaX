package com.mi.oruviax

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import androidx.activity.compose.setContent
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalDensity
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.couiopen17.rememberCouiOpen17PageScroll
import com.mi.oruviax.ui.*
import com.mi.oruviax.ui.navigation.Page
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Optional hardware diagnostics (-e layoutFrames 1). Run outside the Compose
 * test clock, with no gesture injection, screenshots or idle waits between frames. */
@RunWith(AndroidJUnit4::class)
class DeskPreviewTimingTest {
    @Test fun recordPreviewTimings() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("layoutFrames") == "1")
        val prefs = "test_desk_preview_frames"
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        context.deleteSharedPreferences(prefs)
        val storage = DeskStorage(context, prefs, preview = true)
        storage.changeStyle(DeskFactoryStyle)
        val report = context.testArtifact("layout-frames.txt")
        report.writeText("Window FrameMetrics, real time, isolated layout settings, flow background enabled\n")
        val monitor = instrumentation.addMonitor(MainActivity::class.java.name, null, false)
        try {
            context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val activity = checkNotNull(instrumentation.waitForMonitorWithTimeout(monitor, 5000) as? MainActivity)
            try {
                instrumentation.runOnMainSync {
                    activity.setContent {
                        val appearance = Appearance(flowBackground = true)
                        val kit = appearance.style.kit
                        CompositionLocalProvider(
                            LocalAppearance provides appearance,
                            LocalDensity provides appearance.style.pageDensity(LocalDensity.current),
                            LocalDeskStorage provides storage,
                        ) {
                            kit.Theme(dark = true, accent = appearance.accent) {
                                CompositionLocalProvider(LocalPalette provides kit.palette) {
                                    val stack = rememberNavBackStack(Page.Main, Page.DeskStyle)
                                    val pager = rememberPagerState(MainTab.Features.ordinal) { MainTab.entries.size }
                                    val scrolls = MainTab.entries.associateWith { key(it) { rememberCouiOpen17PageScroll() } }
                                    MainNavigation(kit, stack, pager, scrolls, rememberTextFieldState(), true, {}) { page, _, pop ->
                                        check(page == Page.DeskStyle)
                                        DeskStylePage(kit, true, pop)
                                    }
                                }
                            }
                        }
                    }
                }
                SystemClock.sleep(1100)
                fun measure(name: String, steps: Int, interval: Long, value: (Int) -> DeskStyle) {
                    val durations = mutableListOf<Long>()
                    var missed = 0
                    var dropped = 0
                    val listener = Window.OnFrameMetricsAvailableListener { _, frame, lost ->
                        dropped += lost
                        val duration = frame.getMetric(FrameMetrics.TOTAL_DURATION)
                        val deadline = frame.getMetric(FrameMetrics.DEADLINE)
                        if (duration > 0 && deadline > 0) {
                            durations += duration
                            if (duration > deadline) missed++
                        }
                    }
                    instrumentation.runOnMainSync { activity.window.addOnFrameMetricsAvailableListener(listener, Handler(Looper.getMainLooper())) }
                    try {
                        repeat(steps) { index ->
                            instrumentation.runOnMainSync { storage.changeStyle(value(index)) }
                            SystemClock.sleep(interval)
                        }
                        SystemClock.sleep(350)
                    } finally {
                        instrumentation.runOnMainSync { activity.window.removeOnFrameMetricsAvailableListener(listener) }
                    }
                    val frames = durations.sorted()
                    check(frames.isNotEmpty()) { "No window frames during $name" }
                    fun ms(q: Float) = frames[(frames.lastIndex * q).roundToInt()] / 1e6
                    report.appendText("$name frames=${frames.size} missed=$missed droppedReports=$dropped " +
                        "p50Ms=${ms(.5f)} p95Ms=${ms(.95f)} maxMs=${ms(1f)}\n")
                }
                val columns = listOf(5, 3, 4, 3, 5, 4)
                measure("columns", 18, 110) { DeskFactoryStyle.copy(columns = columns[it % columns.size]) }
                val corners = listOf(2, 1, 2, 0)
                measure("corner", 12, 155) { DeskFactoryStyle.copy(corner = corners[it % corners.size]) }
                measure("size", 121, 16) { DeskFactoryStyle.copy(iconSize = kotlin.math.abs(it % 40 - 20) * 5) }
                assertEquals(DeskFactoryStyle.copy(iconSize = 100), storage.style)
            } finally {
                instrumentation.runOnMainSync { activity.finish() }
            }
        } finally {
            instrumentation.removeMonitor(monitor)
            context.deleteSharedPreferences(prefs)
        }
    }
}
