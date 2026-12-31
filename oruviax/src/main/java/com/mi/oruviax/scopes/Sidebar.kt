package com.mi.oruviax.scopes

import android.content.pm.LauncherActivityInfo
import com.mi.oruviax.launcher.icons.*
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicReference

internal fun AppHost.sidebar() {
    if (enabled(Option.AddApps)) bindFeature("sidebar list", Option.AddApps) { appList() }
    if (enabled(Option.ShowBar)) bindFeature("sidebar display", Option.ShowBar) {
        val owner = require("com.coloros.edgepanel.helpers.AppSwitchHelper")
        val methods = listOf("needExit", "needMinimize").map { checkNotNull(owner.declares(it, BOOL)) }
        check(methods.none { Modifier.isStatic(it.modifiers) })
        for (method in methods) around(method) { call ->
            if (enabled(Option.ShowBar)) false else call.proceed()
        }
        deoptCallers(methods)
    }
}

private fun AppHost.appList() {
    val owner = require("com.oplus.smartsidebar.panelview.edgepanel.data.entrybeans.proxies.LauncherAppProxy")
    val info = LauncherActivityInfo::class.java
    val candidate = owner.declares("isActivityAvailable", BOOL, info)
        ?: owner.declaredMethods.single { method ->
            method.returnType == BOOL && method.parameterTypes.singleOrNull() == info &&
                symbols.data(method).invokes.any { it.className == info.name && it.name == "getLabel" }
        }
    val load = owner.declares("loadAllAppIfNeed", UNIT)
        ?: symbols.find("has loaded all app,size:").single {
            it.className == owner.name && it.paramCount == 0 && it.returnTypeName == "void"
        }.getMethodInstance(loader)
    val hidden = owner.declares("isHiddenFromLauncherIconList", BOOL, TEXT)?.takeIf { Modifier.isStatic(it.modifiers) }
    val loaded = owner.field("hasLoadedAllApp") ?: symbols.data(load).usingFields.map { it.field }
        .distinctBy { it.descriptor }.single {
            it.className == owner.name && it.typeName == "boolean" && Modifier.isStatic(it.modifiers) &&
                !Modifier.isFinal(it.modifiers)
        }.getFieldInstance(loader).apply { isAccessible = true }
    check(loaded.type == BOOL && Modifier.isStatic(loaded.modifiers) && !Modifier.isFinal(loaded.modifiers))
    val last = AtomicReference<Boolean?>()
    around(load) { call ->
        val allow = enabled(Option.AddApps)
        if (last.getAndSet(allow) != allow) loaded.setBoolean(null, false)
        call.proceed()
    }
    around(candidate) { call ->
        val native = call.proceed()
        val app = call.getArg(0) as? LauncherActivityInfo
        if (native != false || !enabled(Option.AddApps) || app == null) return@around native
        // The system still owns profile visibility and decides what may be launched.
        runCatching { app.applicationInfo.enabled && app.activityInfo.enabled &&
            app.activityInfo.exported && !app.label.isNullOrBlank() }.getOrDefault(false)
    }
    if (hidden != null) around(hidden) { call ->
        if (enabled(Option.AddApps)) false else call.proceed()
    }
    deoptCallers(listOfNotNull(load, candidate, hidden))
}

private fun AppHost.deoptCallers(methods: List<java.lang.reflect.Method>) {
    val callers = methods.flatMap { symbols.data(it).callers }.filter { it.isMethod }.distinctBy { it.descriptor }
    for (method in (callers + callers.flatMap { it.callers }).distinctBy { it.descriptor }) {
        if (method.isMethod) bind("sidebar caller") { deoptimize(method.getMethodInstance(loader)) }
    }
}
