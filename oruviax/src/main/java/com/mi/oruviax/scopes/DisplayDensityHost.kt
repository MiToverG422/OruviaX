package com.mi.oruviax.scopes

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import com.mi.oruviax.diagnostics.DiagnosticData
import com.mi.oruviax.diagnostics.FeatureProbe
import com.mi.oruviax.launcher.icons.LauncherHost
import com.mi.oruviax.launcher.icons.slot
import io.github.libxposed.api.XposedInterface

internal fun installDisplayDensity(api: XposedInterface, loader: ClassLoader, file: SharedPreferences) {
    val host = LauncherHost(api, loader)
    host.bind("display density") {
        FeatureProbe.record(Option.Density.key, Option.DensityValue.key, Option.DensityKeep.key) {
            val wm = host.require("com.android.server.wm.WindowManagerService")
            val ready = checkNotNull(wm.declares("systemReady", UNIT))
            val user = wm.declares("switchUserInternal", UNIT, INT)
                ?: wm.declaredMethods.firstOrNull { it.name == "setCurrentUser" && it.parameterTypes.firstOrNull() == INT }
            val session = DensitySession(host, wm, file)
            // The hook retains the listener strongly. Framework preferences use weak listeners.
            host.after(ready) { call, _ -> session.schedule(call.thisObject) }
            if (user != null) host.after(user) { call, _ -> session.schedule(call.thisObject) }
            file.registerOnSharedPreferenceChangeListener(session)
            session.schedule(null)
        }
    }
}

private class DensitySession(
    private val host: LauncherHost, private val wm: Class<*>, private val file: SharedPreferences,
) : SharedPreferences.OnSharedPreferenceChangeListener {
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val ready = wm.slot("mSystemReady")
    private val userId = wm.slot("mCurrentUserId")
    private val context = wm.slot("mContext")
    private val initial = wm.getMethod("getInitialDisplayDensity", INT)
    private val current = wm.getMethod("getBaseDisplayDensity", INT)
    private val force = wm.getMethod("setForcedDisplayDensityForUser", INT, INT, INT)
    private val clear = wm.getMethod("clearForcedDisplayDensityForUser", INT, INT)
    private val lookup = host.require("android.os.ServiceManager").getMethod("checkService", TEXT)
    private val property = host.require("android.os.SystemProperties").getMethod("get", TEXT)
    @Volatile private var window: Any? = null
    private var attempts = 0
    private var settledAt = 0L
    private val sync = Runnable {
        if (!DiagnosticData.paused) host.bind("display density reconciliation") { reconcile() }
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences, key: String?) {
        if (key == null || key == DENSITY_REQUEST) schedule(null)
    }

    fun schedule(service: Any?) {
        if (service != null) window = service
        if (Looper.getMainLooper() == null) return // systemReady schedules again after early boot
        handler.removeCallbacks(sync)
        handler.post(sync)
    }

    private fun reconcile() {
        val service = window ?: lookup.invoke(null, "window")?.takeIf(wm::isInstance)
        if (service == null || !ready.getBoolean(service) || property.invoke(null, "sys.boot_completed") != "1") {
            if (attempts++ < 180) handler.postDelayed(sync, 1000)
            return
        }
        val now = SystemClock.uptimeMillis()
        if (settledAt == 0L) settledAt = now + 3000
        if (now < settledAt) {
            handler.postAtTime(sync, settledAt)
            return
        }
        val ctx = context.get(service) as Context
        val resolver = ctx.contentResolver
        val boot = ctx.densityBoot()
        val user = userId.getInt(service)
        if (boot < 0 || user < 0) return
        val key = densityResultKey(user)
        val previous = DensityStatus.decode(Settings.Global.getString(resolver, key))
        val values = file.all
        val raw = values[DENSITY_REQUEST] as? String
        val request = DensityRequest.decode(raw)?.takeIf { it.user == user }
        val display = Display.DEFAULT_DISPLAY
        val physical = initial.invoke(service, display) as Int
        fun dpi() = current.invoke(service, display) as Int
        val before = dpi()
        if (physical !in Option.DensityValue.range || before !in Option.DensityValue.range) return
        val plan = densityPlan(previous, request, boot, physical, before, Options.read(values)) ?: return
        if (user != userId.getInt(service) || file.all[DENSITY_REQUEST] != raw || dpi() != before) return
        fun write(target: Int) {
            if (target == 0) clear.invoke(service, display, user)
            else force.invoke(service, display, target, user)
        }
        val expected = plan.write?.let { if (it == 0) physical else it }
        try {
            if (plan.write != null) write(plan.write)
            check(expected == null || dpi() == expected)
            check(Settings.Global.putString(resolver, key, plan.status.encode()))
        } catch (failure: Exception) {
            runCatching {
                if (expected != null && userId.getInt(service) == user && dpi() == expected)
                    write(if (before == physical) 0 else before)
                val failed = plan.status.copy(active = false, success = false)
                Settings.Global.putString(resolver, key, failed.encode())
            }.onFailure(failure::addSuppressed)
            throw failure
        }
    }
}
