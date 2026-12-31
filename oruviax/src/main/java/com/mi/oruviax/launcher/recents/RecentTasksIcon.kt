package com.mi.oruviax.launcher.recents

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.mi.oruviax.launcher.reportLauncherFailure
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.WeakHashMap

internal fun installRecentIconPress(
    api: XposedInterface,
    loader: ClassLoader,
    task: Class<*>,
    settings: () -> RecentSettings,
) {
    val binding = sequenceOf("com.android.quickstep.views.TaskView", "com.android.quickstep.views.c")
        .firstNotNullOfOrNull { name ->
            runCatching { TaskIconBinding(loader, loader.loadClass(name).asSubclass(View::class.java), task) }.getOrNull()
        } ?: error("TaskView icon and details methods unavailable")
    val gestures = TaskIconGestures(binding, settings)
    // Only the task card owns these events. Neither workspace icons nor View listeners are replaced.
    recentHook(api, binding.dispatch) { chain ->
        val card = chain.thisObject as? View ?: return@recentHook chain.proceed()
        val event = chain.getArg(0) as? MotionEvent ?: return@recentHook chain.proceed()
        val down = event.actionMasked == MotionEvent.ACTION_DOWN
        if (runCatching { gestures.consume(card, event) }.getOrDefault(false)) return@recentHook true
        val accepted = chain.proceed()
        if (down && accepted != true) gestures.clear(card)
        accepted
    }
}

private class TaskIconGestures(
    private val binding: TaskIconBinding,
    private val settings: () -> RecentSettings,
) : View.OnAttachStateChangeListener {
    private val pending = WeakHashMap<View, Hold>()

    private inner class Hold(card: View, target: TaskIcon, val press: RecentIconPress, val down: Long) : Runnable {
        private val owner = WeakReference(card)
        private val icon = WeakReference(target.icon)
        private val task = WeakReference(target.task)
        var handled = false
        var canceling = false

        override fun run() {
            val view = owner.get() ?: return
            if (pending[view] !== this) return
            runCatching {
                if (!settings().iconDetails) return@runCatching
                val current = binding.hit(view, press) ?: return@runCatching
                if (current.task !== task.get() || current.icon !== icon.get()) return@runCatching
                val launch = binding.prepare(view, current) ?: return@runCatching
                // Finish the native tap sequence before opening details so UP cannot launch the app.
                val cancel = MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
                canceling = true
                try {
                    view.dispatchTouchEvent(cancel)
                } finally {
                    canceling = false
                    cancel.recycle()
                }
                handled = true
                view.isPressed = false
                launch()
            }.onFailure { reportLauncherFailure("open task icon details", it) }
            if (!handled) clear(view)
        }
    }

    fun consume(card: View, event: MotionEvent): Boolean {
        val tracked = pending[card]
        if (tracked?.canceling == true) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                clear(card)
                if (event.pointerCount != 1 || !settings().iconDetails) return false
                val press = RecentIconPress(event.rawX, event.rawY, ViewConfiguration.get(card.context).scaledTouchSlop)
                val target = binding.hit(card, press) ?: return false
                val hold = Hold(card, target, press, event.downTime)
                pending[card] = hold
                card.addOnAttachStateChangeListener(this)
                if (!card.postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())) clear(card)
                return false
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> clear(card)
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                if (tracked != null && !tracked.handled &&
                    (event.pointerCount != 1 || !tracked.press.withinSlop(event.rawX, event.rawY))
                ) clear(card)
            }
        }
        return tracked?.handled == true
    }

    fun clear(card: View) {
        val hold = pending.remove(card) ?: return
        card.removeOnAttachStateChangeListener(this)
        card.removeCallbacks(hold)
    }

    override fun onViewAttachedToWindow(v: View) = Unit
    override fun onViewDetachedFromWindow(v: View) = clear(v)
}

private class TaskIcon(val task: Any, val icon: View)

