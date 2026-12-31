package com.mi.oruviax.launcher.pages

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.app.Activity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import com.mi.oruviax.launcher.icons.*
import com.mi.oruviax.launcher.layout.*
import kotlin.math.abs

private class Transform(val view: View) {
    val x = view.translationX
    private val y = view.translationY
    private val sx = view.scaleX
    private val sy = view.scaleY
    private val opacity = view.alpha
    private val visibility = view.visibility

    fun apply(offset: Float = 0f, alpha: Float = 1f, forceVisible: Boolean = false) {
        view.translationX = x + offset
        view.translationY = y
        view.scaleX = sx
        view.scaleY = sy
        view.alpha = opacity * alpha
        view.visibility = if (forceVisible) View.VISIBLE else visibility
    }
}

internal class LibrarySession(val host: LibraryHost, val screen: Activity) {
    val manager = checkNotNull(screen.query("getStateManager"))
    val workspace = screen.query("getWorkspace") as ViewGroup
    val drawer = screen.query("getAppsView") as ViewGroup
    private val swipe = LibrarySwipe(this)
    private val api = host.playback
    private val touchSetter = host.launcher.method("setTouchInProgress", BOOL)
    private val snap = workspace.javaClass.entry("snapToPageImmediately", INT)
    private val duration = workspace.javaClass.method("calculateScrollDuration", FLOAT, INT)
    private val curve by lazy {
        workspace.query("getMDefaultInterpolator") as? TimeInterpolator ?:
            workspace.member("mDefaultInterpolator") as? TimeInterpolator ?: PathInterpolator(.2f, 0f, 0f, 1f)
    }
    private val rest = host.states.method("setRestState", host.stateType)
    private var previousRest: Any? = null
    private var launched = false
    private var changing = false
    private var player: Any? = null
    private var animation: ValueAnimator? = null
    private var desktop = emptyList<Transform>()
    private var restore = emptyList<Transform>()
    var panel: LibraryPanel? = null
        private set
    var returningFolder: ViewGroup? = null
        private set
    var transitioning = false
        private set
    var entering = false
        private set
    var fraction = 0f
        private set
    var targetDesktop = false
        private set
    val active get() = panel?.active == true
    val ownsTouch get() = swipe.owns
    val state get() = host.state.invoke(manager)
    val returning get() = active && launched && !transitioning && !changing
    val canLeave get() = active && !transitioning && !changing && state === host.allApps &&
        panel?.let { !it.reordering && !it.searching && it.apps.query("isPersonalTab") != true } == true

    fun touch(event: MotionEvent, cancel: () -> Unit) = swipe.event(event, cancel)

    fun prepare() {
        if (panel == null) panel = LibraryPanel(host, screen, manager, drawer)
        checkNotNull(panel).prepare()
    }

    private inline fun <T> internalChange(block: () -> T): T {
        val previous = changing
        changing = true
        return try { block() } finally { changing = previous }
    }

    fun begin(enter: Boolean, page: Int = -1) = internalChange {
        val current = checkNotNull(panel)
        transitioning = true
        entering = enter
        if (enter) {
            desktop = listOfNotNull(workspace, screen.query("getHotseat") as? View,
                workspace.query("getPageIndicator") as? View).distinct().map(::Transform)
            snap.invoke(workspace, page)
            current.activate()
        } else {
            releaseReturn()
            current.closeFolders(false)
        }
        restore = (desktop.map { it.view } + current.apps + current.layout.parents).distinct().map(::Transform)
        val playback = api.create(manager, if (enter) host.allApps else host.normal)
        player = playback
        api.start.invoke(playback)
        if (enter) current.showTab()
        render(0f)
    }

    fun render(value: Float) {
        val current = checkNotNull(panel)
        fraction = value
        api.seek.invoke(player, value)
        val opened = if (entering) value else 1f - value
        val width = workspace.width.toFloat()
        for (item in desktop) {
            val home = item.view === workspace
            item.apply(-opened * width, if (home) 1f else 1f - opened, home)
        }
        current.apps.apply {
            translationX = width * (1f - opened)
            translationY = 0f
            alpha = 1f
            visibility = View.VISIBLE
        }
        drawer.visibility = View.INVISIBLE
        current.layout.pin(true)
    }

