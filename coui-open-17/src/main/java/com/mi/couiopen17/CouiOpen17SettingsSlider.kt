package com.mi.couiopen17

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Visual override only. Coordinates follow the logical start and end, including in RTL.
 * [sections] is zero for continuous or dense sliders. */
fun interface CouiOpen17SliderPainter {
    fun DrawScope.paint(
        start: Float, end: Float, thumb: Float, sections: Int, growth: Float, enabled: Boolean, dark: Boolean,
    )
}

val LocalCouiOpen17SliderPainter = staticCompositionLocalOf<CouiOpen17SliderPainter?> { null }

/** One conversion for pointer input, accessibility and the position reported by the model. */
internal class SliderDomain(
    val range: ClosedFloatingPointRange<Float>,
    val steps: Int,
    val sectioned: Boolean = false,
) {
    private val low = range.start
    private val high = range.endInclusive
    // A pair of finite Float endpoints may have an infinite Float difference.
    private val length = high.toDouble() - low

    init {
        require(low.isFinite() && high.isFinite() && low < high) { "Expected finite, increasing slider bounds" }
        require(steps in 0 until Int.MAX_VALUE) { "The slider needs steps + 1 positive intervals" }
    }

    fun clamp(value: Float) = if (value.isNaN()) low else value.coerceIn(low, high)

    fun fraction(value: Float) = ((clamp(value).toDouble() - low) / length).toFloat()

    fun sample(position: Float): Float {
        if (position.isNaN() || position <= 0f) return low
        if (position >= 1f) return high
        val divisions = steps + 1
        val t = if (steps == 0 && !sectioned) position.toDouble()
        else (position * divisions).roundToInt().toDouble() / divisions
        return clamp((low + t * length).toFloat())
    }
}

/** Keep the endpoints fixed as the track grows from 20 to 28 dp. */
internal class SliderAxis(width: Float, cap: Float, private val rtl: Boolean) {
    private val inset = min(cap, width * .5f)
    val length = width - 2f * inset
    private fun physical(t: Float) = if (rtl) 1f - t else t
    fun x(t: Float) = inset + length * physical(t.coerceIn(0f, 1f))
    fun fraction(x: Float) = if (length > 0f) physical(((x - inset) / length).coerceIn(0f, 1f)) else .5f
}

private class SliderContact {
    var down by mutableStateOf(false)
    var dragging by mutableStateOf(false)
    var minimum by mutableStateOf(false)

    fun press() {
        down = true
        minimum = true
    }

    fun release() {
        down = false
        dragging = false
        // A short C17 tap still has to travel half of the track expansion.
    }
}

private class SliderModel(
    val current: Float,
    val change: (Float) -> Unit,
    val finish: (() -> Unit)?,
)

private fun Modifier.sliderInput(
    domain: SliderDomain,
    live: State<SliderModel>,
    contact: SliderContact,
    motion: CouiOpen17SliderMotion?,
    section: SectionSliderMotion?,
    light: SliderSpotlight?,
    rtl: Boolean,
    refreshHz: Float,
): Modifier = pointerInput(domain, contact, rtl, light, section) {
    val inset = 14.dp.toPx()
    awaitEachGesture {
        val start = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val axis = SliderAxis(size.width.toFloat(), inset, rtl)
        if (axis.length <= 0f || start.isConsumed) return@awaitEachGesture
        motion?.stopFling()
        val tracker = if (motion != null) VelocityTracker().apply {
            addPosition(start.uptimeMillis, start.position)
        } else null
        var lastMove = start.uptimeMillis
        var delivered = live.value.current
        var settled: Float? = null
        val down = axis.fraction(start.position.x)
        contact.press()
        val height = size.height
        try {
            light?.down(start.position, size.width, height)
            while (true) {
                // A second pointer cancels the gesture. Do not infer a release
                // from the last MOVE if the page or the control disappears.
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                if (change.id != start.id || change.isConsumed) break
                val delta = change.position - start.position
                if (!contact.dragging && delta.getDistance() > viewConfiguration.touchSlop) {
                    if (abs(delta.y) > abs(delta.x)) break
                    contact.dragging = true
                }
                val position = axis.fraction(change.position.x)
                if (contact.dragging) change.consume()
                if (change.pressed) {
                    tracker?.addPosition(change.uptimeMillis, change.position)
                    lastMove = change.uptimeMillis
                    light?.move(change.position)
                    if (!contact.dragging) continue
                    motion?.move(position, domain.steps, axis.length)
                }
                val next = when {
                    section == null || !contact.dragging -> domain.sample(position)
                    change.pressed -> domain.sample(section.drag(down, position, axis.length))
                    else -> domain.sample(section.finish(position))
                }
                if (next != delivered || (!contact.dragging && section == null)) {
                    live.value.change(next)
                    delivered = next
                }
                if (!change.pressed) {
                    if (contact.dragging) settled = domain.fraction(next)
                    // Only ordinary C17 sliders have physics. UP is not a
                    // movement sample. Do not fling from a stale pre-hold MOVE.
                    val path = if (settled != null && tracker != null && change.uptimeMillis - lastMove <= 100L) {
                        SliderFling.start(settled, tracker.calculateVelocity().x, axis.length, rtl, refreshHz)
                    } else null
                    if (motion != null && path != null) {
                        motion.startFling(path, domain, { live.value.change(it) }, { live.value.finish?.invoke() })
                    } else live.value.finish?.invoke()
                    break
                }
            }
        } finally {
            motion?.release(settled)
            section?.release(settled)
            light?.release()
            contact.release()
        }
    }
}

