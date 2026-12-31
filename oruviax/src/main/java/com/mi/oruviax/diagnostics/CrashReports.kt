package com.mi.oruviax.diagnostics

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import com.mi.oruviax.BuildConfig
import java.io.File
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

@Suppress("DEPRECATION") // Thread.threadId() is not present on all supported Android runtimes.
internal object CrashReports {
    const val INTERCEPT = "intercept"
    const val COLLECT = "collect"
    const val REPORT = "report"
    private val installed = AtomicBoolean()
    private val handling = AtomicBoolean()

    fun preferences(context: Context) = context.getSharedPreferences("developer_diagnostics", Context.MODE_PRIVATE)
    private fun archive(context: Context) = CrashArchive(File(context.noBackupFilesDir, "crash-reports"))
    fun reports(context: Context): List<File> = archive(context).reports()
    fun details(file: File): String = CrashArchive.details(file)

    fun refreshEnvironment(context: Context) {
        if (installed.get()) CrashEnvironment.refresh(context.applicationContext)
    }

    fun install(context: Context) {
        val app = context.applicationContext
        // The report viewer and any framework host process must never intercept themselves.
        if (Application.getProcessName() != app.packageName || !installed.compareAndSet(false, true)) return
        val prefs = preferences(app)
        val storage = archive(app)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            val opened = runCatching {
                if (!prefs.getBoolean(INTERCEPT, true) || !handling.compareAndSet(false, true)) {
                    return@runCatching false
                }
                val file = save(storage, thread, error, demo = false, collect = prefs.getBoolean(COLLECT, true)) {
                    CrashEnvironment.cached()
                }
                app.startActivity(Intent(app, CrashReportActivity::class.java)
                    .putExtra(REPORT, file.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                true
            }.getOrDefault(false)
            if (!opened && previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
        }
        CrashEnvironment.start(app, prefs)
    }

    fun demo(context: Context): File = save(
        archive(context), Thread.currentThread(),
        IllegalStateException("OruviaX crash report preview", IllegalArgumentException("Demonstration cause")),
        demo = true, collect = preferences(context).getBoolean(COLLECT, true),
    ) { CrashEnvironment.demo(context) }

    private fun save(
        archive: CrashArchive, thread: Thread, error: Throwable, demo: Boolean, collect: Boolean,
        environment: () -> String,
    ): File {
        val time = System.currentTimeMillis()
        val stack = DiagnosticPrivacy.redact(CrashText.stack(error))
        val id = CrashText.fingerprint(stack)
        val summary = buildString {
            appendLine("OruviaX ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Report: $id")
            appendLine("Time: ${Instant.ofEpochMilli(time)}")
            appendLine("Demo: $demo")
            appendLine("Process: ${Application.getProcessName()} (${Process.myPid()})")
            appendLine("Thread: ${DiagnosticPrivacy.redact(thread.name.take(256))} (${thread.id})")
        }
        val basic = CrashText.basic(summary, device(), stack)
        if (collect && error !is OutOfMemoryError) {
            runCatching {
                val snapshot = runCatching { environment() }.getOrDefault("Snapshot unavailable")
                val logs = runCatching {
                    DiagnosticPrivacy.redact(DiagnosticData.recentLog()).takeLast(32 * 1024)
                }.getOrDefault("(unavailable)")
                val threads = runCatching { DiagnosticPrivacy.redact(threadStacks()) }.getOrDefault("(unavailable)")
                archive.save(time, id, demo, CrashText.extended(basic, snapshot, logs, threads))
            }.getOrNull()?.let { return it }
        }
        return archive.save(time, id, demo, basic)
    }

    /** Build constants and heap counters only. Available even before framework activation. */
    private fun device(): String = buildString {
        appendLine("Device: ${Build.MANUFACTURER} ${Build.BRAND} ${Build.MODEL}")
        appendLine("Product: ${Build.PRODUCT}, device=${Build.DEVICE}, board=${Build.BOARD}, hardware=${Build.HARDWARE}")
        appendLine("Android: ${Build.VERSION.RELEASE}, API=${Build.VERSION.SDK_INT}, patch=${Build.VERSION.SECURITY_PATCH}")
        appendLine("Build: ${Build.DISPLAY}")
        appendLine("Fingerprint: ${Build.FINGERPRINT}")
        appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString()}")
        appendLine("Kernel: ${System.getProperty("os.version")}")
        val runtime = Runtime.getRuntime()
        appendLine("Memory: free=${runtime.freeMemory()}, total=${runtime.totalMemory()}, max=${runtime.maxMemory()} bytes")
    }

    private fun threadStacks(): String = buildString {
        for ((thread, trace) in Thread.getAllStackTraces()) {
            if (length >= 64 * 1024) break
            appendLine("${thread.name.take(256)} (${thread.id}) ${thread.state}")
            for (frame in trace) {
                if (length >= 64 * 1024) break
                appendLine("  at $frame")
            }
        }
    }
}
