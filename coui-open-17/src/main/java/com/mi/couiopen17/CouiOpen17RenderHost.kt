package com.mi.couiopen17

import android.content.pm.ApplicationInfo
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.util.function.Consumer

internal const val RenderLog = "CouiOpen17Render"

private fun debugRequest(view: View): RenderRequest {
    if (view.context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return RenderRequest.Automatic
    return when {
        Log.isLoggable("Coui17Builtin", Log.DEBUG) -> RenderRequest.Builtin
        Log.isLoggable("Coui17Validate", Log.DEBUG) -> RenderRequest.Validate
        else -> RenderRequest.Automatic
    }
}

@Composable
internal fun CouiOpen17RenderHost(
    effects: CouiOpen17Effects,
    dark: Boolean,
    content: @Composable () -> Unit,
) {
    // Solid controls need neither a window probe nor a capture surface. A nested
    // theme must not pick up a native session from the outgoing page.
    if (LocalFlatControls.current) {
        CompositionLocalProvider(LocalCouiOpen17Render provides BuiltinPreviewSession, content = content)
        return
    }
    if (LocalCouiPreview.current) {
        content()
        return
    }
    val host = LocalView.current
    val preview = LocalInspectionMode.current
    val request = remember(host, preview) { if (preview) RenderRequest.Builtin else debugRequest(host) }
    val session = remember(host) {
        CouiOpen17RenderSession { result ->
            Log.i(RenderLog, "renderer=" + (if (result.native) "OPlus" else "Builtin") +
                " sdk=" + result.version + " capability=" + result.capability + " reason=" + result.reason)
        }
    }
    // A user can disable motion blur while no icon transition is composed.
    if (effects.animationBlur) DisposableEffect(session) {
        onDispose { session.clearWorkspaceBlur() }
    }
    // A solid toolbar still needs the OPlus light source, even with blur disabled.
    val preflight = remember(host, request) {
        selectCouiOpen17Renderer(request, ::readOplusVersion)
    }
    // A known SDK with no rejection yet is eligible for actual window tests.
    val candidate = preflight.version?.takeIf { preflight.capability == null }
    if (request == RenderRequest.Validate) {
        LaunchedEffect(session.decision, dark, effects) {
            val source = when {
                !effects.backgroundBlur -> "off"
                session.native -> "window"
                else -> "builtin"
            }
            Log.i(RenderLog, "validation generation=${session.generation} background=$source dark=$dark " +
                "outline=${effects.outline} caustic=${effects.caustic} spotlight=${effects.spotlight} " +
                "animationBlur=${effects.animationBlur}")
        }
    }
    val currentDark by rememberUpdatedState(dark)
    var probe by remember(host) { mutableStateOf<View?>(null) }
    // Outline, transition preferences and palette changes do not tear down the window.
    DisposableEffect(session, request, preflight, probe) {
        val target = probe
        val stop = if (candidate != null && target != null) {
            observeRenderWindow(target, session, candidate) {
                selectCouiOpen17Renderer(request, { candidate }) { capability ->
                    verifyCouiOpen17Capability(target, capability, currentDark, candidate)
                }
            }
        } else {
            session.select(preflight)
            null
        }
        onDispose {
            stop?.invoke()
            session.close()
        }
    }
    CompositionLocalProvider(LocalCouiOpen17Render provides session) {
        Box(Modifier.fillMaxSize()) {
            // Never probe by mutating the Activity decor or a visible control.
            if (candidate != null) AndroidView(
                modifier = Modifier.size(64.dp),
                factory = { context -> FrameLayout(context).apply {
                    alpha = 0f
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    // Shadow probes may change clipping only inside this private container.
                    addView(View(context), FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                } },
                update = { if (probe !== it.getChildAt(0)) probe = it.getChildAt(0) },
                onRelease = { if (probe === it.getChildAt(0)) probe = null },
            )
            // Keep even the transparent AndroidView below the interactive surface.
            CouiOpen17BackdropRoot { Box(Modifier.fillMaxSize()) { content() } }
        }
    }
}

/** Probe only the isolated view, once per attachment/permission epoch. */
private fun observeRenderWindow(
    target: View,
    session: CouiOpen17RenderSession,
    sdk: OplusVersion,
    evaluate: () -> RenderDecision,
): (() -> Unit)? {
    val gate = RenderWindowGate(session, sdk, evaluate)
    val manager = runCatching { target.context.getSystemService(WindowManager::class.java) }.getOrNull()
    var allowed = false
    var observing = false
    fun refresh(fromLayout: Boolean = false) {
        if (observing) gate.update(
            attached = target.isAttachedToWindow,
            measured = (fromLayout || target.isLaidOut) && target.width > 0 && target.height > 0,
            blurAllowed = allowed,
        )
    }
    val listener = Consumer<Boolean> { enabled ->
        allowed = enabled
        refresh()
    }
    val registered = manager != null && runCatching {
        allowed = manager.isCrossWindowBlurEnabled
        manager.addCrossWindowBlurEnabledListener(target.context.mainExecutor, listener)
    }.isSuccess
    if (!registered) {
        session.select(RenderDecision(false, "blur changes unavailable", RenderCapability.WINDOW, sdk))
        return null
    }
    val attachment = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = refresh()
        // View.isAttachedToWindow may still be true inside this callback.
        override fun onViewDetachedFromWindow(v: View) = gate.update(false, false, allowed)
    }
    // Android sets isLaidOut only after dispatching the first layout callback.
    val layout = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> refresh(fromLayout = true) }
    target.addOnAttachStateChangeListener(attachment)
    target.addOnLayoutChangeListener(layout)
    observing = true
    refresh()
    return {
        observing = false
        target.removeOnAttachStateChangeListener(attachment)
        target.removeOnLayoutChangeListener(layout)
        runCatching { manager.removeCrossWindowBlurEnabledListener(listener) }
            .exceptionOrNull()?.let { Log.w(RenderLog, "Could not detach blur listener", it) }
    }
}

/** A second ViewRoot must independently permit the effect. Its failure invalidates this whole theme. */
@Composable
internal fun CouiOpen17CheckWindow() {
    val session = LocalCouiOpen17Render.current
    if (!session.native) return
    val view = LocalView.current
    DisposableEffect(view, session, session.generation) {
        fun verify() {
            if (session.native && !runCatching { validRenderWindow(view) }.getOrDefault(false)) {
                session.fail(RenderCapability.WINDOW, "child window rejected")
            }
        }
        val listener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = verify()
            override fun onViewDetachedFromWindow(v: View) = Unit
        }
        view.addOnAttachStateChangeListener(listener)
        if (view.isAttachedToWindow) verify()
        onDispose { view.removeOnAttachStateChangeListener(listener) }
    }
}
