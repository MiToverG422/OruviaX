package com.mi.oruviax.scopes

import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.concurrent.CopyOnWriteArrayList

private const val BOOKMARK = "business.mainpanel.bookmarks.data.CustomServiceBean"

internal fun AppHost.gameSidebar() {
    if (!enabled(Option.GameSidebar)) return
    val provider = type("business.gamedock.sort.AppDataProviderCommon")
    if (provider != null) {
        group("game sidebar legacy capacity", Option.GameSidebar) {
            constant(checkNotNull(provider.declares("j", INT)), Option.GameSidebar, Int.MAX_VALUE)
            type("p2.a")?.declares("a", INT)?.let { constant(it, Option.GameSidebar, Int.MAX_VALUE) }
        }
        group("game sidebar legacy apps", Option.GameSidebar) {
            legacyLimit("business.module.customdefine.apps.DesignatedAppsHelper", "v", BOOL, 20)
        }
        val adapter = "business.mainpanel.bookmarks.adapter.DesignatedBookMarksHelper"
        if (type(adapter) != null) group("game sidebar legacy bookmarks", Option.GameSidebar) {
            legacyLimit(adapter, "i", require(BOOKMARK), 8)
        }
        return
    }
    group("game sidebar apps", Option.GameSidebar) {
        val add = symbols.find("addApp size: ").single {
            it.returnTypeName == "boolean" && it.paramCount == 2 &&
                it.paramTypeNames[0].startsWith("business.gamedock.tiles.") && it.paramTypeNames[1] == "boolean"
        }
        val limit = add.invokes.distinctBy { it.descriptor }.single {
            it.className == add.className && it.returnTypeName == "boolean" && it.paramTypeNames == listOf("boolean")
        }
        constant(reflect(limit), Option.GameSidebar, false)
        callers(limit)
    }
    group("game sidebar bookmarks", Option.GameSidebar) {
        val add = lookup("boolean", listOf(BOOKMARK), "addApp size: ")
        val adapter = reflect(add.invokes.distinctBy { it.descriptor }.single {
            it.className == add.className && it.paramCount == 0 && it.returnTypeName != "boolean"
        })
        val listClass = CopyOnWriteArrayList::class.java
        val items = add.usingFields.map { it.field }.distinctBy { it.descriptor }
            .single { it.typeName == listClass.name }.getFieldInstance(loader).apply { isAccessible = true }
        check(items.declaringClass.isAssignableFrom(adapter.returnType))
        val reading = ThreadLocal<BookmarkRead>()
        // The host logs the count, checks its eight-slot limit, then uses real positions.
        // Never alter adapter data or the counts used to notify RecyclerView.
        val size = listClass.getDeclaredMethod("size")
        around(size) { call ->
            val actual = call.proceed() as Int
            reading.get()?.size(call.thisObject, actual) ?: actual
        }
        check(installed(size))
        val insert = reflect(add)
        guarded(insert, Option.GameSidebar) { call ->
            val list = runCatching { items.get(adapter.invoke(call.thisObject)) }.getOrNull()
            if (list == null) call.proceed() else reading.during(BookmarkRead(list)) { call.proceed() }
        }
        deoptimize(insert)
        callers(add)
    }
}

internal class BookmarkRead(private val list: Any) {
    private var reads = 0
    fun size(receiver: Any?, actual: Int): Int =
        if (receiver === list && ++reads == 2) actual.coerceAtMost(7) else actual
}

// 10.x initializes these fields from the provider during <clinit>. Wait until a real
// instance is entering its capacity check, then restore the stock limit on disable.
private fun AppHost.legacyLimit(ownerName: String, method: String, argument: Class<*>, stock: Int) {
    val owner = require(ownerName)
    val guard = owner.getDeclaredMethod(method, argument)
    val candidates = owner.declaredFields.filter { Modifier.isStatic(it.modifiers) && it.type == INT }
    var limit: Field? = null
    around(guard) { call ->
        bind("legacy sidebar limit $ownerName") {
            synchronized(candidates) {
                val current = limit ?: candidates.single {
                    it.isAccessible = true
                    it.getInt(null) in listOf(stock, Int.MAX_VALUE)
                }.also { limit = it }
                val max = if (enabled(Option.GameSidebar)) Int.MAX_VALUE else stock
                if (current.getInt(null) != max) current.setInt(null, max)
            }
        }
        call.proceed()
    }
    check(installed(guard))
    owner.declaredMethods.forEach(::deoptimize)
}
