package com.mi.couiopen17

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/** The three control points are relative to the resting menu centre. The fourth is (0, 0). */
internal data class PopupGravityPath(
    val start: Offset,
    val first: Offset,
    val second: Offset,
) {
    fun point(t: Float): Offset {
        // Keep the path spring's small overshoot. The C17 evaluator does not clamp t.
        if (t == 0f) return start
        if (t == 1f) return Offset.Zero
        val u = 1f - t
        return start * (u * u * u) + first * (3f * u * u * t) + second * (3f * u * t * t)
    }
}

/** PopupMenuDomain uses the original anchor edge, before the 8 dp placement outset. */
internal fun popupGravityPath(size: IntSize, anchorInMenu: Offset): PopupGravityPath {
    // Android Rect.centerX/Y truncate odd sizes. All gravity profile thresholds are physical px.
    val start = anchorInMenu - Offset((size.width / 2).toFloat(), (size.height / 2).toFloat())
    val chord = -start
    val length = chord.getDistance()
    if (length < 1f) return PopupGravityPath(start, start, Offset.Zero)
    val dx = abs(chord.x)
    val dy = abs(chord.y)
    val weight = ((length - 30f) / (400f - 30f)).coerceIn(0f, 1f)
    val gravity = 130f * weight * (min(dx, dy) / (max(dx, dy) + .0001f))
    // Orient the normal down the screen for menus on either side of the anchor.
    val normal = if (dx / length < .001f) Offset(0f, 1f)
        else Offset(-chord.y * sign(chord.x), dx) / length
    val sag = normal * gravity
    return PopupGravityPath(start, start + chord * .35f + sag, start + chord * .65f + sag)
}

/** COUIPopupTouchMotionAnimator.startPopupAnim, only when reversing an unfinished dismissal. */
internal fun popupReopenFromScratch(scale: Float, alpha: Float) = scale >= .60f && alpha <= .15f