private class TaskIconBinding(loader: ClassLoader, card: Class<out View>, task: Class<*>) {
    val dispatch = card.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java)
        .also { check(it.returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(it.modifiers)) }
    private val items = card.getMethod("getTaskIdAttributeContainers")
    private val slot = checkNotNull(items.returnType.componentType)
    private val iconType = runCatching { card.getMethod("getIconView").returnType }
        .getOrElse { loader.loadClass("com.android.quickstep.views.IconView") }
    private val iconField = slot.member(iconType)
    private val taskField = slot.member(task)
    private val activity = card.declaredFields.single {
        !Modifier.isStatic(it.modifiers) && Activity::class.java.isAssignableFrom(it.type)
    }.apply { isAccessible = true }
    private val recents = card.getMethod("getRecentsView")
    private val overview = if (card.simpleName == "TaskView") null
        else loader.loadClass("com.android.launcher3.LauncherState").getField("OVERVIEW")
    private val item = loader.loadClass("com.android.launcher3.model.data.ItemInfo")
    private val info = card.declaredMethods.filter {
        !it.isBridge && !Modifier.isStatic(it.modifiers) && item.isAssignableFrom(it.returnType) &&
            it.parameterTypes.contentEquals(arrayOf(task))
    }.let { candidates -> candidates.singleOrNull { it.name == "getItemInfo" } ?: candidates.single() }
        .apply { isAccessible = true }
    private val component = item.getMethod("getTargetComponent")
    private val bounds = loader.loadClass("com.android.launcher3.Utilities")
        .getDeclaredMethod("getViewBounds", View::class.java)
    private val details = loader.loadClass("com.android.launcher3.util.OplusPackageManagerHelper").getDeclaredMethod(
        "startDetailsActivityForInfo", Context::class.java, item, Rect::class.java, Bundle::class.java,
    ).also { check(Modifier.isStatic(it.modifiers)) }

    private fun Class<*>.member(type: Class<*>) =
        declaredFields.single { it.type == type && !Modifier.isStatic(it.modifiers) }.apply { isAccessible = true }

    private fun Any.read(name: String): Any? = javaClass.getMethod(name).invoke(this)

    private fun inOverview(card: View): Boolean {
        val host = recents.invoke(card) ?: return false
        if (host.read("getOverviewStateEnabled") != true) return false
        return if (overview == null) {
            host.read("canLaunchFullscreenTask") == true && host.read("isSplitSelectionActive") == false
        } else {
            val manager = activity.get(card)?.read("getStateManager") ?: return false
            manager.read("getState") === overview.get(null)
        }
    }

    fun hit(card: View, point: RecentIconPress): TaskIcon? {
        if (!card.isAttachedToWindow || !card.hasWindowFocus() || !card.isShown || card.alpha <= 0f) return null
        fun contains(view: View) = view.isShown && view.alpha > 0f &&
            (bounds.invoke(null, view) as Rect).contains(point.x.toInt(), point.y.toInt())
        val slots = (items.invoke(card) as? Array<*>)?.filterNotNull() ?: return null
        for (entry in slots) {
            val icon = iconField.get(entry) as? View ?: continue
            if (!contains(icon)) continue
            val task = taskField.get(entry) ?: return null
            return if (inOverview(card)) TaskIcon(task, icon) else null
        }
        // A separate ColorOS header is safe to resolve only when the card has a single task.
        val only = slots.singleOrNull() ?: return null
        val id = card.resources.getIdentifier("oplus_task_header_app_icon", "id", "com.android.launcher")
        if (id == 0) return null
        val header = card.findViewById<View>(id) ?: return null
        if (!contains(header) || !inOverview(card)) return null
        return TaskIcon(taskField.get(only) ?: return null, header)
    }

    /** Use the launcher's ItemInfo, preserving the selected task's user/profile and source bounds. */
    fun prepare(card: View, target: TaskIcon): (() -> Unit)? {
        val entry = info.invoke(card, target.task) ?: return null
        if (component.invoke(entry) == null) return null
        val context = activity.get(card) as? Activity ?: return null
        if (context.isFinishing || context.isDestroyed) return null
        val options = (context.read("getResidentActivityOptions") as? ActivityOptions)?.toBundle() ?: return null
        val rect = bounds.invoke(null, target.icon) as? Rect ?: return null
        return { details.invoke(null, context, entry, rect, options) }
    }
}
