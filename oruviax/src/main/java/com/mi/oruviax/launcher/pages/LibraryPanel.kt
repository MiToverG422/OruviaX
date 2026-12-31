@file:Suppress("DEPRECATION")

package com.mi.oruviax.launcher.pages

import android.app.Activity
import android.graphics.Color
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import com.mi.oruviax.launcher.LAUNCHER_PACKAGE
import com.mi.oruviax.launcher.icons.*
import com.mi.oruviax.launcher.layout.*
import java.lang.reflect.Modifier

/** Own the extra native page for exactly one launcher instance and configuration. */
internal class LibraryPanel(
    val host: LibraryHost, val screen: Activity, private val manager: Any, val drawer: ViewGroup
) {
    private val viewRef = host.launcher.slot("mAppsView")
    private val controlRef = host.launcher.slot("mAllAppsController")
    private val original = checkNotNull(controlRef.get(screen))
    private val nativeStore = checkNotNull(drawer.query("getAppsStore"))
    private val setTabs = host.apps.entry("updateCategoryTabVisibility", BOOL, BOOL)
    private val switch = host.apps.entry("switchToTab", INT)
    private val handlers = host.states.slot("mStateHandlers")
    @Suppress("UNCHECKED_CAST")
    private val listeners = manager.member("mListeners") as MutableList<Any>
    private val own = mutableListOf<Any>()
    private val suspended = mutableListOf<Pair<Int, Any>>()
    private var originalVisibility = View.INVISIBLE
    private var color = 0
    private var divider = 0
    private var contrast = false
    private var syncing = false
    private var disposed = false
    var store: Any? = null
    var controller: Any? = null
        private set
    lateinit var apps: ViewGroup
        private set
    lateinit var layout: LibraryLayout
        private set
    fun liveLayout() = if (active && ::layout.isInitialized) layout else null
    var active = false
        private set
    var reordering = false
    val order = LibraryOrder(screen)
    val category get() = apps.query("getCategoryRecyclerView") as? ViewGroup
    val searching get() = apps.query("hasEnterSearchMode") == true

    fun contains(value: Any?) = ::apps.isInitialized && value is View && value.under(apps)

    private fun route(standalone: Boolean) {
        viewRef.set(screen, if (standalone) apps else drawer)
        controlRef.set(screen, if (standalone) controller ?: original else original)
    }

    private inline fun attached(action: () -> Unit) {
        try { route(true); action() } finally { route(false) }
    }

    fun prepare() {
        if (::apps.isInitialized) return
        val parent = drawer.parent as ViewGroup
        val id = drawer.resources.getIdentifier("all_apps", "layout", LAUNCHER_PACKAGE)
        check(id != 0 && viewRef.get(screen) === drawer && host.controller.isInstance(original))
        val setup = host.controller.methodsNamed("setupViews").single { it.parameterCount == 2 &&
            it.parameterTypes[1].isAssignableFrom(host.apps) }.apply { isAccessible = true }
        val constructor = host.controller.declaredConstructors.single {
            it.parameterTypes.singleOrNull()?.isInstance(screen) == true
        }.apply { isAccessible = true }
        val translate = host.controller.slot("mTranslateAppsView")
        val translateId = (translate.get(original) as View).id
        val scrim = original.member("mScrimView") as View
        val before = listeners.toList()
        val visibility = scrim.visibility
        syncing = true
        try {
            host.creating.during(this) {
                apps = screen.layoutInflater.inflate(id, parent, false) as ViewGroup
                check(host.apps.isInstance(apps))
                apps.id = View.generateViewId()
                apps.visibility = View.INVISIBLE
                apps.isSaveEnabled = false
                apps.isSaveFromParentEnabled = false
                store = checkNotNull(apps.query("getAppsStore"))
                check(store !== nativeStore)
                layout = LibraryLayout(this)
                controller = constructor.newInstance(screen)
                translate.set(controller, checkNotNull(apps.findViewById<View>(translateId)))
                setup.invoke(controller, scrim, apps)
                attached { parent.addView(apps, parent.indexOfChild(drawer) + 1) }
                host.apps.entry("setInsets", Rect::class.java).invoke(apps, Rect(drawer.member("mInsets") as Rect))
                showTab()
                check(category != null)
                layout.attach()
            }
        } finally {
            syncing = false
            scrim.visibility = visibility
            own.addAll(listeners.filter { added -> before.none { it === added } })
            listeners.removeAll(own.toSet())
        }
    }

    fun showTab() {
        setTabs.invoke(apps, true, false)
        switch.invoke(apps, 1)
    }

    private fun ownsDrawer(listener: Any): Boolean {
        if (listener === original || listener === drawer) return true
        return listener.javaClass.declaredFields.any { field ->
            !Modifier.isStatic(field.modifiers) && View::class.java.isAssignableFrom(field.type) &&
                runCatching { field.isAccessible = true; (field.get(listener) as? View)?.under(drawer) == true }.getOrDefault(false)
        }
    }

    fun activate() {
        if (active) return
        check(!disposed && drawer === viewRef.get(screen) && original === controlRef.get(screen))
        sync(nativeStore)
        originalVisibility = drawer.visibility
        val window = screen.window
        color = window.navigationBarColor
        divider = window.navigationBarDividerColor
        contrast = window.isNavigationBarContrastEnforced
        active = true
        route(true)
        for (i in listeners.indices.reversed()) {
            if (ownsDrawer(listeners[i])) suspended.add(i to listeners.removeAt(i))
        }
        own.forEach { item -> if (listeners.none { it === item }) listeners.add(item) }
        remap(handlers.get(manager))
        drawer.visibility = View.INVISIBLE
        window.navigationBarColor = Color.TRANSPARENT
        window.navigationBarDividerColor = Color.TRANSPARENT
        window.isNavigationBarContrastEnforced = false
        showTab()
        host.data.ensure(this)
        layout.refresh()
        host.bind("palette entry") {
            host.asDrawer { host.controller.method("initColorFilter", FLOAT)?.invoke(controller, 0f) }
        }
    }

    fun deactivate() {
        if (!active) return
        host.bind("close category overlays") { closeFolders(true) }
        active = false
        route(false)
        remap(handlers.get(manager))
        listeners.removeAll(own.toSet())
        for ((index, item) in suspended.asReversed()) {
            if (listeners.none { it === item }) listeners.add(index.coerceAtMost(listeners.size), item)
        }
        suspended.clear()
        apps.visibility = View.INVISIBLE
        apps.translationX = 0f
        apps.translationY = 0f
        drawer.visibility = originalVisibility
        reordering = false
        screen.window.apply {
            navigationBarColor = color
            navigationBarDividerColor = divider
            isNavigationBarContrastEnforced = contrast
        }
        order.flush()
    }

    @Suppress("UNCHECKED_CAST")
    fun remap(value: Any?) {
        val array = value as? Array<Any?> ?: return
        val custom = controller ?: return
        val source = if (active) original else custom
        for (index in array.indices) if (array[index] === source) array[index] = if (active) custom else original
    }

    @Synchronized
    fun sync(source: Any?) {
        val custom = store ?: return
        if (disposed || syncing || source == null || (source !== nativeStore && (source !== custom || !active))) return
        syncing = true
        try {
            val incoming = source === nativeStore
            host.data.copy(source, if (incoming) custom else nativeStore, incoming)
        } finally { syncing = false }
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        host.bind("restore drawer") { deactivate() }
        if (::layout.isInitialized) layout.detach()
        if (::apps.isInitialized) {
            host.bind("detach library") {
                val parent = apps.parent as? ViewGroup
                if (parent != null && viewRef.get(screen) === drawer) attached { parent.removeView(apps) }
                else parent?.removeView(apps)
            }
            val remove = screen.javaClass.methodsNamed("removeOnDeviceProfileChangeListener") +
                screen.javaClass.methods.filter { it.name == "removeOnDeviceProfileChangeListener" }
            for (target in listOfNotNull(apps, controller)) host.bind("release library listeners") {
                remove.firstOrNull { it.parameterTypes.singleOrNull()?.isInstance(target) == true }?.invoke(screen, target)
            }
        }
        listeners.removeAll(own.toSet())
        store = null
    }
}

internal fun View.under(root: View): Boolean {
    var v: View? = this
    while (v != null) {
        if (v === root) return true
        v = v.parent as? View
    }
    return false
}
