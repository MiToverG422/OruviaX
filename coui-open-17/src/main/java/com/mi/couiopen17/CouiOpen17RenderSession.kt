package com.mi.couiopen17

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/** Requirements are for the whole theme, including windows that have not opened yet. */
internal enum class RenderCapability {
    SYSTEM, WINDOW, PATH, OUTLINE, BACKGROUND, POPUP, POPUP_SHADOW, DIALOG, BUTTON, CHROME,
}
internal enum class RenderRequest { Automatic, Builtin, Validate }

internal data class OplusVersion(val major: Int, val minor: Int) {
    val supportsMaterials get() = major > 40 || major == 40 && minor >= 2
    // Probe the whole stack, including the optional 6/7 caustic presets (COUIEffectVersionUtil).
    val supportsCaustics get() = major > 40 || major == 40 && minor >= 12
    override fun toString() = "$major.$minor"
}

internal data class RenderDecision(
    val native: Boolean,
    val reason: String,
    val capability: RenderCapability? = null,
    val version: OplusVersion? = null,
)

/** A successful void setter alone cannot demonstrate that a compositor rendered a material. */
internal fun selectCouiOpen17Renderer(
    request: RenderRequest,
    version: () -> OplusVersion?,
    probe: ((RenderCapability) -> Boolean)? = null,
): RenderDecision {
    if (request == RenderRequest.Builtin) return RenderDecision(false, "forced built-in")
    var checking = RenderCapability.SYSTEM
    var sdk: OplusVersion? = null
    return try {
        sdk = version() ?: return RenderDecision(false, "OPlus SDK unavailable", checking)
        if (!sdk.supportsMaterials) return RenderDecision(false, "incomplete material API", checking, sdk)
        if (!sdk.supportsCaustics) return RenderDecision(false, "caustic shadow unavailable", RenderCapability.CHROME, sdk)
        if (probe == null) return RenderDecision(false, "waiting for probe", version = sdk)
        for (capability in RenderCapability.entries) {
            if (capability == RenderCapability.SYSTEM) continue
            checking = capability
            if (!probe(capability)) return RenderDecision(false, "probe rejected", checking, sdk)
        }
        RenderDecision(true, if (request == RenderRequest.Validate) "debug validation" else "all probes passed", version = sdk)
    } catch (e: Exception) {
        RenderDecision(false, e.cause?.javaClass?.simpleName ?: e.message ?: e.javaClass.simpleName, checking, sdk)
    } catch (e: LinkageError) {
        RenderDecision(false, e.javaClass.simpleName, checking, sdk)
    }
}

/**
 * One owner for all native resources of a theme. Only the UI thread enters this class.
 * Register rollback before the first mutation, including for partially installed materials.
 */
internal class CouiOpen17RenderSession(
    private val report: (RenderDecision) -> Unit = {},
) {
    private val bindings = mutableMapOf<Any, () -> Unit>()
    var decision by mutableStateOf(RenderDecision(false, "waiting for window"))
        private set
    val native get() = decision.native
    // A detach/reattach can clear and reinstall an identical decision within one frame.
    // Key only the native bindings by this value, never the interactive content.
    var generation by mutableStateOf(0)
        private set
    private var clearing = false
    // The workspace leaves composition after the last icon lands. Keep just
    // the current renderer's table, without retaining a View or a Context.
    private var workspaceFilters: WorkspaceBlurLookup? = null

    fun workspaceBlur(create: () -> WorkspaceBlurLookup): WorkspaceBlurLookup =
        workspaceFilters ?: create().also { workspaceFilters = it }

    fun clearWorkspaceBlur() {
        workspaceFilters = null
    }

    fun select(next: RenderDecision) {
        if (clearing || next == decision) return
        if (next.native != native) clearWorkspaceBlur()
        if (!next.native) clearAll() else if (!native) generation++
        decision = next
        report(next)
    }

    fun bind(owner: Any, capability: RenderCapability, clear: () -> Unit, install: () -> Boolean): Boolean {
        if (!native || clearing) return false
        release(owner)
        if (!native) return false
        bindings[owner] = clear
        try {
            if (!install()) fail(capability, "installation rejected")
        } catch (e: Exception) {
            fail(capability, e.cause?.javaClass?.simpleName ?: e.message ?: e.javaClass.simpleName)
        } catch (e: LinkageError) {
            fail(capability, e.javaClass.simpleName)
        }
        return native && owner in bindings
    }

    fun release(owner: Any) {
        val cleanup = bindings.remove(owner) ?: return
        runCatching { cleanup() }.onFailure { fail(RenderCapability.WINDOW, "cleanup failed") }
    }

    fun fail(capability: RenderCapability, reason: String) {
        if (native && !clearing) select(RenderDecision(false, reason, capability, decision.version))
    }

    private fun clearAll() {
        clearing = true
        try {
            // Independent cleanup even if one vendor implementation throws while detaching.
            bindings.keys.toList().asReversed().forEach(::release)
        } finally {
            clearing = false
        }
    }

    fun close() {
        clearWorkspaceBlur()
        clearAll()
        decision = RenderDecision(false, "window detached")
    }
}

/** Only a new usable window or restored permission may retry after a runtime rejection. */
internal class RenderWindowGate(
    private val session: CouiOpen17RenderSession,
    private val sdk: OplusVersion,
    private val evaluate: () -> RenderDecision,
) {
    private var ready = false

    fun update(attached: Boolean, measured: Boolean, blurAllowed: Boolean) {
        val next = attached && measured && blurAllowed
        if (ready && next) return
        ready = next
        when {
            !attached -> session.close()
            !blurAllowed -> session.select(RenderDecision(false, "cross-window blur disabled", RenderCapability.WINDOW, sdk))
            !measured -> session.select(RenderDecision(false, "waiting for layout", RenderCapability.WINDOW, sdk))
            else -> session.select(evaluate())
        }
    }
}

internal val BuiltinPreviewSession = CouiOpen17RenderSession().apply {
    select(RenderDecision(false, "isolated preview"))
}
internal val LocalCouiOpen17Render = staticCompositionLocalOf { BuiltinPreviewSession }