private val resizeCurve = CubicBezierEasing(.33f, 0f, .67f, 1f)
private const val ResizeStiffness = 157.914f // response .5 s

@Composable
private fun rememberTrackGrowth(contact: SliderContact, custom: Boolean): State<Float> {
    val expanded = contact.down || contact.minimum
    val amount = animateFloatAsState(
        if (expanded) 1f else 0f,
        if (custom) spring(.74f, 530f, .001f) else spring(1f, ResizeStiffness),
        label = "SeekBarTrackGrowth",
    )
    LaunchedEffect(contact, contact.minimum) {
        if (contact.minimum) {
            snapshotFlow { amount.value }.first { it >= .5f }
            contact.minimum = false
        }
    }
    return amount
}

@Composable
private fun sliderColor(color: Color, label: String) =
    animateColorAsState(color, tween(183, easing = resizeCurve), label = label)

@Composable
fun CouiOpen17SettingsSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    CouiOpen17SliderControl(value, onValueChange, modifier, enabled, valueRange, steps,
        onValueChangeFinished, sectioned = false)
}

@Composable
internal fun CouiOpen17SliderControl(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChangeFinished: (() -> Unit)?,
    sectioned: Boolean,
) {
    val domain = remember(valueRange, steps, sectioned) { SliderDomain(valueRange, steps, sectioned) }
    val current = domain.clamp(value)
    val live = rememberUpdatedState(SliderModel(current, onValueChange, onValueChangeFinished))
    val options = LocalCouiOpen17Options.current
    val dark = LocalCouiOpen17Dark.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val contact = remember(domain, enabled) { SliderContact() }
    val fraction = domain.fraction(current)
    val motion = if (sectioned) null else remember(domain, enabled, rtl) { CouiOpen17SliderMotion(fraction) }
    val section = if (sectioned) remember(domain, contact) { SectionSliderMotion(fraction, steps + 1) } else null
    if (motion != null) {
        SideEffect { motion.updateModel(fraction) }
        DisposableEffect(motion) { onDispose { motion.dispose() } }
    }
    if (section != null) {
        SideEffect { section.updateModel(fraction) }
        DisposableEffect(section) { onDispose { section.dispose() } }
    }

    val host = LocalView.current
    val refreshHz = remember(host) { host.display?.refreshRate ?: 120f }
    val painter = LocalCouiOpen17SliderPainter.current
    val textured = enabled && LocalCouiOpen17Effects.current.spotlight
    val light = if (enabled && painter == null) remember(host) { SliderSpotlight(host, dark) } else null
    if (light != null) {
        SideEffect { light.update(dark, textured) }
        DisposableEffect(light) { onDispose { light.cancel() } }
    }
    val growth by rememberTrackGrowth(contact, painter != null)
    val control = modifier.height(48.dp).semantics {
        progressBarRangeInfo = ProgressBarRangeInfo(current, valueRange, steps)
        if (!enabled) disabled() else setProgress { target ->
            if (!target.isFinite()) return@setProgress false
            val resolved = domain.sample(domain.fraction(target))
            motion?.stopFling()
            if (resolved == live.value.current) return@setProgress false
            live.value.change(resolved)
            live.value.finish?.invoke()
            true
        }
    }
    val gestures = if (!enabled) control else control.sliderInput(
        domain, live, contact, motion, section, light, rtl, refreshHz,
    )
    if (painter != null) {
        Canvas(gestures) {
            if (size.isEmpty()) return@Canvas
            val axis = SliderAxis(size.width, 14.dp.toPx(), rtl)
            val position = section?.fraction ?: checkNotNull(motion).fraction
            with(painter) {
                paint(axis.x(0f), axis.x(1f), axis.x(position), if (sectioned) steps + 1 else 0,
                    growth, enabled, dark)
            }
        }
        return
    }
    val thumbSize by animateFloatAsState(
        if (contact.down) 8f else 6f,
        spring(
            dampingRatio = if (contact.down) .7f else 1f,
            stiffness = ResizeStiffness,
        ),
        label = "SeekBarRadiusDp",
    )
    val texture by animateFloatAsState(
        if (contact.down && textured) 1f else 0f, stateMaskSpring, label = "SeekBarTexture",
    )
    val cover by animateFloatAsState(
        if (contact.down && textured) 0f else 1f,
        if (contact.down) spring(1f, ResizeStiffness, .001f) else stateMaskSpring,
        label = "SeekBarCover",
    )

    val palette = CouiOpen17Theme.colorScheme
    val background by sliderColor(if (dark) Color(0x33FFFFFF) else Color(0x1F000000), "SeekBarTrack")
    val progress by sliderColor(when {
        enabled -> palette.primary
        options.monet -> palette.disabledPrimarySlider
        else -> disabledSliderProgress(palette.primary, dark)
    }, "SeekBarProgress")
    val handle by sliderColor(when {
        options.monet -> if (enabled) palette.onPrimary else palette.disabledOnPrimary
        enabled -> Color.White
        dark -> Color(0x29FFFFFF)
        else -> Color(0x8AFFFFFF)
    }, "SeekBarHandle")
    val density = LocalDensity.current
    val thumb = remember(density, dark) {
        val shade = when {
            dark -> 0x40000000
            else -> 0x1A000000
        }
        with(density) { SliderThumbPainter(4.dp.roundToPx().toFloat(), 2.dp.toPx(), shade) }
    }

    Canvas(gestures) {
        if (size.isEmpty()) return@Canvas
        val axis = SliderAxis(size.width, 14.dp.toPx(), rtl)
        val position = section?.fraction ?: checkNotNull(motion).fraction
        val x = axis.x(position)
        val y = center.y
        val trackRadius = min(size.width * .5f, (10f + 4f * growth.coerceIn(0f, 1f)).dp.toPx())
        val first = axis.x(0f)
        val last = axis.x(1f)
        capsule(first, last, trackRadius, background)
        capsule(first, x, min(trackRadius, 10.dp.toPx()), progress)
        val thumbRadius = min(thumbSize.dp.toPx(), trackRadius)
        if (sectioned) drawSectionMarks(axis, steps + 1, position, thumbRadius, enabled, dark)
        val canvas = drawContext.canvas.nativeCanvas
        thumb.draw(canvas, x, y, thumbRadius, handle.toArgb(),
            enabled, if (textured) texture else 0f, cover)
        light?.draw(canvas, min(first, last) - trackRadius, maxOf(first, last) + trackRadius, y, trackRadius)
    }
}

private fun DrawScope.capsule(start: Float, end: Float, radius: Float, paint: Color) {
    val diameter = radius * 2f
    drawRoundRect(
        paint,
        topLeft = Offset(min(start, end) - radius, center.y - radius),
        size = Size(abs(end - start) + diameter, diameter),
        cornerRadius = CornerRadius(radius),
    )
}

internal fun disabledSliderProgress(primary: Color, dark: Boolean): Color {
    val warm = dark && (primary == CouiOpen17AccentPreset.Yellow.accent(true).primary ||
        primary == CouiOpen17AccentPreset.Orange.accent(true).primary)
    return primary.copy(alpha = (if (warm) 102 else 77) / 255f)
}
