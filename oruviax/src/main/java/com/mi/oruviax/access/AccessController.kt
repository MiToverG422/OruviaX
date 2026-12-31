package com.mi.oruviax.access

import androidx.annotation.MainThread
import com.highcapable.yukihookapi.YukiHook
import com.highcapable.yukihookapi.runtime.YukiHookRuntime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal sealed interface FrameworkState {
    data object Checking : FrameworkState
    data object Unbound : FrameworkState
    data object Unknown : FrameworkState
    data class Incompatible(val api: Int) : FrameworkState
    data class Connected(
        val api: Int, val name: String, val version: String, val versionCode: Long? = null,
    ) : FrameworkState
}

internal data class AccessSnapshot(
    val root: RootState = RootState.Unchecked,
    val framework: FrameworkState = FrameworkState.Checking,
    val rootVersion: String? = null,
) {
    val ready: Boolean get() = root == RootState.Granted &&
        framework is FrameworkState.Connected && framework.api >= MODULE_API
}

// The runtime owns libxposed's one listener, including binder death and duplicate delivery.
// A service is NOT proof of module enablement, injection, or execution in any host.
private fun watchFramework(changed: (Boolean) -> Unit): Boolean =
    YukiHook.Status.observeFrameworkService { changed(it) } != null

private suspend fun readFramework(available: Boolean?): FrameworkState = withContext(Dispatchers.IO) {
    if (YukiHook.Status.runtime != YukiHookRuntime.LIBXPOSED || YukiHook.Status.isHostEnvironment)
        return@withContext FrameworkState.Unknown
    val executor = YukiHook.Status.Executor
    val api = executor.apiVersion
    frameworkState(available, api, YukiHook.Status.isModuleActive) {
        FrameworkState.Connected(api, executor.name, executor.version,
            runCatching { executor.versionCode }.getOrNull()?.takeIf { it > 0 })
    }
}

internal inline fun frameworkState(
    available: Boolean?, api: Int, active: Boolean, connected: () -> FrameworkState.Connected,
): FrameworkState = when {
    api <= 0 && (available == true || active) -> FrameworkState.Unknown
    api <= 0 -> FrameworkState.Unbound
    api < MODULE_API -> FrameworkState.Incompatible(api)
    available == false || !active -> FrameworkState.Unknown
    else -> connected()
}

internal val deviceAccess by lazy {
    AccessController(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        clock = android.os.SystemClock::elapsedRealtime, readVersion = ::readRootVersion)
}

/** One process session shared by the introduction and home. No Activity, preferences or shell retained. */
internal class AccessController(
    private val scope: CoroutineScope,
    private val probe: suspend () -> RootState = ::probeRoot,
    private val watch: ((Boolean) -> Unit) -> Boolean = ::watchFramework,
    private val read: suspend (Boolean?) -> FrameworkState = ::readFramework,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val readVersion: suspend () -> String? = { null },
) {
    private val state = MutableStateFlow(AccessSnapshot())
    val snapshot = state.asStateFlow()
    private var subscribed = false
    private var refreshJob: Job? = null
    private var versionJob: Job? = null
    private var expiry: Job? = null
    private var entered = false
    private var checkedAt = 0L
    private var leftSetup = false

    @MainThread
    fun onSetupBackgrounded() {
        if (state.value.root == RootState.Granted) leftSetup = true
    }

    /** Post-activation checks update the home cards only. A manager denial must not cause a
     * new prompt each time its confirmation UI returns to the background. */
    @MainThread
    fun refreshAfterActivation() {
        refreshFramework()
        val root = state.value.root
        val justCompleted = !entered && root == RootState.Granted
        entered = true
        if (justCompleted) {
            expiry?.cancel()
            loadRootVersion()
        } else if (root == RootState.Unchecked || (root == RootState.Granted && clock() - checkedAt >= 5_000)) {
            verifyRoot()
        }
    }

    @MainThread
    fun refreshFramework() {
        if (subscribed) return updateFramework(null)
        // YukiHook delivers the initial state synchronously on registration.
        subscribed = safely(false) { watch(::updateFramework) }
        if (!subscribed) {
            refreshJob?.cancel()
            state.value = state.value.copy(framework = FrameworkState.Unknown)
        }
    }

    /** Re-read after the user presses Finish. Never commit a stale snapshot or a cancelled read. */
    @MainThread
    suspend fun confirmEntry(): Boolean {
        if (!state.value.ready) return false
        // Leaving to open a manager may revoke a grant. Do not reuse that earlier success.
        if (leftSetup || clock() - checkedAt >= 5_000) {
            verifyRoot()
            if (!snapshot.first { it.root != RootState.Checking }.ready) return false
        }
        refreshFramework()
        val requested = refreshJob ?: return false
        val finished = withTimeoutOrNull(2_000) { requested.join(); true } == true
        if (!finished && refreshJob === requested) {
            requested.cancel()
            state.value = state.value.copy(framework = FrameworkState.Unknown)
        }
        return finished && requested === refreshJob && !requested.isCancelled && state.value.ready
    }

    @MainThread
    private fun updateFramework(available: Boolean?) {
        refreshJob?.cancel()
        if (available == false) state.value = state.value.copy(framework = FrameworkState.Unbound)
        refreshJob = scope.launch {
            val result = safely(FrameworkState.Unknown) { read(available) }
            coroutineContext.ensureActive()
            state.value = state.value.copy(framework = result)
        }
    }

    @MainThread
    fun verifyRoot() {
        if (state.value.root == RootState.Checking) return
        expiry?.cancel()
        versionJob?.cancel()
        state.value = state.value.copy(root = RootState.Checking, rootVersion = null)
        expiry = scope.launch {
            val result = safely(RootState.Unknown) { probe() }
            checkedAt = clock()
            leftSetup = false
            state.value = state.value.copy(root = result)
            // During activation expire stale evidence. Afterwards the status is for display only.
            if (!entered) {
                delay(60_000)
                state.value = state.value.copy(root = RootState.Unchecked)
            } else if (result == RootState.Granted) {
                loadRootVersion()
            }
        }
    }

    // Presentation only. Never delay admission or publish an old version after a new check.
    private fun loadRootVersion() {
        versionJob = scope.launch {
            val version = safely(null) { readVersion() }?.trim()?.takeIf { it.isNotEmpty() } ?: return@launch
            coroutineContext.ensureActive()
            if (state.value.root == RootState.Granted) state.value = state.value.copy(rootVersion = version)
        }
    }

    private inline fun <T> safely(fallback: T, block: () -> T): T = try {
        block()
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        fallback
    } catch (_: LinkageError) {
        fallback
    }
}
