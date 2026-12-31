package com.mi.oruviax.launcher.icons

import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import java.util.Collections
import java.util.WeakHashMap

internal fun badgeOption(flags: Int, hasShortcut: Boolean): IconOption? = when {
    hasShortcut -> IconOption.Shortcut
    flags and (2 or 16) != 0 -> null // Instant and archived apps have their own status marker.
    flags and 4 != 0 -> IconOption.Clone
    flags and 1 != 0 -> IconOption.Work
    else -> null
}

internal fun IconHost.installBadges() {
    val model = require(HOME + "icons.BitmapInfo")
    val drawable = require(HOME + "icons.FastBitmapDrawable")
    val setter = checkNotNull(drawable.method("setBadge", Drawable::class.java))
    val flags = model.slot("flags")
    val shortcut = model.field("badgeInfo")
    val labels = Collections.synchronizedMap(WeakHashMap<Any, IconOption>())
    fun category(bitmap: Any) = badgeOption(flags.getInt(bitmap), shortcut?.get(bitmap) != null)
    fun apply(icon: Any?, kind: IconOption?) {
        when {
            icon == null -> return
            drawable.isInstance(icon) -> {
                if (kind == null) labels.remove(icon) else labels[icon] = kind
                if (kind != null && settings[kind]) setter.invoke(icon, null as Any?)
            }
            icon is LayerDrawable -> for (i in 0 until icon.numberOfLayers) apply(icon.getDrawable(i), kind)
            icon is Drawable && kind == IconOption.Work && settings[kind] -> {
                // Fancy drawables are renamed between builds. Resolve from the bound instance.
                icon.javaClass.method("setWorkFlag", java.lang.Boolean.TYPE, Integer.TYPE)?.invoke(icon, false, 0)
            }
        }
    }
    around(setter) { call ->
        val kind = labels[call.thisObject]
        if (kind != null && settings[kind] && call.getArg(0) != null) call.proceed(arrayOfNulls<Any>(1))
        else call.proceed()
    }
    model.methodsNamed("applyFlags").forEach { method ->
        val position = method.parameterTypes.indexOf(drawable)
        if (position < 0) return@forEach
        around(method) { call ->
            val kind = category(call.thisObject!!)
            val icon = call.getArg(position) ?: return@around call.proceed()
            if (kind == null) labels.remove(icon) else labels[icon] = kind
            val suppress = kind != null && settings[kind]
            val result = if (suppress && method.parameterCount == 3 && method.parameterTypes[2] == Integer.TYPE) {
                // Use the desktop's own FLAG_NO_BADGE. Keep opacity, themed flags and source metadata.
                call.proceed(arrayOf(call.getArg(0), icon, (call.getArg(2) as Int) or 2))
            } else call.proceed()
            if (suppress) apply(icon, kind)
            result
        }
    }
    drawable.methodsNamed("getConstantState").forEach { method ->
        after(method) { call, state ->
            if (state != null) labels[call.thisObject]?.let { labels[state] = it }
        }
    }
    type(drawable.name + "\$FastBitmapConstantState")?.methodsNamed("newDrawable")?.forEach { method ->
        after(method) { call, copy -> labels[call.thisObject]?.let { apply(copy, it) } }
    }
    val info = require(HOME + "model.data.ItemInfoWithIcon")
    val bitmap = info.slot("bitmap")
    val getIcon = checkNotNull(require(BUBBLE).method("getIcon"))
    for (name in listOf(BUBBLE, OP_BUBBLE)) {
        type(name)?.methodsNamed("applyIconAndLabel", "resetBadgeState",
            "setIconToVisibleForFIView", "setIconVisibleForFIView", "setIconVisibleForFIViewImp")?.forEach { method ->
            after(method) { call, _ ->
                val view = call.thisObject as? View ?: return@after
                val item = call.args.firstOrNull()?.takeIf(info::isInstance) ?: view.tag?.takeIf(info::isInstance)
                    ?: return@after
                val data = bitmap.get(item) ?: return@after
                apply(getIcon.invoke(view), category(data))
            }
        }
        deopt(name, "applyFromWorkspaceItem", "applyFromApplicationInfo", "applyIconAndLabel", "setIconVisible")
    }
    deopt(info.name, "newIcon")
    deopt(model.name, "newIcon")
}

internal fun IconHost.installUpdateDots() {
    for (name in listOf(BUBBLE, OP_BUBBLE)) {
        type(name)?.methodsNamed("isShouldShowGreenDot", "drawNewUpdateDotIfNecessary")?.forEach { method ->
            val value = when (method.returnType) {
                java.lang.Boolean.TYPE, Boolean::class.javaObjectType -> false
                Void.TYPE -> null
                else -> return@forEach
            }
            around(method) { call -> if (settings[IconOption.Updates]) value else call.proceed() }
        }
        deopt(name, "onDraw", "draw", "drawNewUpdateDotIfNecessary")
    }
}
