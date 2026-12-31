package com.mi.oruviax.launcher.icons

import com.mi.oruviax.diagnostics.FeatureProbe

import android.content.Intent
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputFilter
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import java.util.WeakHashMap

internal fun IconHost.installFolderReturn() {
    val launcher = require(LAUNCHER)
    val folder = require(FOLDER + "Folder")
    val item = require(ITEM)
    val open = folder.methodsNamed("getOpen").first {
        it.parameterCount == 1 && it.parameterTypes[0].isAssignableFrom(launcher)
    }.apply { isAccessible = true }
    val owner = folder.slot("mInfo")
    val id = item.slot("id")
    val container = item.slot("container")
    val launch = checkNotNull(launcher.method("startActivitySafely", View::class.java, Intent::class.java, item))
    val close = checkNotNull(launcher.method("closeOpenFolder", java.lang.Boolean.TYPE))
    around(launch) { call ->
        if (!settings[IconOption.ReturnHome]) return@around call.proceed()
        val activity = call.thisObject
        val entry = call.getArg(2) ?: return@around call.proceed()
        val current = open.invoke(null, activity) as? View ?: return@around call.proceed()
        val info = owner.get(current) ?: return@around call.proceed()
        if (id.get(info) != container.get(entry)) return@around call.proceed()
        val result = call.proceed()
        val started = if (launch.returnType == java.lang.Boolean.TYPE) result == true else result != null
        if (started && current.isAttachedToWindow) bind("dismiss launching folder") {
            if (open.invoke(null, activity) === current) close.invoke(activity, true)
        }
        result
    }
}

internal fun IconHost.installFolderNames() {
    val name = require(FOLDER + "FolderNameEditText")
    val setter = TextView::class.java.getDeclaredMethod("setFilters", Array<InputFilter>::class.java)
    around(setter) { call ->
        if (!name.isInstance(call.thisObject) || !settings[IconOption.LongNames]) return@around call.proceed()
        val source = call.getArg(0) as? Array<*> ?: return@around call.proceed()
        if (source.none { it is InputFilter.LengthFilter }) return@around call.proceed()
        val filters = source.filterIsInstance<InputFilter>().filterNot { it is InputFilter.LengthFilter }
        call.proceed(arrayOf(filters.toTypedArray()))
    }
    name.declaredConstructors.forEach { constructor ->
        after(constructor) { call, _ ->
            val view = call.thisObject as TextView
            if (settings[IconOption.LongNames] && view.filters.any { it is InputFilter.LengthFilter }) {
                view.filters = view.filters.filterNot { it is InputFilter.LengthFilter }.toTypedArray()
            }
        }
    }
    // Some desktop builds additionally truncate by rendered width in a private watcher.
    val folder = type(FOLDER + "OplusFolder") ?: return
    val watcher = folder.field("mTextWatcher") ?: return
    val registered = WeakHashMap<Any, Boolean>()
    folder.declaredConstructors.forEach { constructor ->
        after(constructor) { call, _ ->
            val instance = watcher.get(call.thisObject) ?: return@after
            registered[instance] = true
            val crop = instance.javaClass.method("afterTextChanged", Editable::class.java) ?: return@after
            around(crop) { change ->
                if (registered.containsKey(change.thisObject) && settings[IconOption.LongNames]) null
                else change.proceed()
            }
        }
    }
}

internal fun IconHost.installFolderIndicators() {
    fun scope(marker: Class<*>, draw: String, touch: String, owns: (View, View) -> Boolean) {
        fun owned(view: View): Boolean {
            var ancestor = view.parent
            while (ancestor is View) {
                if (owns(ancestor, view)) return true
                ancestor = ancestor.parent
            }
            return false
        }
        val render = marker.getDeclaredMethod(draw, Canvas::class.java)
        around(render) { call ->
            if (settings[IconOption.Indicator] && owned(call.thisObject as View)) null else call.proceed()
        }
        val input = marker.getDeclaredMethod(touch, MotionEvent::class.java)
        FeatureProbe.record(IconOption.IndicatorTouch.key) {
            around(input) { call ->
                val down = (call.getArg(0) as? MotionEvent)?.actionMasked == MotionEvent.ACTION_DOWN
                if (down && settings.blockIndicator && owned(call.thisObject as View)) false else call.proceed()
            }
        }
    }
    bind("full folder indicators") {
        val folder = require(FOLDER + "OplusFolder")
        val field = folder.slot("mIndicator")
        scope(field.type, "dispatchDraw", "dispatchTouchEvent") { parent, view ->
            folder.isInstance(parent) && field.get(parent) === view
        }
    }
    bind("closed folder indicators") {
        val icon = require(FOLDER + "FlexibleFolderIcon")
        val indicator = checkNotNull(icon.method("getIndicator"))
        val group = type(HOME + "stack.view.IMultipleSizeGroupView")
        val extra = group?.method("getExtraIndicator")
        val current = group?.method("getCurrentVisibleView", java.lang.Boolean.TYPE)
        scope(indicator.returnType, "onDraw", "onTouchEvent") { parent, view ->
            (icon.isInstance(parent) && indicator.invoke(parent) === view) ||
                (group?.isInstance(parent) == true && extra?.invoke(parent) === view &&
                    icon.isInstance(current?.invoke(parent, false)))
        }
    }
}

internal fun IconHost.installFolderSurfaces() {
    val preview = type(FOLDER + "OplusPreviewBackground") ?: type(FOLDER + "PreviewBackground")
    preview?.methodsNamed("drawBackground")?.filter { it.returnType == Void.TYPE }?.forEach { draw ->
        around(draw) { call -> if (settings[IconOption.Background]) null else call.proceed() }
    }
    val bg = preview?.field("mBgView")
    val icon = require(FOLDER + "FolderIcon")
    val getPreview = icon.method("getPreviewBackground")
    val folder = require(FOLDER + "Folder")
    val expanded = type(FOLDER + "OplusFolder")
    val layers = listOfNotNull(expanded?.field("mContentBackground"), expanded?.field("mContentAnimationBackground"))
    val blank = GradientDrawable()
    val surface = folder.field("mBackground")?.takeIf { it.type.isInstance(blank) && it.declaringClass == folder }
    for (kind in listOfNotNull(folder, expanded, icon, type(FOLDER + "FlexibleFolderIcon"))) {
        val draw = kind.methodsNamed("dispatchDraw").firstOrNull { it.parameterCount == 1 } ?: continue
        around(draw) { call ->
            if (!settings[IconOption.Background]) return@around call.proceed()
            val host = call.thisObject
            val saved = if (kind == folder) surface?.get(host) else null
            val hidden = ArrayList<View>(2)
            fun omit(layer: Any?) {
                if (layer is View && layer.visibility == View.VISIBLE) {
                    hidden.add(layer)
                    layer.setTransitionVisibility(View.INVISIBLE)
                }
            }
            try {
                if (saved != null) surface?.set(host, blank)
                if (expanded?.isInstance(host) == true) layers.forEach { omit(it.get(host)) }
                if (icon.isInstance(host)) getPreview?.invoke(host)?.takeIf { preview?.isInstance(it) == true }
                    ?.let { omit(bg?.get(it)) }
                call.proceed()
            } finally {
                if (saved != null && surface?.get(host) === blank) surface.set(host, saved)
                hidden.forEach { it.setTransitionVisibility(View.VISIBLE) }
            }
        }
    }
}
