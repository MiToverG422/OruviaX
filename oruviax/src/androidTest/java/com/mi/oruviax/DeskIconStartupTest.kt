package com.mi.oruviax

import android.os.SystemClock
import android.view.ViewTreeObserver
import androidx.activity.compose.setContent
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.launch
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Exercise an empty target map on a real display clock. Times start at the first Home draw,
 * not at process launch. Avoid screenshots or instrumentation idle waits between frames. */
@RunWith(AndroidJUnit4::class)
class DeskIconStartupTest {
    @Test fun homeToFeaturesFirstDraw() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = "desk_icon_first_draw_test"
        app.deleteSharedPreferences(prefs)
        val storage = DeskStorage(app, prefs, preview = true)
        storage.changeStyle(DeskFactoryStyle)
        val depth = DeskDepth()
        val ready = CountDownLatch(1)
        val frames = mutableListOf<String>()
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContent {
                        val appearance = Appearance(flowBackground = true)
                        val kit = appearance.style.kit
                        val targets = rememberONextBoxTargets(storage.tiles)
                        val pager = rememberPagerState(MainTab.Home.ordinal) { MainTab.entries.size }
                        val scope = rememberCoroutineScope()
                        val view = LocalView.current
                        DisposableEffect(view, targets) {
                            val sources = targets.values.distinct()
                            var start = 0L
                            var tap = 0L
                            var last = ""
                            val listener = ViewTreeObserver.OnDrawListener {
                                val now = SystemClock.elapsedRealtime()
                                if (start == 0L) {
                                    start = now
                                    view.postDelayed({
                                        tap = SystemClock.elapsedRealtime()
                                        scope.launch {
                                            pager.animateScrollToPage(MainTab.Features.ordinal,
                                                animationSpec = tween(300, easing = EaseInOut))
                                        }
                                    }, 80)
                                }
                                val desk = depth.editor
                                val grid = desk?.metrics
                                val count = sources.count { it.icons != null }
                                val visible = if (desk == null || grid?.grid?.isAttached != true) emptyList()
                                    else desk.layout.items.filter {
                                        val rect = grid.plate(it)
                                        rect.bottom > desk.origin.y + desk.viewportTop &&
                                            rect.top < desk.origin.y + desk.viewportBottom
                                    }.mapNotNull { targets[FeatureTile.valueOf(it.id)] }
                                val state = "tap=${if (tap == 0L) -1 else tap - start} " +
                                    "firstScreen=${visible.count { it.icons != null }}/${visible.size} " +
                                    "all=$count/${sources.size} page=${pager.settledPage}"
                                if (state != last) {
                                    frames += "${now - start}ms $state"
                                    last = state
                                }
                                if (visible.isNotEmpty() && count == sources.size &&
                                    pager.settledPage == MainTab.Features.ordinal) ready.countDown()
                            }
                            view.viewTreeObserver.addOnDrawListener(listener)
                            onDispose {
                                if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnDrawListener(listener)
                            }
                        }
                        CompositionLocalProvider(
                            LocalAppearance provides appearance,
                            LocalDensity provides appearance.style.pageDensity(LocalDensity.current),
                            LocalDeskStorage provides storage, LocalDeskTargets provides targets, LocalDeskDepth provides depth,
                        ) {
                            kit.Theme(dark = true, accent = appearance.accent) {
                                CompositionLocalProvider(LocalPalette provides kit.palette) {
                                    val stack = rememberNavBackStack(Page.Main)
                                    val scrolls = MainTab.entries.associateWith { key(it) { rememberCouiOpen17PageScroll() } }
                                    MainNavigation(kit, stack, pager, scrolls, rememberTextFieldState(), true, {}) { _, _, _ -> }
                                }
                            }
                        }
                    }
                }
                val loaded = ready.await(10, TimeUnit.SECONDS)
                var report = ""
                scenario.onActivity { report = frames.joinToString("\n") }
                app.testArtifact("desk-icon-startup.txt").writeText(report)
                assertTrue(report, loaded)
            }
        } finally {
            app.deleteSharedPreferences(prefs)
        }
    }
}
