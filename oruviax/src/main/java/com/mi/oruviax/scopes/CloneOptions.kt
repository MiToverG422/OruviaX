package com.mi.oruviax.scopes

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.SystemClock
import com.mi.oruviax.launcher.icons.*
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

private const val CLONE_SERVICE = "com.android.server.am.OplusMultiApp"
private const val CLONE_APP = "com.oplus.multiapp."

private val excluded = setOf("android", Hosts.Clones, Hosts.Ui, "com.android.settings", "com.android.launcher",
    "com.mi.oruviax", "com.mi.onextbox", "com.android.packageinstaller", "com.google.android.packageinstaller",
    "com.android.permissioncontroller", "com.google.android.permissioncontroller")

internal fun cloneCandidate(name: String, uid: Int, enabled: Boolean) =
    enabled && uid >= 0 && uid % 100_000 in 10_000..19_999 && name.isNotBlank() && name !in excluded

internal fun cloneList(stock: List<*>, extra: Set<String>): List<*> {
    if (extra.isEmpty() || stock.any { it !is String }) return stock
    val result = LinkedHashSet<Any?>(stock)
    return if (result.addAll(extra)) ArrayList(result) else stock
}

// Query only launchable owner applications. A recursive or concurrent
// package-manager callback gets the last complete snapshot, never a partial list.
private class CloneCatalog(private val host: AppHost, private val system: Boolean) {
    private val busy = AtomicBoolean()
    @Volatile private var next = 0L
    @Volatile private var apps: Set<String> = emptySet()

    fun current(): Set<String> {
        if (!host.enabled(Option.CloneApps)) return emptySet()
        val now = SystemClock.elapsedRealtime()
        if (now < next || !busy.compareAndSet(false, true)) return apps
        val token = if (system) Binder.clearCallingIdentity() else null
        try {
            val thread = host.require("android.app.ActivityThread")
            val context = if (system) {
                thread.getMethod("getSystemContext").invoke(thread.getMethod("currentActivityThread").invoke(null))
            } else thread.getMethod("currentApplication").invoke(null)
            val pm = (context as? Context)?.packageManager ?: return apps
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val candidates = pm.queryIntentActivities(intent,
                PackageManager.MATCH_DIRECT_BOOT_AWARE or PackageManager.MATCH_DIRECT_BOOT_UNAWARE)
            apps = candidates.mapNotNullTo(linkedSetOf()) { record ->
                val app = record.activityInfo?.applicationInfo ?: return@mapNotNullTo null
                app.packageName.takeIf { cloneCandidate(it, app.uid, app.enabled) }
            }
            next = now + 30_000
        } catch (_: Exception) {
            next = now + 3_000
        } finally {
            if (token != null) Binder.restoreCallingIdentity(token)
            busy.set(false)
        }
        return apps
    }
}

private fun AppHost.extendApps(target: Method, catalog: CloneCatalog) {
    check(target.returnType == List::class.java || target.returnType == ArrayList::class.java)
    guarded(target, Option.CloneApps) { call ->
        val result = call.proceed()
        if (result is List<*>) cloneList(result, catalog.current()) else result
    }
}

private fun AppHost.extendTotal(target: Method, catalog: CloneCatalog) {
    check(target.returnType == INT)
    guarded(target, Option.CloneApps) { call ->
        val native = call.proceed() as Int
        if (native <= 0) native else maxOf(native, catalog.current().size)
    }
}

internal fun AppHost.cloneApp() {
    val catalog = CloneCatalog(this, false)
    group("clone selection", Option.CloneApps) {
        val reader = type(CLONE_APP + "platform.MultiAppAPI")?.method("getAllowedMultiApp")
        if (reader != null) {
            extendApps(reader, catalog)
            val data = type(CLONE_APP + "data.MultiAppDataManager")
            data?.method("getAllowedAppList")?.let { extendApps(it, catalog) }
            data?.method("getBlackApps")?.takeIf { it.returnType == List::class.java ||
                it.returnType == ArrayList::class.java }?.let { method ->
                guarded(method, Option.CloneApps) { call ->
                    val previous = call.proceed()
                    if (previous !is List<*>) return@guarded previous
                    val apps = catalog.current()
                    previous.filterNotTo(arrayListOf()) { it is String && it in apps }
                }
            }
        } else {
            // The settings provider has a different ArrayList reader. It must
            // not be patched along with the facade used by the view model.
            val data = symbols.find("getAllowedMultiApp=", "API").single { method ->
                method.paramCount == 0 && method.returnTypeName == "java.util.List" &&
                    method.invokes.any { it.className == CLONE_APP + "OplusMultiAppManager" && it.name == "getMultiAppList" }
            }
            extendApps(reflect(data), catalog)
            callers(data)
        }
    }
    group("clone quota", Option.CloneApps) {
        val legacy = type(CLONE_APP + "utils.CustomHelper")
        if (legacy?.declares("isAppLimited", BOOL) != null) {
            constant(checkNotNull(legacy.declares("isAppLimited", BOOL)), Option.CloneApps, false)
            legacy.declares("getMaxCreateNum", INT)?.let { extendTotal(it, catalog) }
        } else {
            val limited = lookup("boolean", emptyList(), "oplus.software.multiapp_max_open_number_limited")
            val total = symbols.dex.findMethod {
                matcher {
                    declaredClass = limited.className
                    returnType = "int"
                    paramCount = 0
                    addInvoke { declaredClass = CLONE_APP + "OplusMultiAppManager"; name = "getMaxCreateNum" }
                }
            }.single().let(::reflect)
            extendTotal(total, catalog)
            constant(reflect(limited), Option.CloneApps, false)
            callers(limited)
            callers(symbols.data(total))
        }
    }
}

