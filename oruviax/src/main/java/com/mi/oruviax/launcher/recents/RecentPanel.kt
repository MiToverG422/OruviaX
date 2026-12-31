package com.mi.oruviax.launcher.recents

import android.util.Log
import com.mi.oruviax.diagnostics.DiagnosticData
import com.mi.oruviax.diagnostics.FeatureProbe
import android.view.View
import com.mi.oruviax.launcher.tryLauncherAction
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method

internal fun installRecentPanel(api: XposedInterface, loader: ClassLoader, settings: () -> RecentSettings) {
    val initial = settings()
    if (!initial.memory && !initial.hideClear && !initial.oldClear) return
    val panel = runCatching {
        loader.loadClass("com.oplus.quickstep.views.OplusClearAllPanelView").asSubclass(View::class.java)
    }.getOrNull()
    if (initial.memory) {
        FeatureProbe.record("launcher_recent_memory") {
            if (panel != null) RecentPanelHooks(api).install("memory") { installMemory(panel, settings) }
        }
    }
    if (initial.oldClear || initial.hideClear) {
        val keys = listOfNotNull("launcher_old_clear_button".takeIf { initial.oldClear },
            "launcher_hide_clear_button".takeIf { initial.hideClear })
        FeatureProbe.record(*keys.toTypedArray()) {
            if (panel != null) RecentPanelHooks(api).install("clear") { installClearButton(panel, initial, settings) }
        }
    }
}

/** An incompatible bridge must not leave half a feature active in the launcher. */
internal class RecentPanelHooks(val api: XposedInterface) {
    private val handles = mutableListOf<XposedInterface.HookHandle>()
    @Volatile private var ready = false

    fun install(name: String, block: RecentPanelHooks.() -> Unit) {
        runCatching {
            block()
            ready = true
        }.onFailure { error ->
            FeatureProbe.rolledBack()
            handles.asReversed().forEach { handle ->
                runCatching { handle.unhook() }.onFailure { cleanupError ->
                    if (cleanupError !== error) error.addSuppressed(cleanupError)
                }
            }
            Log.w("OruviaX-Recents", "Skipped incompatible panel ($name)", error)
        }
    }

    fun hook(method: Method, action: (XposedInterface.Chain) -> Any?) {
        handles += api.hook(method).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain -> if (ready && !DiagnosticData.paused) action(chain) else chain.proceed() }
        DiagnosticData.installed(method)
    }

    fun after(method: Method, action: (XposedInterface.Chain, Any?) -> Unit) {
        val operation = "update recents panel after ${method.name}"
        hook(method) { chain ->
            val result = chain.proceed()
            tryLauncherAction(operation) { action(chain, result) }
            result
        }
    }
}
