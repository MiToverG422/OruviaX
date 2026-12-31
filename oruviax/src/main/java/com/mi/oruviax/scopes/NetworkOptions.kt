package com.mi.oruviax.scopes

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import com.mi.oruviax.launcher.icons.*
import org.luckypray.dexkit.result.MethodData
import java.lang.reflect.Modifier

private const val TRAFFIC = "com.oplus.trafficmonitor."
private const val MODE = TRAFFIC + "CustomTrafficSetting"
private const val USAGE = TRAFFIC + "view.datausagelist.appdatausage.OplusAppDataUsage"
private const val RECEIVER = TRAFFIC + "backgrounddata.RoamingStatusReceiver"
private const val ROAM = TRAFFIC + "customize_roaming_reduction"
private const val LIMIT = TRAFFIC + "customize_traffic_limit"
private const val CTX = "android.content.Context"
private const val STRING = "java.lang.String"
private val hiddenLists = setOf("oplus.simsettings.restrict_hide", TRAFFIC + "disable_close_restrict_background")
private val specialApps = setOf("com.nearme.deamon", "com.redteamobile.roaming.deamon")

internal fun editableUid(uid: Int) = uid >= 0 && uid % 100_000 in 10_000..19_999
internal fun backgroundSelection(stored: Int?, blocked: Boolean) =
    stored?.takeIf { it in 0..2 } ?: if (blocked) 1 else 0

private fun Context.manages(uid: Int): Boolean {
    if (!editableUid(uid)) return false
    return runCatching {
        packageManager.getPackagesForUid(uid)?.any { pkg ->
            packageManager.checkPermission("android.permission.INTERNET", pkg) == PackageManager.PERMISSION_GRANTED
        } == true
    }.getOrDefault(false)
}

private fun AppHost.networkRule(data: MethodData, key: Option, change: (Call) -> Any?) {
    guarded(reflect(data), key, change)
    callers(data, 2)
}

internal fun AppHost.networkOptions() {
    group("network Google controls", Option.GoogleAccess) {
        val data = symbols.find("IgnoreGmsUserSet").single {
            it.returnTypeName == "boolean" && (it.paramCount == 0 || it.paramTypeNames == listOf(CTX, STRING))
        }
        val named = data.paramCount == 2
        networkRule(data, Option.GoogleAccess) { call ->
            val pkg = if (named) call.getArg(1) as? String else null
            if (!named || pkg == "com.android.vending" || pkg?.startsWith("com.google.") == true) false
            else call.proceed()
        }
    }
    group("network updater controls", Option.UpdateAccess) {
        val byPackage = lookup("boolean", listOf(CTX, "android.content.pm.PackageInfo"),
            "isKeepWifiAppByPackageInfo: context or packageInfo is null")
        val byUid = lookup("boolean", listOf(CTX, "int"), "isKeepWifiAppByUid: context is null or invalid uid=")
        val byName = symbols.dex.findMethod {
            matcher {
                declaredClass = byPackage.className
                returnType = "boolean"
                paramTypes(STRING)
                addInvoke { declaredClass = "java.util.List"; name = "contains" }
            }
        }.single()
        networkRule(byName, Option.UpdateAccess) { if (it.getArg(0) == Hosts.Updater) false else it.proceed() }
        networkRule(byPackage, Option.UpdateAccess) {
            if ((it.getArg(1) as? PackageInfo)?.packageName == Hosts.Updater) false else it.proceed()
        }
        networkRule(byUid, Option.UpdateAccess) { call ->
            val user = call.getArg(0) as? Context
            val packages = runCatching { user?.packageManager?.getPackagesForUid(call.getArg(1) as Int) }.getOrNull()
            if (packages?.contains(Hosts.Updater) == true) false else call.proceed()
        }
    }
    group("network preinstalled apps", Option.Preinstalled) {
        val filter = symbols.find("android.permission.INTERNET").single {
            it.returnTypeName == "boolean" && it.paramTypeNames == listOf(CTX, STRING) &&
                (it.className == TRAFFIC + "model.NetworkControlDataModel" ||
                    it.className.startsWith(TRAFFIC + "model.") && "NetworkControlLoader" in it.usingStrings)
        }
        networkRule(filter, Option.Preinstalled) { call ->
            val context = call.getArg(0) as? Context
            val name = call.getArg(1) as? String
            val show = context != null && name != null && name in specialApps && runCatching {
                context.manages(context.packageManager.getApplicationInfo(name, 0).uid)
            }.getOrDefault(false)
            if (show) true else call.proceed()
        }
        type("com.android.settings.datausage.DataUsageUtils")?.declares("isDataApp", BOOL, Context::class.java, INT)?.let { method ->
            guarded(method, Option.Preinstalled) { call ->
                if ((call.getArg(0) as? Context)?.manages(call.getArg(1) as Int) == true) true else call.proceed()
            }
            callers(symbols.data(method))
        }
        // This extra check exists only on the old loader.
        symbols.find("com.oplus.games").singleOrNull { it.className == filter.className &&
            it.paramCount == 0 && it.returnTypeName == "int" }?.let { networkRule(it, Option.Preinstalled) { -1 } }
    }
    group("cloud network fetch", Option.NoCloudRules) {
        networkRule(lookup("void", listOf(CTX), "/api/client/app-disabled/v1/query-all"), Option.NoCloudRules) { null }
    }
    group("cloud network import", Option.NoCloudRules) {
        networkRule(lookup("void", listOf(CTX, STRING), "setAppNetworkStateList"), Option.NoCloudRules) { null }
    }
    group("network hidden controls", Option.VisibleRules) {
        val direct = hiddenLists.mapNotNull { key ->
            symbols.find(key).singleOrNull { it.paramCount == 0 && it.returnTypeName == "java.util.List" }
        }.distinctBy { it.descriptor }
        direct.forEach { networkRule(it, Option.VisibleRules) { arrayListOf<String>() } }
        if (direct.size != hiddenLists.size) {
            val reader = lookup("java.util.ArrayList", listOf(STRING), "getStringListForFeature error:")
            networkRule(reader, Option.VisibleRules) { call ->
                if ((call.getArg(0) as? String) in hiddenLists) arrayListOf<String>() else call.proceed()
            }
        }
    }
    group("network default data limit", Option.DataLimit) {
        val sources = symbols.find(LIMIT)
        val old = sources.singleOrNull { it.returnTypeName == "boolean" && it.paramCount == 0 }
        if (old != null) networkRule(old, Option.DataLimit) { false }
        else {
            val reader = sources.single { it.returnTypeName == "long" && it.paramTypeNames == listOf(CTX, "int") }
            val query = reader.invokes.single { it.isTrafficFlag() }
            installFlagQuery(query)
            deoptimize(reflect(reader))
        }
    }
    group("network roaming choice", Option.Roaming) { roamingChoice() }
}

