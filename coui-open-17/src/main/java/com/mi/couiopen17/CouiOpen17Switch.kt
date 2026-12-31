// Adapted from MiToverG422/ONextBox (ee2d691), ui/common/ColorOsSwitch.kt
package com.mi.couiopen17

import android.graphics.Paint
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
internal fun CouiOpen17Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean? = null,
    onPressStateChange: (Boolean) -> Unit = {},
) {
    val currentOnCheckedChange by rememberUpdatedState(onCheckedChange)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()
    val easing = remember { CubicBezierEasing(0.3f, 0f, 0.1f, 1f) }
    val colorScheme = CouiOpen17Theme.colorScheme
    val darkTheme = LocalCouiOpen17Dark.current

    val position = remember { Animatable(if (checked) 1f else 0f) }
    val density = LocalDensity.current
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    // Settings reads the thumb diameter as a pixel offset (truncate), but
    // reads each inset and the track width as pixel sizes (round).
    val diameter = with(density) { ThumbSize.toPx().toInt().coerceAtLeast(1) }
    val startPx = with(density) { ThumbStartOffset.roundToPx().toFloat() }
    val endPx = with(density) { TrackWidth.roundToPx() - diameter - startPx }.coerceAtLeast(startPx + 1f)
    val travel = endPx - startPx
    val currentChecked by rememberUpdatedState(checked)
    val canDrag = enabled && onCheckedChange != null && loading == null
    // Replacing the controlled value, disabling the switch or changing geometry
    // also discards an uncommitted release from the previous interaction.
    var gesture by remember(checked, canDrag, travel, direction) { mutableStateOf<SwitchGesture?>(null) }
    val dragModifier = if (canDrag) {
        Modifier.pointerInput(travel, direction, checked) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (gesture is SwitchGesture.Attach || position.isRunning) return@awaitEachGesture
                val start = position.value
                val tracker = VelocityTracker()
                tracker.addPosition(down.uptimeMillis, down.position)
                var maxDistance = 0f
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed) break
                        val delta = change.position - down.position
                        tracker.addPosition(change.uptimeMillis, change.position)
                        if (!change.pressed) {
                            if (gesture is SwitchGesture.Drag) {
                                change.consume()
                                val velocity = tracker.calculateVelocity().x
                                val next = switchAttachTarget(position.value, direction < 0f, maxDistance, velocity)
                                gesture = SwitchGesture.Attach(next, velocity * direction)
                            }
                            break
                        }
                        if (gesture !is SwitchGesture.Drag) {
                            if (delta.getDistance() <= viewConfiguration.touchSlop) continue
                            if (abs(delta.y) > abs(delta.x)) break
                        }
                        // Count the full distance from DOWN, including the slop that won the gesture.
                        maxDistance = maxOf(maxDistance, abs(delta.x))
                        gesture = SwitchGesture.Drag((start + delta.x * direction / travel).coerceIn(0f, 1f))
                        change.consume()
                    }
                } finally {
                    // A second pointer, parent cancellation or disposal cannot commit a new value.
                    if (gesture is SwitchGesture.Drag) gesture = SwitchGesture.Attach(currentChecked, 0f)
                }
            }
        }
    } else Modifier
    val motion = gesture
    val drag = motion as? SwitchGesture.Drag
    val release = motion as? SwitchGesture.Attach
    LaunchedEffect(drag != null, release, checked, canDrag, travel, direction) {
        val target = if (release?.checked ?: checked) 1f else 0f
        val threshold = .1f / travel
        if (drag != null && enabled) {
            // Retarget the same Animatable without cancelling this effect on every
            // MOVE. The next animation inherits the current frame time and velocity.
            val follow = spring<Float>(dampingRatio = 1f, stiffness = 438.65f, visibilityThreshold = threshold)
            snapshotFlow { (gesture as? SwitchGesture.Drag)?.target }.collect { next ->
                if (next != null) launch { position.animateTo(next, follow) }
            }
            return@LaunchedEffect
        }
        if (position.value != target || position.velocity != 0f) {
            val attach = release
            val velocity = when {
                attach == null -> position.velocity
                abs(position.value - target) * travel < 1f -> 0f
                else -> attach.velocityPx.coerceIn(-SwitchFlingVelocity, SwitchFlingVelocity) / travel
            }
            position.animateTo(
                target,
                spring(
                    dampingRatio = if (attach == null) .7f else .8f,
                    stiffness = 246.74f,
                    visibilityThreshold = threshold,
                ),
                initialVelocity = velocity,
            )
        }
        if (gesture === motion) {
            gesture = null
            // COUISwitch's spring observer commits only when the attach animation is idle.
            // If the owner declines the update the next effect restores the checked stop.
            if (release != null && release.checked != currentChecked) {
                currentOnCheckedChange?.invoke(release.checked)
            }
        }
    }
    // COUISwitch clamps the palette interpolation but lets the thumb spring overshoot.
    val visualProgress = position.value.coerceIn(0f, 1f)
    val offset = startPx + travel * position.value
    val extraWidth = if (gesture == null) diameter * switchStretch(position.value) else 0f
    // COUISwitch draws a Paint shadow in raw pixels, including at fractional positions.
    val thumbPaint = remember(enabled) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            if (enabled) setShadowLayer(8f, 0f, 4f, 0x19000000)
        }
    }
    val uncheckedTrack = when {
        LocalCouiOpen17Options.current.monet -> if (enabled) colorScheme.secondary else colorScheme.disabledSecondary
        else -> switchOffTrackColor(darkTheme, enabled)
    }
    val checkedTrack = if (enabled) colorScheme.primary else colorScheme.disabledPrimary
    val trackColor = Color(
        red = uncheckedTrack.red + (checkedTrack.red - uncheckedTrack.red) * visualProgress,
        green = uncheckedTrack.green + (checkedTrack.green - uncheckedTrack.green) * visualProgress,
        blue = uncheckedTrack.blue + (checkedTrack.blue - uncheckedTrack.blue) * visualProgress,
        alpha = uncheckedTrack.alpha + (checkedTrack.alpha - uncheckedTrack.alpha) * visualProgress,
    )
    val thumbColor by animateColorAsState(
        targetValue = couiOpen17SwitchThumbColor(
            monet = LocalCouiOpen17Options.current.monet,
            checked = checked,
            enabled = enabled,
            darkTheme = darkTheme,
            onPrimary = colorScheme.onPrimary,
            onSurface = colorScheme.onSurfaceVariantSummary,
        ),
        animationSpec = tween(durationMillis = 450, easing = easing),
        label = "couiOpen17SwitchThumbColor",
    )
    val pressed = enabled && (isPressed || drag != null)
    val currentOnPressStateChange by rememberUpdatedState(onPressStateChange)
    SideEffect { currentOnPressStateChange(pressed) }
    DisposableEffect(Unit) {
        onDispose { currentOnPressStateChange(false) }
    }
    // Settings .301 COUISwitch.updateShouldDrawSpotlight always sets false.
    // Both masks stay on the track and leave the thumb and its shadow untouched.
    val hover by animateFloatAsState(
        if (enabled && isHovered) 1f else 0f, stateMaskSpring, label = "couiSwitchHover",
    )
    val press by animateFloatAsState(
        if (pressed) 1f else 0f, stateMaskSpring, label = "couiSwitchPress",
    )

    // Stock focus outlines use the text variant (e.g. #665C9DFF for night blue).
    val focusColor = if (LocalCouiOpen17Options.current.monet) colorScheme.primary else colorScheme.onTertiaryContainer
    val focus by animateFloatAsState(
        if (enabled && isFocused) 1f else 0f, stateMaskSpring, label = "couiSwitchFocus",
    )
    val toggleModifier = onCheckedChange?.let { update ->
        Modifier.toggleable(
            value = checked,
            interactionSource = interactionSource,
            indication = null,
            role = Role.Switch,
            onValueChange = { if (gesture !is SwitchGesture.Attach && loading != true) update(it) },
            enabled = enabled,
        )
    } ?: Modifier.semantics {
        toggleableState = ToggleableState(checked)
        role = Role.Switch
        if (!enabled) disabled()
    }

    val spinner = if (loading == true) rememberSwitchSpinner() else null
    Box(
        modifier = modifier
            .wrapContentSize(Alignment.Center)
            .size(TrackWidth, TrackHeight)
            .drawBehind {
                val radius = size.height / 2f
                // COUIStrokeDrawable TYPE_OUTER responds to focus, not touch or blur.
                // Its centered stroke is 2x the pixel offset, with the inner half clipped.
                if (enabled && focus > 0f) {
                    val stroke = 3.dp.toPx().toInt().toFloat()
                    val half = stroke / 2f
                    drawRoundRect(
                        color = focusColor.copy(alpha = .4f).maskAt(focus),
                        topLeft = Offset(-half, -half),
                        size = Size(size.width + stroke, size.height + stroke),
                        cornerRadius = CornerRadius(radius + half),
                        style = Stroke(stroke),
                    )
                }
                var tint = trackColor
                if (enabled && hover > 0f) tint = couiOpen17HoverColor(darkTheme).maskAt(hover).compositeOver(tint)
                if (enabled && press > 0f) tint = couiOpen17PressColor(darkTheme).maskAt(press).compositeOver(tint)
                drawRoundRect(tint, cornerRadius = CornerRadius(radius))

                // The physical right edge stretches in both layout directions.
                val left = if (direction < 0) size.width - diameter - offset else offset
                val top = (size.height - diameter) / 2f
                thumbPaint.color = thumbColor.toArgb()
                val center = Offset(left + (diameter + extraWidth) / 2f, size.height / 2f)
                val thumbScale = spinner?.thumb?.value ?: 1f
                if (thumbScale > 0f) {
                    scale(thumbScale, center) {
                        drawContext.canvas.nativeCanvas.drawRoundRect(
                            left, top, left + diameter + extraWidth, top + diameter,
                            diameter / 2f, diameter / 2f, thumbPaint,
                        )
                    }
                }
                if (spinner != null) {
                    val alpha = spinner.progress.value
                    val extent = diameter * (.5f + .5f * alpha)
                    val radius = extent * .4f
                    rotate(90f + spinner.rotation.value, center) {
                        drawArc(
                            brush = Brush.sweepGradient(
                                .16f to Color.White.copy(alpha = 0f), 1f to Color.White, center = center,
                            ),
                            startAngle = 60f, sweepAngle = 300f, useCenter = false,
                            topLeft = center - Offset(radius, radius),
                            size = Size(2f * radius, 2f * radius),
                            alpha = alpha, style = Stroke(width = extent * .2f),
                        )
                        drawCircle(Color.White, extent * .1f, center + Offset(radius, 0f), alpha)
                    }
                }
            }
            .hoverable(interactionSource = interactionSource, enabled = enabled)
            .then(toggleModifier)
            .then(dragModifier),
    )
}

