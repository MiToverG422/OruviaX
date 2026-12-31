package com.mi.oruviax.diagnostics

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.platform.LocalContext
import com.highcapable.yukihookapi.YukiHook
import com.highcapable.yukihookapi.hook.factory.preferences
import com.mi.oruviax.R
import com.mi.oruviax.access.MODULE_API
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Only developer flags go into this group. Read back from the service before publishing a write. */
internal class DeveloperControls(private val context: Context) {
    private val local = context.getSharedPreferences(CONTROL_GROUP, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    var state by mutableStateOf(DeveloperState.read(local.all))
        private set
    var online by mutableStateOf(false)
        private set
    var writing by mutableStateOf(false)
        private set
    val enabled get() = online && !writing
    private var revision = 0
    private var confirmed = state
    private val queued = mutableMapOf<String, Boolean>()

    // Keep a pending switch visible while only confirmed values reach the diagnostic runtime.
    fun toggle(key: String, value: Boolean) {
        if (!online) return
        state = when (key) {
            MANUAL -> state.copy(manual = value)
            AUTO -> state.copy(automatic = value)
            DEBUG_LOGS -> state.copy(debug = value)
            else -> error("Unknown developer switch")
        }
        if (writing) queued[key] = value else write(key, value)
    }

    fun refresh() = transact(emptyMap())
    fun write(key: String, value: Any) = transact(mapOf(key to value))
    fun trace(until: Long, tags: Set<String>) = transact(mapOf(UNTIL to until, TAGS to tags))

    private fun transact(changes: Map<String, Any>) {
        if (writing || (changes.isNotEmpty() && !online)) return
        val token = ++revision
        writing = changes.isNotEmpty()
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching {
                check(YukiHook.Status.isModuleActive && YukiHook.Status.Executor.apiVersion >= MODULE_API)
                val prefs = context.preferences(CONTROL_GROUP)
                check(prefs.isWritable)
                if (changes.isNotEmpty()) {
                    val editor = prefs.edit()
                    changes.forEach { (key, value) ->
                        when (value) {
                            is Boolean -> editor.putBoolean(key, value)
                            is Long -> editor.putLong(key, value)
                            is Int -> editor.putInt(key, value)
                            is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                            else -> error("Unknown diagnostic flag")
                        }
                    }
                    check(editor.commit())
                }
                val read = prefs.all()
                check(prefs.isWritable && changes.all { (key, value) -> read[key] == value })
                DeveloperState.read(read)
            } }
            if (token != revision) return@launch
            writing = false
            online = result.isSuccess
            result.onSuccess { next ->
                confirmed = next
                state = next.copy(
                    manual = queued[MANUAL] ?: next.manual,
                    automatic = queued[AUTO] ?: next.automatic,
                    debug = queued[DEBUG_LOGS] ?: next.debug,
                )
                DiagnosticData.update(next)
                local.edit().putBoolean(MANUAL, next.manual).putBoolean(AUTO, next.automatic)
                    .putBoolean(DEBUG_LOGS, next.debug).putInt(CACHE_REVISION, next.cache)
                    .putLong(UNTIL, next.until).putStringSet(TAGS, next.tags).apply()
                DiagnosticData.trace("App", "Developer controls: " + changes.keys.joinToString())
                if (queued.isNotEmpty()) {
                    val nextChanges = queued.toMap()
                    queued.clear()
                    transact(nextChanges)
                }
            }.onFailure {
                queued.clear()
                state = confirmed
                if (changes.isNotEmpty()) {
                    Toast.makeText(context, R.string.dev_save_failed, Toast.LENGTH_SHORT).show()
                    refresh()
                }
            }
        }
    }
}

@Composable
internal fun rememberControls(): DeveloperControls {
    val app = LocalContext.current.applicationContext
    val controls = remember(app) { DeveloperControls(app) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { controls.refresh() }
    return controls
}
