package com.mi.oruviax.launcher.layout

import android.content.Context
import android.provider.Settings
import com.mi.oruviax.launcher.canUseLauncherSetting
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The unlock switch belongs to the OS. Never replay a cached value on app/launcher startup. */
internal object LayoutUnlock {
    private val lock = Mutex()
    private const val CHECK = "[ \"\$(/system/bin/id -u)\" = 0 ] && "
    private const val GET = "/system/bin/settings get global useOldLayout"
    private const val ON = "/system/bin/settings put global useOldLayout 1 && "
    private const val OFF = "/system/bin/settings put global useOldLayout 3 && "

    suspend fun access(context: Context, requested: Boolean? = null): Boolean? = lock.withLock {
        runInterruptible(Dispatchers.IO) {
            if (!context.canUseLauncherSetting(requested != null)) return@runInterruptible null
            if (requested == null) {
                val value = runCatching { Settings.Global.getString(context.contentResolver, "useOldLayout") }.getOrNull()
                value?.toIntOrNull()?.let { return@runInterruptible it == 1 }
            }
            val operation = when (requested) { null -> GET; true -> ON + GET; false -> OFF + GET }
            try {
                val process = ProcessBuilder("su", "-c", CHECK + operation).start()
                try {
                    process.outputStream.close()
                    if (!process.waitFor(8, TimeUnit.SECONDS) || process.exitValue() != 0) return@runInterruptible null
                    val value = process.inputStream.bufferedReader().readText().trim()
                    when {
                        value == "1" -> true
                        value == "null" && requested == null -> false
                        value.toIntOrNull() != null -> false
                        else -> null
                    }
                } finally {
                    if (process.isAlive) process.destroyForcibly()
                    process.inputStream.close()
                    process.errorStream.close()
                }
            } catch (_: java.io.IOException) { null }
        }
    }
}
