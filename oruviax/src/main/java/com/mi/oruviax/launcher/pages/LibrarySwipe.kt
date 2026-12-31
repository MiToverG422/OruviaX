package com.mi.oruviax.launcher.pages

import android.appwidget.AppWidgetHostView
import android.graphics.Rect
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import com.mi.oruviax.launcher.icons.*
import com.mi.oruviax.launcher.layout.INT
import kotlin.math.abs

/** An unclaimed stream always continues to Launcher. Once cancelled it must never resume there,
 * even if a second pointer arrives, the activity pauses or the page is disabled mid-swipe. */
internal class LibrarySwipe(private val session: LibrarySession) {
    private enum class Path { Left, Right, Home }
    private val workspace = session.workspace
    private val screen = session.screen
    private val host = session.host
    private val config = ViewConfiguration.get(screen)
    private val slop = config.scaledTouchSlop.coerceAtLeast(1)
    private val threshold = (workspace.member("mFlingThresholdVelocity") as? Int)?.coerceAtLeast(1)
        ?: config.scaledMinimumFlingVelocity
    private val pageScroll = workspace.javaClass.entry("getScrollForPage", INT)
    private val pageId = workspace.javaClass.entry("getScreenIdForPageIndex", INT)
    private val countPages = workspace.javaClass.entry("getPageCount")
    private val countPanels = workspace.javaClass.method("getPanelCount")
    private val currentPage = workspace.javaClass.entry("getCurrentPage")
    private val nextPage = workspace.javaClass.method("getNextPage")
    private val switching = workspace.javaClass.method("isSwitchingState")
    private val loading = host.launcher.method("isWorkspaceLoading")
    private val selecting = host.launcher.method("isAllAppsViewInSelectState")
    private val drag = host.launcher.entry("getDragController")
    private val dragging = drag.returnType.entry("isDragging")
    private val bounds = Rect()
    private var path: Path? = null
    private var originX = 0f
    private var originY = 0f
    private var start = 0f
    private var page = -1
    private var waiting = false
    private var discard = false
    private var tracker: VelocityTracker? = null
    var claimed = false
        private set
    val owns get() = claimed || discard

    private fun hit(view: View, e: MotionEvent) = view.visibility == View.VISIBLE && view.alpha > 0f &&
        view.getGlobalVisibleRect(bounds) && bounds.contains(e.rawX.toInt(), e.rawY.toInt())

    private fun childConsumes(root: ViewGroup, e: MotionEvent): Boolean {
        for (i in root.childCount - 1 downTo 0) {
            val child = root.getChildAt(i)
            if (!hit(child, e)) continue
            if (child is AppWidgetHostView || child.canScrollHorizontally(-1) || child.canScrollHorizontally(1)) return true
            if (child is ViewGroup && childConsumes(child, e)) return true
        }
        return false
    }

    private fun lastPage(): Int {
        val count = countPages.invoke(workspace) as Int
        val panels = countPanels?.invoke(workspace) as? Int ?: 1
        val next = nextPage?.invoke(workspace) as? Int ?: -1
        val index = if (next in 0 until count) next else currentPage.invoke(workspace) as Int
        if (index !in 0 until count || panels < 1) return -1
        val rtl = workspace.layoutDirection == View.LAYOUT_DIRECTION_RTL
        if (if (rtl) index != 0 else index < count - panels) return -1
        return if ((pageId.invoke(workspace, index) as Int) >= 0) index else -1
    }

    private fun atEdge() = abs(workspace.scrollX.toLong() - (pageScroll.invoke(workspace, page) as Int)) <= slop
    private fun free() = session.panel?.reordering != true && host.floating.invoke(null, screen) == null &&
        selecting?.invoke(screen) != true && loading?.invoke(screen) != true &&
        dragging.invoke(drag.invoke(screen)) != true && host.supports()

