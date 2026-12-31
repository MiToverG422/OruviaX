package com.mi.oruviax.launcher.recents

import android.content.SharedPreferences
import android.util.Log
import com.mi.oruviax.diagnostics.DiagnosticData
import com.mi.oruviax.diagnostics.FeatureProbe
import com.mi.oruviax.launcher.LAUNCHER_GROUP
import com.mi.oruviax.launcher.tryLauncherAction
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method

/** Read once on package ready. The hook closures retain this listener, even with weak preferences. */
private class RecentSnapshot(prefs: SharedPreferences) :
    SharedPreferences.OnSharedPreferenceChangeListener, () -> RecentSettings {
    @Volatile private var current = RecentSettings.read(prefs.all)

    init {
        // Read-only bridges without notifications can still load settings at process start.
        tryLauncherAction("observe recents preferences") { prefs.registerOnSharedPreferenceChangeListener(this) }
        onSharedPreferenceChanged(prefs, null)
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences, key: String?) {
        current = runCatching { RecentSettings.read(sharedPreferences.all) }.getOrElse { RecentSettings() }
    }

    override fun invoke() = current
}

internal fun installRecents(api: XposedInterface, loader: ClassLoader) {
    val settings = runCatching { RecentSnapshot(api.getRemotePreferences(LAUNCHER_GROUP)) }
        .getOrElse { Log.w("OruviaX-Recents", "Preferences unavailable", it); return }
    fun bind(name: String, install: () -> Unit) {
        runCatching(install).onFailure { Log.w("OruviaX-Recents", "Skipping " + name, it) }
    }
    bind("task presentation") { installRecentTasks(api, loader, settings) }
    bind("clear panel") { installRecentPanel(api, loader, settings) }
    if (settings().simplify) bind("gesture panel") {
        FeatureProbe.record("launcher_simplify_swipe_top") { installSwipePanel(api, loader, settings) }
    }
    if (settings().radiusEnabled) bind("task radius") {
        FeatureProbe.record("recent_task_radius_enabled") { installTaskRadius(api, loader, settings) }
    }
}

internal fun recentHook(api: XposedInterface, method: Method, action: (XposedInterface.Chain) -> Any?) =
    api.hook(method).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
        .intercept { chain -> if (DiagnosticData.paused) chain.proceed() else action(chain) }
        .also { DiagnosticData.installed(method) }