private class SwitchSpinner(val rotation: androidx.compose.runtime.State<Float>) {
    val thumb = Animatable(1f)
    val progress = Animatable(0f)
}

@Composable
private fun rememberSwitchSpinner(): SwitchSpinner {
    val rotation = rememberInfiniteTransition(label = "switchLoading").animateFloat(
        0f, 360f, infiniteRepeatable(tween(800, easing = LinearEasing)), label = "rotation",
    )
    val spinner = remember(rotation) { SwitchSpinner(rotation) }
    LaunchedEffect(spinner) {
        val easing = CubicBezierEasing(.3f, 0f, .1f, 1f)
        launch { spinner.thumb.animateTo(0f, tween(433, easing = easing)) }
        spinner.progress.animateTo(1f, tween(550, easing = easing))
    }
    return spinner
}

internal fun couiOpen17SwitchThumbColor(
    monet: Boolean,
    checked: Boolean,
    enabled: Boolean,
    darkTheme: Boolean,
    onPrimary: Color,
    onSurface: Color,
): Color {
    if (!monet) return when {
        enabled -> Color.White
        darkTheme -> Color(0x29FFFFFF)
        else -> Color(0x8AFFFFFF)
    }
    val color = if (checked) onPrimary else onSurface
    return if (enabled) color else color.copy(alpha = color.alpha * .38f)
}