    private fun candidate(e: MotionEvent): Path? {
        if (session.active) {
            if (!session.canLeave || !free()) return null
            val panel = session.panel ?: return null
            val apps = panel.apps
            val nav = apps.rootWindowInsets?.getInsets(WindowInsets.Type.navigationBars())?.bottom ?: 0
            val zone = maxOf(nav, (48f * apps.resources.displayMetrics.density).toInt())
            if (hit(apps, e) && e.rawY >= bounds.bottom - zone) return Path.Home
            val grid = panel.category ?: return null
            return if (hit(grid, e) && !childConsumes(grid, e)) Path.Right else null
        }
        if (session.state !== host.normal || switching?.invoke(workspace) == true) return null
        page = lastPage()
        if (page < 0 || !hit(workspace, e) || !free() || childConsumes(workspace, e)) return null
        waiting = !atEdge()
        return Path.Left
    }

    fun reset(interrupted: Boolean = false) {
        if (interrupted && claimed) discard = true
        path = null
        claimed = false
        waiting = false
        tracker?.recycle()
        tracker = null
    }

    private fun down(e: MotionEvent): Boolean {
        discard = false
        reset()
        start = 0f
        if (session.transitioning) {
            if (session.targetDesktop) session.endAnimation()
            else if (session.resumeAnimation()) {
                start = session.fraction
                claimed = true
                path = if (session.entering) Path.Left else Path.Right
            } else { discard = true; return true }
        }
        if (!claimed) {
            session.releaseReturnIfIdle()
            path = candidate(e) ?: return false
        }
        originX = e.rawX
        originY = e.rawY
        tracker = VelocityTracker.obtain().also { it.addMovement(e) }
        return claimed
    }

    fun event(e: MotionEvent, cancel: () -> Unit): Boolean {
        val action = e.actionMasked
        if (action == MotionEvent.ACTION_DOWN) return down(e)
        val up = action == MotionEvent.ACTION_UP
        val cancelled = action == MotionEvent.ACTION_CANCEL
        if (discard) {
            if (up || cancelled) discard = false
            return true
        }
        val direction = path ?: return false
        if (cancelled || e.pointerCount != 1 || action == MotionEvent.ACTION_POINTER_DOWN) {
            val intercepted = claimed
            reset(!cancelled)
            if (intercepted) session.settle(false)
            return intercepted
        }
        if (!claimed && (session.panel?.reordering == true || up ||
                e.eventTime - e.downTime >= ViewConfiguration.getLongPressTimeout())) {
            reset()
            return false
        }
        if (waiting) {
            if (atEdge()) {
                waiting = false
                originX = e.rawX
                originY = e.rawY
                tracker?.clear()
                tracker?.addMovement(e)
            }
            return false
        }
        tracker?.addMovement(e)
        val dx = e.rawX - originX
        val dy = e.rawY - originY
        val home = direction == Path.Home
        val enter = direction == Path.Left
        val forward = if (home) -dy else if (enter) -dx else dx
        val lateral = abs(if (home) dx else dy)
        if (!claimed) {
            if (forward < -slop || lateral > slop && lateral * 1.4f >= abs(forward)) {
                reset()
                return false
            }
            if (action != MotionEvent.ACTION_MOVE || forward <= slop * 1.5f) return false
            val allowed = if (enter) session.state === host.normal && page == lastPage() && atEdge() &&
                session.drawer.query("needShowCategoryTab") == true else session.canLeave
            if (!allowed || !free() || workspace.width <= 0) { reset(); return false }
            if (enter) session.prepare()
            claimed = true
            cancel()
            session.begin(enter, page)
        }
        val width = workspace.width.coerceAtLeast(1)
        val distance = start * width + forward
        if (action == MotionEvent.ACTION_MOVE || up) session.render((distance / width).coerceIn(0f, 1f))
        if (up) {
            val v = checkNotNull(tracker)
            v.computeCurrentVelocity(1000, config.scaledMaximumFlingVelocity.toFloat())
            val speed = if (home) -v.yVelocity else if (enter) -v.xVelocity else v.xVelocity
            val fast = abs(distance) > 25f && abs(speed) > threshold
            session.settle(if (fast) speed > 0 else distance > width * 0.4f, if (fast) speed.toInt() else 0)
            reset()
        }
        return true
    }
}
