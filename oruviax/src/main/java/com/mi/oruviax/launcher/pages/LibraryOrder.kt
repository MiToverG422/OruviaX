package com.mi.oruviax.launcher.pages

import android.content.Context
import com.mi.oruviax.launcher.icons.*
import com.mi.oruviax.launcher.layout.INT
import org.json.JSONArray

internal class LibraryOrder(context: Context) {
    private val prefs = context.getSharedPreferences("oruvia_library", Context.MODE_PRIVATE)
    private var saved = runCatching {
        val values = JSONArray(prefs.getString("order", "[]"))
        List(values.length()) { values.getString(it) }.distinct()
    }.getOrDefault(emptyList())
    private var dirty = false

    private fun key(item: Any?) = if (item.member("viewType") == 1)
        (item.member("enumType") as? String)?.takeIf { it.isNotBlank() } else null

    fun stage(items: List<*>) {
        val order = items.mapNotNull(::key)
        if (order.isEmpty() || order.size != order.distinct().size || order == saved) return
        saved = order
        dirty = true
    }

    fun flush() {
        if (!dirty) return
        prefs.edit().putString("order", JSONArray(saved).toString()).apply()
        dirty = false
    }

    @Suppress("UNCHECKED_CAST")
    fun restore(value: Any?): Boolean {
        if (saved.isEmpty()) return false
        val items = value as? ArrayList<Any> ?: return false
        val positions = ArrayList<Int>()
        val available = linkedMapOf<String, Any>()
        items.forEachIndexed { index, item ->
            val id = key(item) ?: return@forEachIndexed
            if (available.put(id, item) != null) return false
            positions.add(index)
        }
        val ordered = saved.mapNotNull(available::remove) + available.values
        if (ordered.isEmpty()) return false
        val fields = ordered.map { it.javaClass.slot("categoryFolderOrder") }
        if (fields.any { it.type != INT }) return false
        ordered.forEachIndexed { index, item ->
            items[positions[index]] = item
            fields[index].setInt(item, index + 1)
        }
        return true
    }
}

internal fun LibraryHost.installOrdering() {
    val helper = require(APPS + "OplusCategoryItemTouchHelperCallback")
    val recycler = helper.slot("mRecyclerView")
    val swap = require(APPS + "BaseAllAppsAdapter").entry("swapPosition", INT, INT)
    val write = require(APPS + "appcategory.AppCategoryType").entry("saveItemsOrder", ArrayList::class.java)
    val change = require(APPS + "OplusAlphabeticalAppsList").methodsNamed("notifyCategoryPageUpdate")
        .single { it.parameterCount == 2 }
    val dragging = ThreadLocal<LibraryPanel>()
    around(write) { call ->
        val panel = dragging.get() ?: return@around call.proceed()
        bind("save library order") { panel.order.stage(call.getArg(0) as List<*>) }
        null
    }
    check(installed(write))
    around(swap) { call ->
        val panel = listPanel(call.thisObject.member("mApps")) ?: return@around call.proceed()
        dragging.during(panel) { asDrawer { call.proceed() } }
    }
    bind("standalone category order") { api.deoptimize(swap) }
    around(change) { call ->
        val panel = listPanel(call.thisObject) ?: return@around call.proceed()
        val changed = runCatching { panel.order.restore(call.getArg(1)) }.getOrDefault(false)
        val result = call.proceed()
        if (changed) bind("category page fingerprint") { call.thisObject.query("syncCategoryPageFingerprintAfterFolderReorder") }
        result
    }
    helper.methodsNamed("onSelectedChanged", "onViewReleased").forEach { method ->
        around(method) { call ->
            val panel = fromView(recycler.get(call.thisObject)) ?: return@around call.proceed()
            val released = method.name == "onViewReleased"
            panel.reordering = !released && call.getArg(1) == 2
            try { asDrawer { call.proceed() } } finally {
                if (!panel.reordering) bind("commit library order") { panel.order.flush() }
            }
        }
    }
}
