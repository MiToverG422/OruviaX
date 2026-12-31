package com.mi.oruviax.launcher.icons

import android.content.Context
import android.view.View
import java.util.Collections
import java.util.WeakHashMap
import java.util.stream.Stream

private const val POPUP = HOME + "popup."

private fun IconHost.menuCallers() {
    deopt(POPUP + "model.ShortcutDataBuilder", "collectDefaultSystemShortcuts", "buildPopupData", "a", "b")
    deopt(POPUP + "presenter.Launcher3PopupPresenter", "showForLauncherIcon")
    deopt(POPUP + "OplusPopupContainerWithArrow", "showForIcon")
}

internal fun IconHost.installFlatMenu() {
    val info = require(ITEM)
    val added = info.slot("mAddShortcutCount")
    val query = checkNotNull(require(POPUP + "PopupDataProvider").method("getNotificationKeysForItem", info))
    check(added.type == Integer.TYPE && List::class.java.isAssignableFrom(query.returnType))
    around(query) { call ->
        // The launcher has collected deep shortcuts and is about to decide how to group actions.
        // This counter controls the group only. Keep the actual shortcuts and notification keys.
        if (settings[IconOption.FlatMenu]) call.getArg(0)?.let { added.setInt(it, 0) }
        call.proceed()
    }
    menuCallers()
}

internal fun IconHost.installWidgetMenu() {
    val info = require(ITEM)
    val model = require(HOME + "model.data.WorkspaceItemInfo")
    val kind = info.slot("itemType")
    val disabled = checkNotNull(info.method("isDisabled"))
    val promise = model.method("isPromise") ?: model.method("hasPromiseIconUi")
    val archived = info.method("getIsArchived")
    val waiting = info.method("isNonInstalledApp")
    val supported = checkNotNull(require(LAUNCHER).method("getSupportedShortcuts"))
    check(Stream::class.java.isAssignableFrom(supported.returnType))
    val factoryField = require(POPUP + "SystemShortcut").slot("WIDGETS")
    val actions = Collections.synchronizedMap(WeakHashMap<Any, Boolean>())
    val sheets = Collections.synchronizedMap(WeakHashMap<View, Boolean>())
    val opening = ThreadLocal<Boolean>()
    val sheet = require(HOME + "widget.WidgetsBottomSheet")
    val populate = checkNotNull(sheet.method("populateAndShow", info))
    val bindCells = checkNotNull(sheet.method("onWidgetsBound"))
    val click = checkNotNull(require(POPUP + "SystemShortcut\$Widgets").method("onClick", View::class.java))
    val listener = sheet.field("mLayoutChangeListenerToShowTips")
    val task = sheet.field("mShowEducationTipTask")
    val close = sheet.method("close", java.lang.Boolean.TYPE)
    val adapter = WidgetCells(this, sheet)
    around(click) { call ->
        if (!actions.containsKey(call.thisObject)) return@around call.proceed()
        val old = opening.get()
        opening.set(true)
        try { call.proceed() } finally {
            if (old == null) opening.remove() else opening.set(old)
        }
    }
    around(populate) { call ->
        val view = call.thisObject as View
        if (opening.get() == true) {
            sheets[view] = true
            (listener?.get(view) as? View.OnLayoutChangeListener)?.let(view::removeOnLayoutChangeListener)
            (task?.get(view) as? Runnable)?.let(view::removeCallbacks)
        } else sheets.remove(view)
        call.proceed()
    }
    around(bindCells) { call ->
        val view = call.thisObject as View
        if (!sheets.containsKey(view)) return@around call.proceed()
        // Never run the obsolete child-view binder on an OplusWidgetCell.
        runCatching { adapter.bind(view) }.onFailure { error ->
            bind("widget layout") { throw error }
            view.post {
                if (view.isAttachedToWindow) bind("close widget layout") { close?.invoke(view, false) }
            }
        }
        null
    }
    // Reading statics may initialize launcher context. Wait for the first actual popup.
    val factory by lazy {
        runCatching {
            val widgets = checkNotNull(factoryField.get(null))
            val create = checkNotNull(widgets.javaClass.method("getShortcut", Context::class.java, info, View::class.java))
            around(create) { call ->
                if (call.thisObject !== widgets || !settings[IconOption.Widgets]) return@around call.proceed()
                val entry = call.getArg(1) ?: return@around null
                if (call.getArg(2) !is View || kind.getInt(entry) != 0 || disabled.invoke(entry) == true ||
                    archived?.invoke(entry) == true || waiting?.invoke(entry) == true ||
                    (model.isInstance(entry) && promise?.invoke(entry) == true)) return@around null
                // The OEM factory decides whether this profile/package has any widget providers.
                call.proceed()?.also { actions[it] = true }
            }
            deopt(widgets.javaClass.name, "getShortcut")
            widgets
        }.onFailure { error -> bind("widget factory") { throw error } }.getOrNull()
    }
    around(supported) { call ->
        val original = call.proceed()
        if (!settings[IconOption.Widgets] || original !is Stream<*>) return@around original
        val action = factory ?: return@around original
        val entries = original.use { it.toArray().toMutableList() }
        if (entries.none { it === action }) entries.add(action)
        entries.stream()
    }
    deopt(sheet.name, "populateAndShow", "onMeasure", "onWidgetsBound")
    deopt(click.declaringClass.name, "onClick")
    deopt(supported.declaringClass.name, "getSupportedShortcuts")
    menuCallers()
}
