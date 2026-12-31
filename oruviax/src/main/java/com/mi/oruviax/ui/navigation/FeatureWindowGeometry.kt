package com.mi.oruviax.ui.navigation

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.navigationevent.NavigationEvent
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign
import kotlin.math.sqrt

// OplusLauncher 17.0.2.301, normal phone icon profiles z8a / y8a.
// The speed setting can be "0-..." on an older installation.
internal fun featureSpeedLevel(value: String?): Int =
    value?.substringBefore('-')?.toIntOrNull()?.coerceIn(0, 1) ?: 1

internal data class FeatureSprings(
    val geometry: Float,
    val damping: Float,
    val radius: Float,
    val source: Float,
    val sourceBlur: Float,
)

internal fun featureSprings(level: Int, closing: Boolean): FeatureSprings = when {
    closing && level == 0 -> FeatureSprings(250f, .84f, 400f, 300f, 300f)
    closing -> FeatureSprings(160f, .84f, 300f, 200f, 200f)
    level == 0 -> FeatureSprings(420f, 1.04f, 400f, 420f, 300f)
    else -> FeatureSprings(420f, 1.12f, 400f, 420f, 300f)
}

private fun mix(start: Float, end: Float, t: Float) = start + (end - start) * t

// Ease only lateral travel to rest. Match the original position and slope at
// the join, including a return committed before the icon has fully opened.
private fun landingX(progress: Float, start: Float): Float {
    if (progress <= 0f) return 0f
    val join = minOf(.02f, start)
    if (progress >= join) return progress
    val t = progress / join
    return progress * t * (2f - t)
}

// Equivalent to OSpringInterpolator.getOriginInterpolation for the two
// overdamped, zero-velocity curves used by hm5.d. Use negative roots rather
// than multiplying cosh by a vanishing exponential.
private class BackCurve(stiffness: Double, damping: Double) {
    private val omega = sqrt(stiffness)
    private val beta = sqrt(damping * damping - 1) * omega
    private val slow = -omega * damping + beta
    private val fast = -omega * damping - beta
    private fun response(t: Double): Float =
        (1.0 + (fast * exp(slow * t) - slow * exp(fast * t)) / (2 * beta)).toFloat()
    private val end = response(1.0)
    operator fun invoke(t: Float) = response(t.coerceIn(0f, 1f).toDouble()) / end
}

private val backHorizontal = BackCurve(100.0, 4.0)
private val backVertical = BackCurve(50.0, 5.0)

internal data class FeatureBackFrame(val scale: Float, val left: Float, val top: Float) {
    fun transform(rect: Rect) = Rect(
        left + scale * rect.left, top + scale * rect.top,
        left + scale * rect.right, top + scale * rect.bottom,
    )

    fun towards(other: FeatureBackFrame, fraction: Float) = FeatureBackFrame(
        mix(scale, other.scale, fraction),
        mix(left, other.left, fraction),
        mix(top, other.top, fraction),
    )

    companion object {
        val Identity = FeatureBackFrame(1f, 0f, 0f)
    }
}

/**
 * PredictBackAnimParam starts closing from the last screen rectangle. Keep the
 * page crop/alpha/radius channels on their original spring, but project that
 * crop onto the committed window. The crop's aspect ratio is already animated.
 * Relaxing a separate scale spring here would expand the page on release.
 */
internal class FeatureBackCommit(
    private val start: Rect,
    private val viewport: Size,
    private val startProgress: Float,
) {
    fun transform(current: Size, crop: Rect, icon: Rect, progress: Float): FeatureBackFrame {
        if (progress <= 0f || startProgress <= 0f) return FeatureBackFrame.Identity
        val t = (progress / startProgress).coerceIn(0f, 1f)
        val xScale = current.width / viewport.width
        val yScale = current.height / viewport.height
        val width = mix(icon.width, start.width * xScale, t)
        val scale = width / crop.width
        val horizontal = landingX(progress, startProgress).coerceAtMost(startProgress) / startProgress
        return FeatureBackFrame(
            scale,
            mix(icon.center.x, start.center.x * xScale, horizontal) - scale * crop.center.x,
            mix(icon.top, start.top * yScale, t) - scale * crop.top,
        )
    }
}

internal fun featureBackScale(progress: Float, minimum: Float = .4f): Float =
    mix(1f, minimum, backHorizontal(progress))

// LauncherBackAnimationController uses the interrupted window's width here.
internal fun featureBackMinimum(windowWidth: Float, viewportWidth: Float) =
    if (windowWidth < viewportWidth * .4f) .7f else .4f

internal fun featureBackFrame(
    viewport: Size,
    progress: Float,
    edge: Int,
    deltaY: Float,
    marginPx: Float,
    minimum: Float = .4f,
): FeatureBackFrame {
    val t = backHorizontal(progress)
    val scale = mix(1f, minimum, t)
    val direction = when (edge) {
        NavigationEvent.EDGE_LEFT -> 1f
        NavigationEvent.EDGE_RIGHT -> -1f
        else -> 0f
    }
    val vertical = backVertical(abs(deltaY) / (viewport.height * .5f).coerceAtLeast(1f))
    val centerTop = viewport.height * (1f - scale) * .5f
    return FeatureBackFrame(
        scale,
        viewport.width * .5f * (1f - scale + direction * t),
        centerTop + sign(deltaY) * vertical * (centerTop - marginPx * vertical),
    )
}

internal fun featureAlpha(progress: Float, closing: Boolean): Float {
    // k01.c: close uses the remaining physical progress. y8a.x is only
    // for the page-indicator branch (n79.F), not a regular launcher icon.
    val start = if (closing) .3f else .2f
    return ((progress - start) / .3f).coerceIn(0f, 1f)
}

/** A light behind the page can finish fading after the artwork hands off.
 * The closing spring overshoots zero. Keep full intensity through that bounce. */
internal fun featureIconGlow(progress: Float): Float {
    return smoothFade((progress / .8f).coerceIn(0f, 1f))
}

// The closing spring crosses zero before bouncing. Its remaining energy
// decreases monotonically, so the grid takes over the halo only once.
internal fun featureGridGlow(progress: Float, velocity: Float, stiffness: Float): Float {
    val end = .006f
    if (abs(progress) >= end) return 0f
    val distance = sqrt(progress * progress + velocity * velocity / stiffness)
    return smoothFade((distance / end).coerceAtMost(1f))
}

private fun smoothFade(t: Float): Float {
    return 1f - t * t * (3f - 2f * t)
}

/** Bounce the size and top on return, without swinging past the cell sideways. */
internal fun featureFrame(origin: Rect, viewport: Size, progress: Float, returnStart: Float? = null): Rect {
    val t = progress.coerceIn(-.012f, 1f)
    val w = mix(origin.width, viewport.width, t).coerceAtLeast(1f)
    val ratio = mix(origin.height / origin.width, viewport.height / viewport.width, t)
    val horizontal = if (returnStart == null) t else landingX(t, returnStart)
    val x = mix(origin.center.x, viewport.width * .5f, horizontal) - .5f * w
    val y = mix(origin.top, 0f, t)
    return Rect(x, y, x + w, y + (w * ratio).coerceAtLeast(1f))
}
