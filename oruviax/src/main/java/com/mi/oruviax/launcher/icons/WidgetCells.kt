package com.mi.oruviax.launcher.icons

import android.content.ComponentName
import android.graphics.Bitmap
import android.os.UserHandle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TableLayout
import android.widget.TableRow
import java.util.function.Consumer

/** Adapter for the per-application shortcut only. The global widget tray stays untouched. */
internal class WidgetCells(private val host: IconHost, sheet: Class<*>) {
    private val cell = host.require(HOME + "widget.WidgetCell")
    private val key = host.require(HOME + "util.PackageUserKey")
    private val makeKey = key.getDeclaredConstructor(String::class.java, UserHandle::class.java).apply { isAccessible = true }
    private val source = sheet.slot("mOriginalItemInfo")
    private val activity = sheet.slot("mActivityContext")
    private val span = sheet.slot("mMaxHorizontalSpan")
    private val info = host.require(ITEM)
    private val component = checkNotNull(info.method("getTargetComponent"))
    private val user = info.slot("user")
    private val provider = checkNotNull(host.require(LAUNCHER).method("getPopupDataProvider"))
    private val lookup = checkNotNull(provider.returnType.method("getWidgetsForPackageUser", key))
    private val group = host.require(HOME + "widget.util.WidgetsTableUtils")
        .methodsNamed("groupWidgetItemsIntoTableWithReordering").first {
            it.parameterCount == 2 && Integer.TYPE in it.parameterTypes && List::class.java in it.parameterTypes
        }.apply { isAccessible = true }
    private val bind = cell.methodsNamed("applyFromCellItem").filter {
        it.parameterCount == 1 || (it.parameterCount == 2 && it.parameterTypes[1] == Consumer::class.java) ||
            (it.parameterCount == 4 && it.parameterTypes[1] == java.lang.Float.TYPE &&
                it.parameterTypes[2] == Consumer::class.java)
    }.minBy { it.parameterCount }.apply { isAccessible = true }
    private val preview = cell.method("applyPreview", Bitmap::class.java)
    private val animate = cell.method("setAnimatePreview", java.lang.Boolean.TYPE)
    private val setSource = cell.method("setSourceContainer", Integer.TYPE)
    private val clear = cell.method("clear")
    private val container by lazy {
        // 17.6.3 inlines this constant in the WidgetsBottomSheet row binder.
        host.type(HOME + "LauncherSettings\$Favorites")?.field("CONTAINER_BOTTOM_WIDGETS_TRAY")?.getInt(null) ?: -112
    }
    private fun resource(kind: String, vararg names: String): Int {
        for (owner in listOf("com.android.launcher.", HOME)) {
            val ids = host.type(owner + "R\$$kind") ?: continue
            ids.field(*names)?.getInt(null)?.let { return it }
        }
        error("Missing widget resource ${names.first()}")
    }
    private val tableId by lazy { resource("id", "widgets_table") }
    private val layout by lazy { resource("layout", "widget_cell_oplus", "widget_cell") }

    fun bind(sheet: View) {
        val original = checkNotNull(source.get(sheet))
        val target = component.invoke(original) as ComponentName
        val identity = makeKey.newInstance(target.packageName, user.get(original))
        val data = lookup.invoke(provider.invoke(activity.get(sheet)), identity) as List<*>
        val limit = span.getInt(sheet)
        val groups = if (group.parameterTypes[0] == Integer.TYPE) group.invoke(null, limit, data)
            else group.invoke(null, data, limit)
        val table = checkNotNull(sheet.findViewById<TableLayout>(tableId))
        val inflater = LayoutInflater.from(sheet.context)
        val rows = ArrayList<TableRow>()
        try {
            for (items in groups as List<*>) {
                val row = TableRow(sheet.context).apply { gravity = Gravity.TOP }
                rows.add(row)
                for (entry in items as List<*>) {
                    val tile = inflater.inflate(layout, row, false)
                    check(cell.isInstance(tile))
                    row.addView(tile)
                    tile.setOnClickListener(sheet as View.OnClickListener)
                    tile.setOnLongClickListener(sheet as View.OnLongClickListener)
                    animate?.invoke(tile, false)
                    setSource?.invoke(tile, container)
                    if (bind.parameterCount == 1) {
                        bind.invoke(tile, entry)
                    } else {
                        val render = checkNotNull(preview)
                        val consumer = Consumer<Bitmap?> { bitmap ->
                            host.bind("widget image") { render.invoke(tile, bitmap) }
                        }
                        if (bind.parameterCount == 2) bind.invoke(tile, entry, consumer)
                        else bind.invoke(tile, entry, 1f, consumer, null)
                    }
                }
            }
        } catch (failure: Throwable) {
            rows.forEach(::release)
            throw failure
        }
        release(table)
        table.removeAllViews()
        rows.forEach { table.addView(it) }
    }

    private fun release(view: View) {
        if (cell.isInstance(view)) host.bind("clear widget cell") { clear?.invoke(view) }
        else if (view is ViewGroup) for (i in 0 until view.childCount) release(view.getChildAt(i))
    }
}
