package com.mi.oruviax.launcher.layout

import android.app.Activity
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.mi.oruviax.diagnostics.FeatureProbe
import com.mi.oruviax.launcher.LAUNCHER_GROUP
import com.mi.oruviax.launcher.icons.LAUNCHER
import com.mi.oruviax.launcher.icons.LauncherHost
import com.mi.oruviax.launcher.icons.methodsNamed
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference

internal val INT = Integer.TYPE
internal val BOOL = java.lang.Boolean.TYPE
internal val FLOAT = java.lang.Float.TYPE
internal const val LAUNCH = "com.android.launcher."
internal const val GOOGLE = "com.google.android.googlequicksearchbox"

internal fun installLayoutOptions(api: XposedInterface, loader: ClassLoader, apk: String) {
    runCatching { LayoutHost(api, loader, apk).apply { try { install() } finally { symbols.close() } } }
        .onFailure { Log.w("OruviaX-Layout", "Launcher layout unavailable", it) }
}

internal class LayoutHost(api: XposedInterface, loader: ClassLoader, apk: String) : LauncherHost(api, loader),
    SharedPreferences.OnSharedPreferenceChangeListener {
    val symbols = LayoutSymbols(loader, apk)
    private val prefs = api.getRemotePreferences(LAUNCHER_GROUP)
    val main = Handler(Looper.getMainLooper())
    private var screen = WeakReference<Activity>(null)
    val activity get() = screen.get()?.takeUnless { it.isDestroyed || it.isFinishing }
    @Volatile var settings = LayoutSettings.read(prefs.all)
        private set
    val initial = settings
    private val refreshers = mutableListOf<(Activity) -> Unit>()
    private val migration = GridMigration(this)
    private val reload = Runnable {
        bind("reload desktop settings") {
            val values = prefs.all
            val before = settings
            settings = LayoutSettings.read(values)
            migration.offer(GridRequest.read(values[APPLY_KEY], settings.grid))
            if (before != settings) activity?.let(::refresh)
        }
    }
    fun onRefresh(block: (Activity) -> Unit) { refreshers += block }
    fun stillRequested(request: GridRequest): Boolean {
        val snapshot = prefs.all
        return request.current(System.currentTimeMillis()) &&
            GridRequest.read(snapshot[APPLY_KEY], DesktopGrid.decode(snapshot[GRID_KEY])) == request
    }
    private fun refresh(host: Activity) {
        for (action in refreshers) bind("refresh layout") { action(host) }
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences, key: String?) {
        if (key == null || key.startsWith("launcher_")) {
            main.removeCallbacks(reload)
            main.postDelayed(reload, 60)
        }
    }

    fun install() {
        val launcher = require(LAUNCHER)
        // Startup-sensitive adapters bind before Launcher.onCreate. No Android state is changed at startup.
        fun feature(label: String, key: String, install: () -> Unit) {
            bind(label) { FeatureProbe.record(key, install = install) }
        }
        if (initial.hideLabels) feature("widget labels", "launcher_hide_widget_labels") { installWidgetLabels() }
        if (initial.googleTap) feature("page indicator", "launcher_page_indicator_tap_target") { installIndicatorTap() }
        if (initial.dock) feature("dock", "launcher_dock") { installDock() }
        if (initial.forceBlur) feature("desktop blur", "launcher_force_blur") { installEffects() }
        if (initial.search != SearchProvider.Off) feature("desktop search", "launcher_taskbar_search_box") { installSearch() }
        if (initial.grid.enabled) feature("layout menu", GRID_KEY) { migration.prepare() }
        launcher.methodsNamed("onResume").filter { it.parameterCount == 0 }.forEach { method ->
            after(method) { call, _ ->
                val current = call.thisObject as? Activity ?: return@after
                screen = WeakReference(current)
                main.removeCallbacks(reload)
                main.post(reload)
                refresh(current)
            }
        }
        bind("layout listener") { prefs.registerOnSharedPreferenceChangeListener(this) }
    }
}
