package com.mi.couiopen17

import android.content.pm.ApplicationInfo
import android.graphics.RectF
import android.graphics.RenderEffect as PlatformEffect
import android.util.Log
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.platform.LocalContext
import kotlin.math.roundToInt

// WorkSpaceScrimView.setIconBlur in OplusLauncher 17.0.2.301.
// A launcher scrim blurs icons. Wallpaper and app leashes have other radii.
internal fun workspaceBlurProgress(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    val gain = when {
        p < .01f -> .1f + p * 10f
        p < .02f -> .2f + (p - .01f) * 80f
        else -> 1f
    }
    return p * gain
}

private const val GaussianLimit = 80
private const val KawaseScale = 3.25f // 260 px Kawase / 80 px Gaussian

// At progress .01 and .02 the launcher's two ramp endpoints are .16 and
// 1.6 Gaussian pixels. Keep subpixel samples there without building new
// effects in the draw loop. Zero is a lookup sentinel, never a blur effect.
private val ramp = floatArrayOf(0f, .16f, .32f, .48f, .64f, .8f, 1f, 1.2f, 1.4f, 1.6f, 1.8f, 2f)
private val radii = ramp.drop(1) + (3..GaussianLimit).map(Int::toFloat)

private fun workspaceBlurIndex(progress: Float): Int {
    if (!(progress > 0f)) return -1
    val px = GaussianLimit * workspaceBlurProgress(progress)
    if (px >= 2f) return ramp.lastIndex - 1 + (px.roundToInt() - 2)
    val index = ramp.binarySearch(px)
    if (index >= 0) return index - 1
    val upper = -index - 1
    return if (px - ramp[upper - 1] < ramp[upper] - px) upper - 2 else upper - 1
}

internal fun workspaceBlurRadius(progress: Float): Float = radii.getOrNull(workspaceBlurIndex(progress)) ?: 0f

private fun createKawaseTable(onFailure: (String) -> Unit): List<RenderEffect>? {
    // Match the launcher signature exactly, only after the normal Oplus
    // capability checks. Never switch algorithms halfway through a spring.
    var stage = "lookup"
    return try {
        val method = PlatformEffect::class.java.getMethod("createKawaseBlurEffect", java.lang.Float.TYPE)
        stage = "create"
        radii.map { radius ->
            val effect = method.invoke(null, radius * KawaseScale) as? PlatformEffect
            if (effect == null) {
                onFailure("create-null")
                return null
            }
            effect.asComposeRenderEffect()
        }
    } catch (error: ReflectiveOperationException) {
        onFailure("$stage-${(error.cause ?: error).javaClass.simpleName}")
        null
    } catch (_: SecurityException) {
        onFailure("$stage-SecurityException")
        null
    } catch (_: LinkageError) {
        onFailure("$stage-LinkageError")
        null
    }
}

internal typealias WorkspaceBlurLookup = (Float) -> RenderEffect?
private val noWorkspaceBlur: WorkspaceBlurLookup = { null }

private fun createWorkspaceBlur(native: Boolean, debug: Boolean, generation: Int): WorkspaceBlurLookup {
    val start = if (debug) System.nanoTime() else 0L
    var reason = if (native) "available" else "built-in"
    val kawase = if (native) createKawaseTable { reason = it } else null
    val table = kawase ?: radii.map { px -> BlurEffect(px, px, TileMode.Clamp) }
    if (debug) {
        val algorithm = if (kawase != null) "Kawase" else "Gaussian"
        val elapsedUs = (System.nanoTime() - start) / 1_000L
        Log.i(RenderLog, "workspaceBlurTable generation=$generation native=$native algorithm=$algorithm " +
            "entries=${table.size} setupUs=$elapsedUs kawase=$reason")
    }
    return { progress -> table.getOrNull(workspaceBlurIndex(progress)) }
}

/** Resolve one existing graphicsLayer's filter. No additional full-screen
 * layer, bitmaps, shader construction or reflection in the frame callback. */
@Composable
fun rememberCouiOpen17WorkspaceBlur(): (Float) -> RenderEffect? {
    if (!LocalCouiOpen17Effects.current.animationBlur) return noWorkspaceBlur
    return rememberWorkspaceTable()
}

// The folder surface and a held shortcut remain blurred when only transition
// blur is turned off. Native depth uses a 180-unit radius at full exposure.
@Composable
fun rememberCouiOpen17FolderBlur(): (Float) -> RenderEffect? {
    if (!LocalCouiOpen17Effects.current.backgroundBlur) return noWorkspaceBlur
    val table = rememberWorkspaceTable()
    return remember(table) { { p -> table((180f * p.coerceIn(0f, 1f)).toInt() / 260f) } }
}

@Composable
fun rememberCouiOpen17FocusBlur(): (Float) -> RenderEffect? {
    if (!LocalCouiOpen17Effects.current.backgroundBlur) return noWorkspaceBlur
    val table = rememberWorkspaceTable()
    // Fallback for independently moving objects without a shared capture.
    return remember(table) { { p -> table(p * shortcutBlurSigma(4f) / GaussianLimit) } }
}

@Composable
private fun rememberWorkspaceTable(): WorkspaceBlurLookup {
    val session = LocalCouiOpen17Render.current
    // The preview session is a process-wide fallback, not a window owner.
    if (session === BuiltinPreviewSession) return remember { createWorkspaceBlur(false, false, 0) }
    // Subscribe even on a cache hit, including a detach and rebind in one frame.
    val native = session.native
    val generation = session.generation
    val context = LocalContext.current
    return session.workspaceBlur {
        val debug = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        createWorkspaceBlur(native, debug, generation)
    }
}

/** Normal icon launch only. OplusLauncherRadiusWeightHelperV2 uses a
 * 3.0 icon weight and 2.7 window weight. The 1.25 radius correction is
 * specific to Smooth V2 and must not leak into a circular fallback. */
@Composable
fun rememberCouiOpen17WindowOutline(): ((Rect, Float, Float, Float) -> Outline?)? {
    val session = LocalCouiOpen17Render.current
    val native = session.native
    return remember(session, native) {
        val v2 = native && runCatching {
            Class.forName("com.oplus.view.OplusSmoothRoundedManager")
                .getMethod("isSmoothRadiusOn").invoke(null) == true
        }.getOrDefault(false)
        val outline: (Rect, Float, Float, Float) -> Outline? = { bounds, radius, windowPart, geometry ->
            val rect = RectF(bounds.left, bounds.top, bounds.right, bounds.bottom)
            val path = android.graphics.Path()
            val weight = 3f - .3f * geometry.coerceIn(0f, 1f)
            val adjusted = (radius + .25f * windowPart).coerceAtMost(minOf(bounds.width, bounds.height) * .5f)
            if (addWeightedSmoothRoundRect(path, rect, adjusted, weight) && !path.isEmpty) {
                Outline.Generic(path.asComposePath())
            } else null
        }
        if (v2) outline else null
    }
}
