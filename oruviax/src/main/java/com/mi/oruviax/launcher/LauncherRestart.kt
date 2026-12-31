package com.mi.oruviax.launcher

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.UserManager
import com.highcapable.yukihookapi.YukiHook
import com.mi.oruviax.access.activation
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

// Check the actual shell identity after authorization. No caller-supplied target, wildcard,
// device reboot, configuration write, or fallback process kill.
private const val RESTART_LAUNCHER =
    "[ \"\$(/system/bin/id -u)\" = 0 ] && exec /system/bin/cmd activity force-stop --user current $LAUNCHER_PACKAGE"

/** Only invoked after a positive confirmation. Android starts HOME again when needed. */
internal suspend fun restartLauncher(context: Context): Boolean {
    // A confirmed restart must never race a queued preference commit.
    val controller = context.launcherController
    // The feature tab can request a restart before any launcher settings page was opened.
    controller.ensureLoaded()
    val latest = controller.state.first { it.status != LauncherStatus.Checking && it.status != LauncherStatus.Saving }
    if (latest.status != LauncherStatus.Ready) return false
    return runInterruptible(Dispatchers.IO) { restartScopedApp(context) }
}

private fun restartScopedApp(context: Context): Boolean {
    try {
        val activation = context.activation
        if (!activation.completed || !activation.access.snapshot.value.ready) return false
        val users = context.getSystemService(UserManager::class.java) ?: return false
        if (users.isProfile || !users.isUserForeground) return false
        val target = LAUNCHER_PACKAGE
        val info = context.packageManager.getApplicationInfo(
            target, PackageManager.ApplicationInfoFlags.of(0),
        )
        val systemFlags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
        if ((info.flags and systemFlags) == 0 || !info.enabled || info.processName != target)
            return false
        val scope = YukiHook.Module.scope
        if (!scope.isAvailable || target !in scope.packages) return false
        return runLauncherRestart { ProcessBuilder("su", "-c", it).start() }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        return false
    } catch (_: LinkageError) {
        return false
    }
}

internal fun runLauncherRestart(start: (String) -> Process): Boolean {
    val process = start(RESTART_LAUNCHER)
    try {
        process.outputStream.close()
        return process.waitFor(45, TimeUnit.SECONDS) && process.exitValue() == 0
    } finally {
        if (process.isAlive) process.destroyForcibly()
        process.inputStream.close()
        process.errorStream.close()
    }
}