private val TrackWidth = 44.dp
private val TrackHeight = 24.dp
private val ThumbSize = 18.dp
private val ThumbStartOffset = 3.dp

private sealed interface SwitchGesture {
    data class Drag(val target: Float) : SwitchGesture
    data class Attach(val checked: Boolean, val velocityPx: Float) : SwitchGesture
}

private const val SwitchFlingVelocity = 1000f

// .301 COUISpringDragHelper: closest physical stop first (left wins a tie),
// then the neighbour in the velocity direction if both raw-pixel gates passed.
internal fun switchAttachTarget(progress: Float, rtl: Boolean, distancePx: Float, velocityPx: Float): Boolean {
    val right = if (distancePx >= 4f && abs(velocityPx) >= SwitchFlingVelocity) {
        velocityPx > 0f
    } else {
        (if (rtl) 1f - progress else progress) > .5f
    }
    return right != rtl
}

// COUISwitch uses raw opening progress, including the slight compression on rebound.
internal fun switchStretch(progress: Float): Float {
    val peak = 133f / 383f
    return .3f * if (progress < peak) progress / peak else (1f - progress) / (1f - peak)
}

internal fun switchOffTrackColor(dark: Boolean, enabled: Boolean): Color = when {
    enabled -> if (dark) Color(0x40FFFFFF) else Color(0x29000000)
    dark -> Color(0x26FFFFFF)
    else -> Color(0x14000000)
}