    fun settle(complete: Boolean, speed: Int = 0, listener: Animator.AnimatorListener? = null) {
        val target = if (complete) 1f else 0f
        val distance = workspace.width * abs(target - fraction)
        val time = if (speed == 0) workspace.member("mPageSnapAnimationDuration") as? Int
            else duration?.invoke(workspace, distance, if (entering) -speed else speed) as? Int
        targetDesktop = complete != entering
        val next = ValueAnimator.ofFloat(fraction, target)
        next.duration = (time ?: 360).coerceIn(120, 600).toLong()
        next.interpolator = curve
        next.addUpdateListener {
            if (next === animation) guarded { render(it.animatedValue as Float) }
        }
        next.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationStart(animation: Animator) {
                host.bind("home animation start") { listener?.onAnimationStart(animation) }
            }
            override fun onAnimationEnd(animation: Animator) {
                if (this@LibrarySession.animation !== next) return
                this@LibrarySession.animation = null
                guarded { finish(complete) }
                host.bind("home animation end") { listener?.onAnimationEnd(animation) }
            }
            override fun onAnimationCancel(animation: Animator) {
                host.bind("home animation cancel") { listener?.onAnimationCancel(animation) }
            }
        })
        animation = next
        next.start()
    }

    fun endAnimation() { animation?.end() }
    fun resumeAnimation(): Boolean {
        val running = animation ?: return false
        animation = null
        running.cancel()
        return true
    }

    private fun restoreViews() {
        restore.forEach { it.apply() }
        restore = emptyList()
    }

    private fun finish(complete: Boolean) = internalChange {
        val show = entering == complete
        restoreViews()
        val playback = player
        if (playback != null) {
            if (!complete) api.cancel.invoke(playback)
            api.finish.invoke(playback)
            player = null
        }
        api.commit(manager, if (show) host.allApps else host.normal)
        if (show) showLibrary() else detach()
        transitioning = false
    }

    private fun showLibrary() {
        val current = checkNotNull(panel)
        current.showTab()
        host.data.ensure(current)
        current.layout.refresh()
    }

    private fun detach() {
        releaseReturn()
        panel?.deactivate()
        desktop = emptyList()
        host.bind("release workspace") {
            workspace.query("resetTouchState")
            workspace.requestDisallowInterceptTouchEvent(false)
            touchSetter?.invoke(screen, false)
        }
    }

    private inline fun guarded(block: () -> Unit): Boolean = try {
        block()
        true
    } catch (error: Throwable) {
        host.bind("interrupt horizontal transition") { throw error }
        abort(reset = true, destroying = false)
        false
    }

    fun back(listener: Animator.AnimatorListener? = null): Boolean {
        if (!canLeave || swipe.owns || host.floating.invoke(null, screen) != null ||
            screen.query("isAllAppsViewInSelectState") == true) return false
        swipe.reset()
        return guarded { begin(false); settle(true, listener = listener) }
    }

    fun starting(icon: View?) {
        if (!active || transitioning) return
        var ancestor = icon
        returningFolder = null
        while (ancestor != null) {
            if (ancestor is ViewGroup && ancestor.javaClass.name == CATEGORY && panel?.ownsFolder(ancestor) == true) {
                returningFolder = ancestor
                break
            }
            ancestor = ancestor.parent as? View
        }
        if (!launched) previousRest = manager.member("mRestState")
        launched = true
        rest?.invoke(manager, host.allApps)
    }

    fun releaseReturnIfIdle() {
        if (!returning || state !== host.allApps || !screen.hasWindowFocus() || screen.query("isResumed") == false) return
        val query = host.type(HOME + "anim.engine.helper.AnimStateQueryUtil")
        val launcher = host.require(HOME + "Launcher")
        if (query?.method("isAppClosing", launcher)?.invoke(null, screen) == true) return
        val gesture = screen.query("getOverviewPanel").query("isGustureActive")
            ?: query?.method("isAppAnimRunning", launcher)?.invoke(null, screen)
        if (gesture != true) releaseReturn()
    }

    fun releaseReturn() {
        if (!launched) return
        returningFolder = null
        launched = false
        host.bind("restore original rest state") {
            if (manager.member("mRestState") === host.allApps) rest?.invoke(manager, previousRest)
        }
        previousRest = null
    }

    fun nativeState(destination: Any?, start: Boolean) {
        if (changing || !active) return
        if (start) {
            if (transitioning) abort(reset = false, destroying = true)
        } else if (destination === host.normal && returning) {
            guarded {
                internalChange { api.commit(manager, host.allApps) }
                panel?.layout?.prepareReturn(returningFolder)
            }
        } else if (destination === host.normal || destination === host.overview && !returning) {
            swipe.reset(true)
            detach()
        }
    }

    private fun abort(reset: Boolean, destroying: Boolean) = internalChange {
        val needRestore = active || transitioning
        swipe.reset(true)
        resumeAnimation()
        restoreViews()
        val playback = player
        player = null
        if (playback != null) {
            host.bind("cancel playback") { api.cancel.invoke(playback) }
            host.bind("end playback") { api.finish.invoke(playback) }
        }
        transitioning = false
        if (needRestore && reset) {
            releaseReturn()
            if (!destroying) host.bind("settle desktop") { api.commit(manager, host.normal) }
            host.bind("release panel") { detach() }
        }
    }

    fun pause() {
        swipe.reset(true)
        if (transitioning) guarded {
            resumeAnimation()
            finish(false)
        }
    }

    fun dispose(destroying: Boolean) {
        try { abort(true, destroying) } finally { panel?.dispose(); panel = null }
    }
}
