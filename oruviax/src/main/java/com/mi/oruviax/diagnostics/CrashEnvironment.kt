package com.mi.oruviax.diagnostics

import android.content.Context
import android.content.SharedPreferences
import com.highcapable.yukihookapi.YukiHook
import com.mi.oruviax.access.AccessSnapshot
import com.mi.oruviax.access.activation
import com.mi.oruviax.ui.deviceSystemProperty
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Only queried by background refresh and explicit ZIP export. Each service can fail independently. */
internal fun frameworkSnapshot(): String = buildString {
    val executor = runCatching {
        if (!YukiHook.Status.isModuleActive) null else with(YukiHook.Status.Executor) {
            "$name $version (API $apiVersion)"
        }
    }.getOrNull()
    val packages = runCatching {
        val scope = YukiHook.Module.scope
        if (scope.isAvailable) scope.packages.sorted() else null
    }.getOrNull()
    val processes = runCatching {
        val reload = YukiHook.Module.reload
        if (reload.isAvailable) reload.targets.sortedBy { it.processName }.map {
            "${it.processName}: ${it.state}, version=${it.loadedVersionCode}, uid=${it.uid}, pid=${it.pid}"
        } else null
    }.getOrNull()
    appendLine("Framework: ${executor ?: "unavailable"}")
    appendLine("Scopes: ${packages ?: "unavailable"}")
    appendLine("Running targets: ${processes?.size ?: "unavailable"}")
    processes?.forEach { appendLine(it) }
}

/** The main process owns the cache. The report process only reads the finalized report. */
internal object CrashEnvironment {
    private val properties = listOf(
        "ro.build.version.oplusrom", "ro.build.version.opporom", "ro.build.display.id",
        "ro.build.version.ota", "ro.oplus.regionmark", "ro.vendor.oplus.regionmark",
        "ro.oplus.market.name", "ro.vendor.oplus.market.name", "ro.product.name",
        "ro.boot.hardware", "ro.build.oplus_nv_id", "ro.build.version.security_patch",
    )
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private var pending: Job? = null
    @Volatile private var latest: String? = null
    @Volatile private var access: StateFlow<AccessSnapshot>? = null
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    fun start(app: Context, prefs: SharedPreferences) {
        listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == CrashReports.COLLECT) refresh(app, immediate = true)
        }.also { prefs.registerOnSharedPreferenceChangeListener(it) }
        refresh(app, immediate = true)
    }

    @Synchronized
    fun refresh(app: Context, immediate: Boolean = false) {
        pending?.cancel()
        val prefs = CrashReports.preferences(app)
        if (!prefs.getBoolean(CrashReports.COLLECT, true)) {
            latest = null
            access = null
            return
        }
        if (immediate) worker.launch { capture(app, prefs) }
        // Resume and the initial service connection often overlap. Allow them to settle.
        pending = worker.launch {
            delay(if (immediate) 5_000L else 1_200L)
            capture(app, prefs)
        }
    }

    private fun capture(app: Context, prefs: SharedPreferences) {
        val status = runCatching { app.activation.access.snapshot }.getOrNull() ?: return
        val text = runCatching { collect() }.getOrNull() ?: return
        synchronized(this) {
            if (prefs.getBoolean(CrashReports.COLLECT, true)) {
                access = status
                latest = text
            }
        }
    }

    private fun collect(): String = buildString {
        appendLine("Captured: ${Instant.now()}")
        for (key in properties) {
            // A date such as 2026-12-01 otherwise looks like a phone number to the log filter.
            val value = if (key == "ro.build.version.security_patch") android.os.Build.VERSION.SECURITY_PATCH
                else DiagnosticPrivacy.redact(deviceSystemProperty(key).orEmpty().take(256))
            appendLine("$key=${value.ifEmpty { "unavailable" }}")
        }
        append(DiagnosticPrivacy.redact(frameworkSnapshot()).take(14 * 1024))
    }

    private fun root(snapshot: AccessSnapshot?): String = buildString {
        append("Root (cached): ${snapshot?.root ?: "unknown"}")
        snapshot?.rootVersion?.let { append(" ${DiagnosticPrivacy.redact(it.take(256))}") }
    }

    // The crash path never waits for the snapshot worker or queries the framework.
    fun cached(): String = root(access?.value) + "\n" + (latest ?: "Snapshot pending")

    /** A preview already runs on Dispatchers.IO and can safely request a fresh snapshot. */
    fun demo(context: Context): String = root(context.activation.access.snapshot.value) + "\n" + collect()
}