private fun MethodData.isTrafficFlag() = returnTypeName == "boolean" &&
    paramTypeNames == listOf("android.content.ContentResolver",
        "com.oplus.coreapp.appfeature.AppFeatureProviderUtils\$FeatureID", STRING)

// 17.7.1 shares a single flag reader between the quota and the roaming receiver.
// Register the combined handler once, in either switch order.
private enum class Visit { Page, Choice, Roaming }
private val trafficVisit = ThreadLocal<Visit>()

private fun AppHost.installFlagQuery(query: MethodData) {
    val method = reflect(query)
    around(method) { call ->
        when {
            call.getArg(2) == LIMIT && enabled(Option.DataLimit) -> false
            call.getArg(2) == ROAM && enabled(Option.Roaming) && trafficVisit.get() == Visit.Roaming -> true
            else -> call.proceed()
        }
    }
    check(installed(method))
}

private fun modeFor(context: Context, uid: Int): Int {
    val saved = runCatching {
        context.getSharedPreferences("background_data", Context.MODE_PRIVATE).getInt(uid.toString(), -1)
    }.getOrNull()
    if (saved != null && saved in 0..2) return saved
    val policy = runCatching {
        val service = checkNotNull(context.getSystemService("netpolicy"))
        service.javaClass.getMethod("getUidPolicy", INT).invoke(service, uid) as Int
    }.getOrDefault(0)
    return backgroundSelection(saved, policy and 1 != 0)
}

