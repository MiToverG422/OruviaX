package com.mi.oruviax.scopes.esim

import android.content.Context
import android.util.Log
import com.mi.oruviax.diagnostics.DiagnosticData
import com.mi.oruviax.scopes.AppHost
import com.mi.oruviax.scopes.Hosts
import com.mi.oruviax.scopes.Option
import io.github.libxposed.api.XposedInterface
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Executable

// Keep the ONextBox eUICC hook sources independent of the module's entry point.
// Each package runs in its own process. Only the owning host can read this adapter's preferences.
private lateinit var host: AppHost

internal fun installEsim(owner: AppHost, apk: String) {
    host = owner
    when (owner.name) {
        Hosts.Telephony -> owner.group("eSIM add entry", Option.EsimCount) {
            EuiccProfileLimitHooker.hookPhone(owner.loader, apk)
        }
        Hosts.Esim -> {
            owner.bindFeature("eSIM download", Option.EsimRegion, Option.EsimCount, Option.EsimConfirmation) {
                EuiccRegionRestrictionHooker.hook(owner.loader, apk)
            }
            owner.bind("eSIM diagnostics") { EuiccDiagnosticsHooker.hook(owner.loader, apkPath = apk) }
        }
        Hosts.EsimAlt -> owner.bind("Google eSIM diagnostics") {
            EuiccDiagnosticsHooker.hook(owner.loader, google = true)
        }
    }
}

internal object RegionalAppPackages {
    const val ESIM_GLOBAL = Hosts.EsimAlt
    val esim = listOf(Hosts.Esim, ESIM_GLOBAL)
    fun installed(context: Context, packages: List<String>) = packages.filter {
        runCatching { context.packageManager.getApplicationInfo(it, 0).enabled }.getOrDefault(false)
    }
    fun googleEsim(context: Context) = installed(context, esim).firstOrNull() == ESIM_GLOBAL
}

internal object ModernHookRuntime {
    fun requireModule() = host.api
}

internal object ModernHookRegistry {
    fun installFast(key: String, executable: Executable, hooker: XposedInterface.Hooker) {
        host.around(executable, hooker::intercept)
        check(host.installed(executable)) { key }
    }
}

internal object LspConfig {
    fun isEsimRegionRestrictionBypassEnabledXposed() = host.enabled(Option.EsimRegion)
    fun isEsimRegionRestrictionOverrideEnabledXposed() = host.enabled(Option.EsimOverride)
    fun isEsimProfileLimitBypassEnabledXposed() = host.enabled(Option.EsimCount)
    fun isEsimConfirmationCodePromptEnabledXposed() = host.enabled(Option.EsimConfirmation)
}

internal object HostClassLookup {
    fun load(name: String, initialize: Boolean = false, loader: ClassLoader? = null): Class<*> =
        Class.forName(name, initialize, loader)
}

internal object ApkDexSession {
    fun <T> withSession(apkPath: String, action: (() -> DexKitBridge) -> T): T {
        val dex = lazy {
            System.loadLibrary("dexkit")
            DexKitBridge.create(apkPath).also { it.setThreadNum(1) }
        }
        return try { action { dex.value } } finally { if (dex.isInitialized()) dex.value.close() }
    }
}

internal object HookLog {
    fun i(tag: String, text: String) { Log.i(tag, text) }
    fun w(tag: String, text: String, error: Throwable? = null) {
        Log.w(tag, if (error == null) text else "$text (${error.javaClass.simpleName})")
    }
    fun e(tag: String, text: String, error: Throwable? = null) {
        Log.e(tag, if (error == null) text else "$text (${error.javaClass.simpleName})")
    }
}

// OruviaX keeps one module instance for the lifetime of the host process. Dex targets
// are never serialized or reused with a different APK or class loader.
internal object HotReloadLifecycle {
    private val captures = mutableMapOf<String, () -> Any?>()
    val isRetiring get() = DiagnosticData.paused
    fun afterCommit(action: () -> Unit) = action()
    fun <T> withHook(fallback: () -> T, action: () -> T) = if (isRetiring) fallback() else action()
    @Suppress("UNUSED_PARAMETER")
    fun register(
        key: String, capture: () -> Any?, canReload: () -> Boolean = { true },
        detach: () -> Unit = {}, restore: (Any?) -> Unit = {},
    ) { captures[key] = capture }
    fun state(key: String) = captures[key]?.invoke()
}

internal object DexTargetCache {
    fun restoredState(key: String) = HotReloadLifecycle.state(key)
}
