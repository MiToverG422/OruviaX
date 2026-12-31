package com.mi.oruviax.diagnostics

import android.app.Application
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.util.AtomicFile
import io.github.libxposed.api.XposedInterface
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

internal object Guard {
    @Volatile private var app: Pair<String, File>? = null
    private var observed = false
    private var blocked = false

    fun host(info: ApplicationInfo) {
        val source = info.sourceDir?.takeIf { it.isNotBlank() } ?: return
        val data = info.dataDir?.takeIf { it.isNotBlank() } ?: return
        if (info.uid == Process.myUid()) app = source to File(data, "code_cache/oruviax-targets")
    }

    internal fun cacheDirectory(apk: String): File? = app?.takeIf { it.first == apk }?.second

    /** Called before feature installation. Diagnostic failures must leave normal startup intact. */
    @Synchronized
    fun allow(process: String, system: Boolean, controls: SharedPreferences, api: XposedInterface): Boolean {
        val manual = runCatching { controls.getBoolean(MANUAL, false) }.getOrDefault(false)
        val automatic = runCatching { controls.getBoolean(AUTO, true) }.getOrDefault(false)
        val scope = GuardPolicy.scope(process, system)
        if (manual) {
            event(scope ?: process, "Manual protection active")
            return false
        }
        if (!automatic || scope == null) return true
        if (!observed) runCatching {
            val boot = bootIdentity(system)
            val directory = if (system) File("/data/system/oruviax-safe-mode") else
                File("/data/user_de/${Process.myUid() / 100000}/$scope/files/oruviax-safe-mode")
            check(directory.isDirectory || directory.mkdirs())
            val file = AtomicFile(File(directory, "crashes.bin"))
            val previous = runCatching {
                DataInputStream(file.openRead()).use { input ->
                    val id = input.readUTF()
                    val count = input.readUnsignedByte()
                    require(count in 0..GuardPolicy.LIMIT)
                    GuardPolicy.State(id, List(count) { input.readLong().also { require(it >= 0) } })
                }
            }.getOrNull()
            val state = GuardPolicy.forBoot(previous, boot)
            blocked = state.blocked
            if (!blocked) observe(api, scope, file, state)
            observed = true
            event(scope, if (blocked) "Automatic protection active; reboot to clear" else "Crash protection ready")
        }.onFailure {
            event(scope, "Protection unavailable: ${it.javaClass.simpleName}")
        }
        return !blocked
    }

    private fun observe(api: XposedInterface, scope: String, file: AtomicFile, state: GuardPolicy.State) {
        val handler = Class.forName("com.android.internal.os.RuntimeInit\$KillApplicationHandler", false, null)
        val method = handler.getDeclaredMethod("uncaughtException", Thread::class.java, Throwable::class.java)
        val recorded = AtomicBoolean()
        // Observe Android's terminal handler exactly once. Do not replace, catch or retry the handler.
        api.hook(method).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
            runCatching {
                val error = chain.args.getOrNull(1) as? Throwable ?: return@runCatching
                if (!recorded.compareAndSet(false, true)) return@runCatching
                if (DiagnosticData.paused || !DiagnosticData.automatic) return@runCatching
                val next = state.record(SystemClock.elapsedRealtime())
                file.writeAtomically { out ->
                    out.writeUTF(next.boot)
                    out.writeByte(next.crashes.size)
                    next.crashes.forEach(out::writeLong)
                }
                event(scope, "count=${next.crashes.size}; blocked=${next.blocked}; ${error.javaClass.name}")
            }
            chain.proceed()
        }
    }

    private fun event(scope: String, detail: String) {
        runCatching { DiagnosticData.event("safe_mode", scope, detail) }
    }

    private fun bootIdentity(system: Boolean): String {
        // A host may lack access to procfs or to the vendor's first-boot property.
        runCatching {
            val file = File("/proc/sys/kernel/random/boot_id")
            if (file.canRead()) {
                val id = file.bufferedReader().use { it.readLine() }?.trim()
                if (!id.isNullOrBlank() && java.util.UUID.fromString(id).toString() == id) return id
            }
        }
        runCatching {
            val firstBoot = Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
                .invoke(null, "ro.runtime.firstboot") as String
            if ((firstBoot.toLongOrNull() ?: 0) > 0) return "first:$firstBoot"
        }
        // Never start the Settings provider from the early system_server callback.
        if (!system) runCatching {
            val app = Class.forName("android.app.ActivityThread").getMethod("currentApplication")
                .invoke(null) as? Application ?: return@runCatching
            val count = Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1)
            if (count > 0) return "count:$count"
        }
        error("Boot identity unavailable")
    }
}

internal fun AtomicFile.writeAtomically(write: (DataOutputStream) -> Unit) {
    val stream = startWrite()
    try {
        val output = DataOutputStream(stream.buffered())
        write(output)
        output.flush()
        finishWrite(stream)
    } catch (error: Throwable) {
        failWrite(stream)
        throw error
    }
}