private fun AppHost.roamingChoice() {
    val feature = Option.Roaming
    val gate = lookup("boolean", emptyList(), ROAM)
    val write = lookup("void", listOf(CTX, "int", "int"), "setBackgroundDataType uid: ")
    val create = gate.callers.singleOrNull { it.className == USAGE && it.name == "onCreate" }
    if (create == null || gate.className != MODE) {
        val region = gate.callers.single { it.paramCount == 0 && it.returnTypeName == "boolean" }
        val reveal = region.callers.single { it.className == MODE && it.paramCount == 0 && it.returnTypeName == "boolean" }
        val read = symbols.find("background_data").single { it.className == write.className &&
            it.paramTypeNames == listOf(CTX, "int") && it.returnTypeName == "int" }
        val wrappers = require(MODE).declaredMethods.filterNot { it.isBridge }
        val getter = wrappers.single { it.returnType == INT &&
            it.parameterTypes.contentEquals(arrayOf(Context::class.java, INT)) }
        val setter = wrappers.single { it.returnType == UNIT &&
            it.parameterTypes.contentEquals(arrayOf(Context::class.java, INT, INT)) }
        val save = reflect(write)
        val owner = if (Modifier.isStatic(save.modifiers)) null else save.declaringClass.getDeclaredField("INSTANCE")
            .apply { isAccessible = true }.get(null)
        fun readMode(call: Call) = modeFor(call.getArg(0) as Context, call.getArg(1) as Int)
        networkRule(read, feature, ::readMode)
        guarded(getter, feature, ::readMode)
        guarded(setter, feature) { call -> save.invoke(owner, call.getArg(0), call.getArg(1), call.getArg(2)) }
        networkRule(region, feature) { true }
        networkRule(reveal, feature) { true }
        return
    }
    val choose = write.callers.single { it.className == USAGE &&
        it.paramTypeNames == listOf(USAGE, "android.content.DialogInterface", "int") }
    val receiver = symbols.find(ROAM, "oplus.intent.acton.RoamingState").single {
        it.className == RECEIVER && it.name == "onReceive"
    }
    fun MethodData.invokesMethod(target: MethodData) = invokes.any { it.descriptor == target.descriptor }
    val flags = gate.invokes.filter { it.paramCount == 0 && it.returnTypeName == "boolean" }
    val brand = reflect(flags.single { create.invokesMethod(it) && choose.invokesMethod(it) })
    val region = reflect(flags.single { receiver.invokesMethod(it) && reflect(it) != brand })
    val query = gate.invokes.single { it.isTrafficFlag() && receiver.invokesMethod(it) }
    check(Modifier.isStatic(brand.modifiers))
    val page = reflect(create)
    val reconcile = readRoamingSummary(page.declaringClass)
    installFlagQuery(query)
    guarded(brand, feature) { call ->
        if (trafficVisit.get() == Visit.Page || trafficVisit.get() == Visit.Choice) true else call.proceed()
    }
    guarded(region, feature) { if (trafficVisit.get() == Visit.Roaming) true else it.proceed() }
    guarded(reflect(receiver), feature) { call ->
        if ((call.getArg(1) as? Intent)?.action == "oplus.intent.acton.RoamingState")
            trafficVisit.during(Visit.Roaming) { call.proceed() } else call.proceed()
    }
    guarded(reflect(choose), feature) { call -> trafficVisit.during(Visit.Choice) { call.proceed() } }
    guarded(page, feature) { call ->
        val result = trafficVisit.during(Visit.Page) { call.proceed() }
        // No writes. The native default is 2 even for an already restricted UID.
        call.thisObject?.let { instance -> bind("background summary") { reconcile(instance) } }
        result
    }
    deoptimize(page)
    deoptimize(reflect(choose))
    deoptimize(reflect(receiver))
    networkRule(gate, feature) { call ->
        if (trafficVisit.get() == Visit.Page && brand.invoke(null) != true) call.proceed() else true
    }
}

private fun readRoamingSummary(page: Class<*>): (Any) -> Unit {
    val index = page.slot("u")
    val labels = page.slot("t")
    val preference = page.slot("s")
    check(index.type == INT && labels.type == Array<String>::class.java)
    val update = checkNotNull(page.declares("z", UNIT))
    val summary = preference.type.getMethod("setSummary", CharSequence::class.java)
    val app = page.slot("mAppItem")
    val uid = app.type.slot("a")
    val context = checkNotNull(page.method("getMContext"))
    return restore@{ owner ->
        val row = preference.get(owner) ?: return@restore
        val entries = labels.get(owner) as? Array<*> ?: return@restore
        val appEntry = app.get(owner) ?: return@restore
        val mode = modeFor(context.invoke(owner) as Context, uid.getInt(appEntry))
        val label = entries.getOrNull(mode) as? String ?: return@restore
        if (index.getInt(owner) != mode) {
            index.setInt(owner, mode)
            summary.invoke(row, label)
            update.invoke(owner)
        }
    }
}
