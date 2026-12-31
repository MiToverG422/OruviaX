package com.mi.oruviax.launcher

import android.content.Context
import android.os.UserManager
import android.widget.Toast
import androidx.annotation.MainThread
import com.highcapable.yukihookapi.YukiHook
import com.mi.oruviax.R
import com.mi.oruviax.access.activation
import com.mi.oruviax.launcher.layout.LayoutUnlock
import com.mi.oruviax.launcher.pages.LeftScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Recheck the current user and scope after waiting for a previous system edit. */
internal fun Context.canUseLauncherSetting(writing: Boolean): Boolean {
    if (!activation.completed || !activation.access.snapshot.value.ready) return false
    val users = getSystemService(UserManager::class.java) ?: return false
    if (users.isProfile || !users.isUserForeground) return false
    if (!writing) return true
    val scope = YukiHook.Module.scope
    return YukiHook.Status.isModuleActive && scope.isAvailable && LAUNCHER_PACKAGE in scope.packages
}

/** These values belong to the OS. Only a user edit ever supplies a non-null request. */
internal class LauncherSystemSettings(private val context: Context, scope: CoroutineScope) {
    private val access = context.activation.access.snapshot
    private var editable = false
    private fun allowed() = editable && access.value.ready
    private fun failed() = Toast.makeText(context, R.string.launcher_sync_failed, Toast.LENGTH_SHORT).show()

    val left = LauncherSystemValue<LeftScreen>(scope, ::allowed, ::failed) { LeftScreen.access(context, it) }
    val layout = LauncherSystemValue<Boolean>(scope, ::allowed, ::failed) { LayoutUnlock.access(context, it) }

    init {
        // Root and the framework are checked independently on entry. Either may finish first.
        scope.launch {
            access.map { it.ready }.distinctUntilChanged().collect { refresh(editable) }
        }
    }

    @MainThread fun refresh(launcherReady: Boolean) {
        editable = launcherReady
        left.refresh()
        layout.refresh()
    }
}

internal data class SystemValue<T>(val value: T? = null, val saving: Boolean = false) {
    val editable get() = value != null
}

/** Share one read between page instances. A late reply cannot undo an edit or restore revoked access. */
internal class LauncherSystemValue<T : Any>(
    private val scope: CoroutineScope,
    private val allowed: () -> Boolean,
    private val failed: () -> Unit,
    private val access: suspend (T?) -> T?,
) {
    private val current = MutableStateFlow(SystemValue<T>())
    val state = current.asStateFlow()
    private var revision = 0
    private var reading = false

    @MainThread fun ensureLoaded() {
        if (current.value.value == null) refresh()
    }

    @MainThread fun refresh() {
        if (!allowed()) {
            revision++
            reading = false
            current.value = SystemValue()
            return
        }
        if (reading || current.value.saving) return
        reading = true
        val started = revision
        scope.launch {
            val latest = request(null)
            if (started != revision) return@launch
            reading = false
            current.value = if (allowed()) SystemValue(latest) else SystemValue()
        }
    }

    @MainThread fun set(value: T) {
        val before = current.value
        if (!allowed() || !before.editable || value == before.value) return
        current.value = SystemValue(value, saving = true)
        if (before.saving) return
        val started = ++revision
        reading = false
        scope.launch {
            // Coalesce further taps while the OS processes a write. Only the newest reply is visible.
            while (started == revision && allowed()) {
                val requested = current.value.value ?: return@launch
                val saved = request(requested)
                if (started != revision) return@launch
                if (current.value.value != requested) continue
                val actual = saved ?: if (allowed()) request(null) else null
                if (started != revision) return@launch
                if (current.value.value != requested) continue
                current.value = if (allowed()) SystemValue(actual) else SystemValue()
                if (saved != requested && allowed()) failed()
                return@launch
            }
            if (started == revision) current.value = SystemValue()
        }
    }

    private suspend fun request(value: T?): T? = try {
        access(value)
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        null
    } catch (_: LinkageError) {
        null
    }
}
