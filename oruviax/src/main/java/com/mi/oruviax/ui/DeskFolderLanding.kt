package com.mi.oruviax.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** The current workspace owns a single, accepted folder drop. Rollback,
 * multi-selection, and drops on a child keep their own animation paths. */
internal fun DeskDrag.landsAsFolder(desk: DeskEditor): Boolean {
    if (returning || items.size != 1 || !head.folder || destination == null ||
        fromFolder != null || hover != null || desk.folder != null || desk.focus != null) return false
    val target = desk.item(head.id) ?: return false
    return target.folder && target.w == head.w && target.h == head.h && target.x >= 0 && target.y >= 0
}

internal object DeskFolderLanding {
    // DragLayer takes max(move duration, ItemDrag.scaleDuration). Both the
    // 517 ms icon and 300 ms widget paths therefore start scaling immediately.
    private const val shrink = .179f
    private const val restore = .453f
    const val duration = shrink + restore
    private val compactMove = CubicBezierEasing(.3f, 0f, .1f, 1f)
    private val phoneOut = ScaleCurve(36.0, 1.0)
    private val phoneBack = ScaleCurve(30.0, .5)
    private val largeOut = ScaleCurve(50.66, .9)
    private val largeBack = ScaleCurve(39.43, .5)

    fun translation(seconds: Float, small: Boolean): Float {
        val t = (seconds / duration).coerceIn(0f, 1f)
        if (small) return compactMove.transform(t)
        // Workspace.animateWidgetDrop uses DecelerateInterpolator(1.5).
        val u = 1f - t
        return 1f - u * u * u
    }

    fun extent(seconds: Float, start: Offset, natural: Size, end: Offset, tablet: Boolean): Offset {
        if (seconds <= 0f) return start
        if (seconds >= duration) return end
        // The absolute 0.9 scale is measured around the drag view's centre.
        val middle = Offset(natural.width, natural.height) * .9f
        return if (seconds < shrink) {
            val curve = if (tablet) largeOut else phoneOut
            start + (middle - start) * curve(seconds / shrink)
        } else {
            val curve = if (tablet) largeBack else phoneBack
            middle + (end - middle) * curve((seconds - shrink) / restore)
        }
    }

    // OSpringInterpolator normalizes at t=1 and keeps the return overshoot.
    private class ScaleCurve(stiffness: Double, damping: Double) {
        private val decay = damping * sqrt(stiffness)
        private val frequency = sqrt(stiffness * (1.0 - damping * damping))
        private val end = response(1.0)

        private fun response(t: Double): Float {
            val s = if (frequency == 0.0) t else sin(frequency * t) / frequency
            return (1.0 - exp(-decay * t) * (cos(frequency * t) + decay * s)).toFloat()
        }

        operator fun invoke(t: Float) = response(t.toDouble()) / end
    }
}