internal fun AppHost.cloneFramework() {
    val catalog = CloneCatalog(this, true)
    group("framework clone slots", Option.CloneSlots) {
        val count = exact(CLONE_SERVICE + "ConfigManager", "getMaxCloneUserNum", INT)
        guarded(count, Option.CloneSlots) { call ->
            val value = call.proceed() as Int
            if (value in 1..9) 10 else value
        }
        deopt(CLONE_SERVICE + "ManagerService", "getCanInstallUserId", "getNextAvailableCloneUserId",
            "getMaxCloneUserNum", "isValidMultiAppUserId")
    }
    group("framework clone list", Option.CloneApps) {
        val config = require(CLONE_SERVICE + "ConfigManager")
        val service = require(CLONE_SERVICE + "ManagerService")
        val list = checkNotNull(config.method("getAllowedList"))
        val limit = checkNotNull(service.declares("hasMaxCreatedNumLimitedFeature", BOOL))
        val total = checkNotNull(config.declares("getMaxCreatedNum", INT))
        val eligible = config.methodsNamed("isAllowed").filter { method ->
            val args = method.parameterTypes
            method.returnType == BOOL && !Modifier.isStatic(method.modifiers) && args.firstOrNull() == TEXT &&
                (args.size == 1 || (args.size == 3 && args[1].simpleName == "InstalledPackageSource" &&
                    args[2].name == "android.util.ArrayMap"))
        }
        check(eligible.isNotEmpty())
        extendApps(list, catalog)
        for (method in eligible) guarded(method, Option.CloneApps) { call ->
            if ((call.getArg(0) as? String) in catalog.current()) true else call.proceed()
        }
        extendTotal(total, catalog)
        constant(limit, Option.CloneApps, false)
        deopt(service.name, "getMultiAppList", "getMaxCreatedNum", "installExistingPackageAsUser")
        deopt(config.name, "initCreatedMultiAppForUser", "setAccessMode")
    }
    group("clone list cache", Option.CloneApps, Option.CloneSlots) {
        val data = type("com.android.server.pm.OplusMultiAppDataManager") ?: return@group
        val refresh = checkNotNull(data.declares("initMultiAppInfoList", UNIT))
        val read = checkNotNull(data.declares("getMultiAppInfos", List::class.java, INT))
        data.declares("getBlackAppSnapshot", Set::class.java)?.let { black ->
            guarded(black, Option.CloneApps) { call ->
                val original = call.proceed()
                if (original !is Set<*>) return@guarded original
                val candidates = catalog.current()
                original.filterNotTo(linkedSetOf()) { it is String && it in candidates }
            }
        }
        val updating = AtomicBoolean()
        var last: Set<String>? = null
        around(read) { call ->
            if (updating.compareAndSet(false, true)) {
                try {
                    val current = catalog.current()
                    if (current != last) {
                        val token = Binder.clearCallingIdentity()
                        try {
                            refresh.invoke(call.thisObject)
                            last = current
                        } finally { Binder.restoreCallingIdentity(token) }
                    }
                } catch (_: ReflectiveOperationException) {
                    // Keep the native cache. The next call can retry after service initialization.
                } finally { updating.set(false) }
            }
            call.proceed()
        }
        deopt(data.name, "initMultiAppList", "addMultiInfoToListWithoutSortLocked", "getFilteredCreatedMultiAppInfos")
        deopt(data.name + "\$Dependencies", "getMaxCreatedNum", "hasMaxCreatedNumLimitedFeature")
    }
}
