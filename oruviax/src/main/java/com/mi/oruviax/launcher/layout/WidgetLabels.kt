package com.mi.oruviax.launcher.layout

import android.content.Context
import android.content.Intent
import android.view.View
import com.mi.oruviax.launcher.icons.BUBBLE
import com.mi.oruviax.launcher.icons.HOME
import com.mi.oruviax.launcher.icons.OP_BUBBLE
import com.mi.oruviax.launcher.icons.method
import com.mi.oruviax.launcher.icons.methodsNamed
import com.mi.oruviax.launcher.icons.slot
import java.util.WeakHashMap

internal fun LayoutHost.installIndicatorTap() {
    val entry = require(HOME + "search.IndicatorEntry")
    val launcher = entry.slot("mLauncher")
    val start = entry.getDeclaredMethod("startIndicatorApp", Intent::class.java)
    check(start.returnType == Void.TYPE)
    around(start) { call ->
        val context = launcher.get(call.thisObject) as? Context
        if (!settings.googleTap || context == null || call.getArg(0) != null) return@around call.proceed()
        // Only replace a bare tap. Preserve explicit intents sent by widgets and cards.
        for (action in listOf("android.search.action.GLOBAL_SEARCH", Intent.ACTION_WEB_SEARCH, null)) {
            val opened = runCatching {
                val intent = if (action != null) Intent(action).setPackage(GOOGLE)
                    else context.packageManager.getLaunchIntentForPackage(GOOGLE) ?: return@runCatching false
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                true
            }.getOrDefault(false)
            if (opened) return@around null
        }
        call.proceed()
    }
}

private class TitleState(val visibility: Int, val alpha: Float)

internal fun LayoutHost.installWidgetLabels() {
    val saved = WeakHashMap<View, TitleState>()
    val owners = listOf("card.LauncherCardView", "card.TitleCardView", "card.groupcard.GroupCardView",
        "widget.BaseLauncherAppWidgetHostView", "widget.LauncherAppWidgetHostView",
        "widget.CustomLauncherAppWidgetHostView").mapNotNull { type(HOME + it) }
    val names = owners.associateWith { owner ->
        listOfNotNull(owner.method("getLauncherCardName"), owner.method("getSelfTitle"))
    }
    val updating = ThreadLocal<Boolean>()
    fun hide(label: View) {
        if (updating.get() == true || !settings.hideLabels) return
        if (!saved.containsKey(label)) saved[label] = TitleState(label.visibility, label.alpha)
        updating.set(true)
        try {
            if (label.alpha != 0f) label.alpha = 0f
            if (label.visibility != View.GONE) label.visibility = View.GONE
        } finally { updating.remove() }
    }
    fun isTitle(view: View): Boolean {
        if (saved.containsKey(view)) return true
        var parent = view.parent
        while (parent is View) {
            val current = parent
            for ((type, getters) in names) if (type.isInstance(current) && getters.any { it.invoke(current) === view }) return true
            parent = current.parent
        }
        return false
    }
    for (owner in owners) {
        owner.methodsNamed("onAttachedToWindow", "setCardName", "setCardNameAndUpdateDb", "handleGetViewCallback",
            "setTag", "setCardModel", "setAppWidget", "endDrag", "titleFadeIn", "hideOrShowItemTitle",
            "setTitleVisible", "setSelfTitleVisible", "notifyTextVisible", "setTextVisible", "setTextAlpha",
            "updateTitleText").forEach { method ->
            after(method) { call, _ ->
                if (!settings.hideLabels) return@after
                val view = call.thisObject ?: return@after
                for (getter in names.getValue(owner)) (getter.invoke(view) as? View)?.let(::hide)
            }
        }
    }
    // Overloads such as notifyTextVisible(CellLayout, boolean, boolean) must retain the native arguments.
    // Only override the concrete title view, never arbitrary children of an app widget.
    for (name in listOf(BUBBLE, OP_BUBBLE)) {
        type(name)?.methodsNamed("setTextVisibility", "setTextAlpha", "setVisibility", "setAlpha", "setAlphaInner")
            ?.filter { it.parameterCount == 1 }?.forEach { method ->
                around(method) { call ->
                    val view = call.thisObject as View
                    if (updating.get() == true || !settings.hideLabels || !isTitle(view)) return@around call.proceed()
                    val value: Any = when (method.parameterTypes.first()) {
                        BOOL -> false
                        INT -> if (method.name == "setVisibility") View.GONE else 0
                        FLOAT -> 0f
                        else -> return@around call.proceed()
                    }
                    if (!saved.containsKey(view)) saved[view] = TitleState(view.visibility, view.alpha)
                    call.proceed(arrayOf(value))
                }
            }
    }
    onRefresh {
        if (!settings.hideLabels && saved.isNotEmpty()) {
            val previous = saved.toMap()
            saved.clear()
            previous.forEach { (view, state) ->
                view.visibility = state.visibility
                view.alpha = state.alpha
                view.requestLayout()
            }
        }
    }
}
