package com.mi.oruviax.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.mi.couiopen17.CouiOpen17Theme
import com.mi.couiopen17.rememberCouiOpen17IconContour
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

// ItemResizeFrame.w() anchors the hit box to the padded bottom-end corner.
internal val deskHandlePaddingX = 10.dp
internal val deskHandlePaddingY = 16.dp
internal fun deskHandleSize(w: Int, h: Int): Dp = if (w == 1 && h == 1) 32.dp else 46.dp

internal fun deskResizeHandleBounds(plate: Rect, w: Int, h: Int, rtl: Boolean, density: Float): Rect {
    val hot = (deskHandleSize(w, h).value * density).roundToInt().toFloat()
    val dx = (deskHandlePaddingX.value * density).roundToInt()
    val bottom = plate.bottom + (deskHandlePaddingY.value * density).roundToInt()
    val left = if (rtl) plate.left - dx else plate.right + dx - hot
    return Rect(left, bottom - hot, left + hot, bottom)
}

// All horizontal distances below are logical, positive towards the end.
internal fun DeskMetrics.allowedResize(item: DeskItem, delta: Offset): Offset {
    val x = if (item.w == 2) delta.x.coerceAtMost(0f)
        else if (item.x + item.w == columns) 0f else delta.x.coerceAtLeast(0f)
    val y = if (item.h == 2) delta.y.coerceAtMost(0f) else delta.y.coerceAtLeast(0f)
    return Offset(x, y)
}

// ItemResizeFrame.adjustFingerDragRatio. The 120 limit is raw pixels.
internal fun deskFingerDelta(delta: Float, allowed: Boolean): Float {
    val px = delta.toInt().toFloat()
    if (allowed) return (px / 2f).toInt().toFloat()
    return sign(px) * ((1f - 1f / (1f + abs(px) * .12f / 120f)) * 120f).toInt()
}

internal fun deskResizeVelocity(speed: Velocity) = Offset(
    abs(speed.x).coerceAtMost(10000f) / 150f,
    abs(speed.y).coerceAtMost(10000f) / 150f,
)

internal fun DeskMetrics.extent(item: DeskItem) = Offset(
    if (item.w == 2) w2 else side, side + cell.height * (item.h - 1),
)

// ResizeFrameAnimManager keeps the hand, the snapped bounds and the
// drawable switch on separate clocks. The grid only commits a span on UP.
internal class DeskResizeMotion(initial: Offset) {
    private val finger = DeskSpring(Offset.Zero)
    private var fingerTarget = Offset.Zero
    private val extent = DeskSpring(initial)
    private var previous: DeskResize? = null
    private var goal = initial
    private var returning = false
    private var switching = false
    fun restingAt(target: Offset) = previous == null && size == target && extent.velocity == Offset.Zero
    val size get() = extent.value

    fun step(
        grid: DeskMetrics, item: DeskItem, session: DeskResize?, raw: Offset, dt: Float,
        preview: ((Offset) -> DeskItem)? = null,
    ): Boolean {
        val release = previous?.releaseVelocity ?: Offset.Zero
        if (session !== previous) {
            val old = previous
            returning = session == null && old != null && (!old.released || !switching && grid.extent(item) == goal)
            if (returning) extent.velocity = Offset.Zero
            previous = session
            finger.snap(Offset.Zero)
            fingerTarget = Offset.Zero
        }

        var shown = item
        if (session != null) {
            val input = raw - session.origin
            if (dt <= 0f) finger.snap(input) else {
                // A new endpoint arrives between display frames.
                val split = input != fingerTarget
                if (split) finger.advance(fingerTarget, dt / 2, .1f, .2f, resize = true)
                finger.advance(input, if (split) dt / 2 else dt, .1f, .2f, resize = true)
            }
            fingerTarget = input
            val delta = finger.value
            if (input != Offset.Zero || session.filtered != null) session.filtered = delta
            shown = preview?.invoke(delta) ?: item
        }

        val target = grid.extent(shown)
        if (target != goal) {
            // Releasing a running switch must not restart it or discard its velocity.
            if (!returning) {
                val velocity = session?.releaseVelocity ?: release
                if (!switching) extent.velocity = Offset(
                    sign(target.x - size.x) * velocity.x, sign(target.y - size.y) * velocity.y,
                )
            }
            switching = true
            goal = target
        }
        if (session != null) {
            session.switching = switching
            if (!switching) {
                val delta = finger.value
                val allowed = grid.allowedResize(session.anchor, delta)
                val dx = deskFingerDelta(delta.x, allowed.x != 0f)
                val dy = deskFingerDelta(delta.y, allowed.y != 0f)
                extent.snap(Offset((goal.x + dx).coerceIn(grid.side * .5f, grid.w2 + 120f),
                    (goal.y + dy).coerceIn(grid.side * .5f, grid.side + grid.cell.height + 120f)))
                return finger.value == fingerTarget && finger.velocity == Offset.Zero
            }
        }

        // The finger can retarget a running block animation, but cannot add
        // rubber-band displacement to its end point.
        if (dt <= 0f) extent.snap(goal)
        else if (returning) extent.advance(goal, dt, .45f, 0f, resize = true)
        else extent.advance(goal, dt, .35f, .2f, resize = true)
        if (size != goal || extent.velocity != Offset.Zero) return false
        if (switching && session != null) {
            session.anchor = shown
            session.region = shown
            session.origin = raw
            session.filtered = Offset.Zero
            session.switching = false
            finger.snap(Offset.Zero)
            fingerTarget = Offset.Zero
        }
        switching = false
        returning = false
        return true
    }
}

@Composable
internal fun deskPlateFrame(desk: DeskEditor, grid: DeskMetrics, item: DeskItem, session: DeskResize?): DeskPlateFrame {
    val motion = remember(grid) { DeskResizeMotion(grid.extent(item)) }
    val density = LocalDensity.current.density
    val style = LocalDeskStyle.current
    val visual = remember(grid, style, density) { DeskResizeVisual(grid, style, density, item) }
    val haptic = LocalHapticFeedback.current
    // Preserve velocity and the clock across a span change. Menu actions
    // without a running gesture still retarget from the previous size.
    val resting = if (session == null) grid.extent(item) else Offset.Zero
    LaunchedEffect(motion, visual, session, resting) {
        if (session == null && motion.restingAt(resting) && !visual.frame.changing) return@LaunchedEffect
        var shown = item
        val preview = session?.let { active ->
            { filtered: Offset ->
                val old = active.span
                desk.previewResize(active, filtered)
                if (old != active.span) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                shown = desk.preview?.items?.firstOrNull { it.id == active.item.id } ?: active.item
                shown
            }
        }
        var previous = 0L
        while (true) {
            val now = withFrameNanos { it }
            if (session != null && desk.resize !== session) break
            val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
            val elapsed = if (previous == 0L) 1f / 120f else (now - previous) * 1e-9f
            val dt = if (scale > 0f) (elapsed / scale).coerceAtMost(.1f) else 0f
            previous = now
            val raw = session?.delta ?: Offset.Zero
            val settled = motion.step(grid, item, session, raw, dt, preview)
            visual.step(shown, motion.size, dt)
            if (!settled || visual.frame.blend < 1f || (session == null && visual.frame.changing)) continue
            if (session == null) break
            snapshotFlow { session.delta }.first { it != raw }
            previous = 0L
        }
    }
    return visual.frame
}

// The two cell dimensions are pitches, including any gap between neighbours.
// Derive every preview from the original span so reversing the drag is lossless.
internal fun deskResizeSpan(w: Int, h: Int, delta: Offset, cell: Size, velocity: Velocity): Pair<Int, Int> {
    if (cell == Size.Unspecified || delta == Offset.Unspecified ||
        cell.width <= 0f || cell.height <= 0f || !cell.width.isFinite() || !cell.height.isFinite() ||
        !delta.x.isFinite() || !delta.y.isFinite()
    ) return w to h

    // ItemResizeFrame.d excludes blocked axes before evaluating distance/angle.
    val x = if (w == 1) delta.x.coerceAtLeast(0f) else delta.x.coerceAtMost(0f)
    val y = if (h == 1) delta.y.coerceAtLeast(0f) else delta.y.coerceAtMost(0f)
    val fling = abs(velocity.x) > 1000f || abs(velocity.y) > 1000f
    val pitch = (cell.width + cell.height) * .5f
    val threshold = pitch * if (fling) .33f else .5f
    if (x * x + y * y <= threshold * threshold) return w to h

    // AngleRange: horizontal up to 22.5°, diagonal until 67.5°, then vertical.
    val tangent = .41421356f
    val horizontal = abs(x) > abs(y) * tangent
    val vertical = abs(y) > abs(x) * tangent
    val newW = if (horizontal) (if (x > 0) 2 else 1) else w
    val newH = if (vertical) (if (y > 0) 2 else 1) else h
    return newW to newH
}

// Mix the two profile radii continuously as a plate grows along its shorter axis.
internal fun DeskStyle.plateRadius(size: Size, base: Float): Float {
    if (corner > 0) return minOf(size.minDimension, base) / 2f
    val growth = (size.minDimension / base - 1f).coerceIn(0f, 1f)
    val radius = radiusFor(1, 1) + (radiusFor(2, 2) - radiusFor(1, 1)) * growth
    return minOf(size.minDimension, base) * radius / iconDp
}

/** UXDesign's 292 mask is a cubic superellipse. Extend its tangents for non-square icons. */
internal fun Path.deskSquircle(size: Size, outset: Float = 0f, radius: Float = size.minDimension * .5f) {
    rewind()
    val l = -outset
    val t = -outset
    val r = size.width + outset
    val b = size.height + outset
    val k = (radius + outset) / 75f
    val d = 75f * k
    val a = 16.9922f * k
    val h = 31.4509f * k
    val i = 2.5418f * k
    val j = 51.2376f * k
    moveTo(l + d, t)
    lineTo(r - d, t)
    cubicTo(r - j, t, r - h, t + i, r - a, t + a)
    cubicTo(r - i, t + h, r, t + j, r, t + d)
    lineTo(r, b - d)
    cubicTo(r, b - j, r - i, b - h, r - a, b - a)
    cubicTo(r - h, b - i, r - j, b, r - d, b)
    lineTo(l + d, b)
    cubicTo(l + j, b, l + h, b - i, l + a, b - a)
    cubicTo(l + i, b - h, l, b - j, l, b - d)
    lineTo(l, t + d)
    cubicTo(l, t + j, l + i, t + h, l + a, t + a)
    cubicTo(l + h, t + i, l + j, t, l + d, t)
    close()
}

@Composable
internal fun DeskResizeFrame(
    modifier: Modifier, item: DeskItem, frame: DeskPlateFrame, active: Boolean, visible: Boolean,
) {
    var retained by remember { mutableStateOf(false) }
    if (!visible && !retained) return
    if (visible) SideEffect { retained = true }
    val style = LocalDeskStyle.current
    val depth = LocalDeskDepth.current
    val mask = remember { Path() }
    val contour = rememberCouiOpen17IconContour()
    val bright = !CouiOpen17Theme.isDark
    val frameColor = if (bright) Color(0x33000000) else Color(0x4DFFFFFF)
    val handleColor = if (bright) Color(0xFF808080) else Color.White
    // ResizeFrameStrokeManager: zero bounce, period 0.25 s, k = (2π / T)².
    val line = remember { Animatable(0f) }
    val opacity = remember { Animatable(0f) }
    val grip = remember { Animatable(0f) }
    LaunchedEffect(active, visible) {
        val spec = spring<Float>(dampingRatio = 1f, stiffness = 631.65f)
        val stroke = when { !visible -> 0f; active -> 4f; else -> 2f }
        val handle = when { !visible -> 0f; active -> 8f; else -> 6f }
        launch { line.animateTo(stroke, spec) }
        launch { grip.animateTo(handle, spec) }
        opacity.animateTo(if (visible) 1f else 0f, spec)
        if (!visible) retained = false
    }
    Canvas(modifier) {
        val alpha = opacity.value.coerceIn(0f, 1f)
        if (size.width <= 0f || size.height <= 0f || alpha == 0f) return@Canvas
        // C17 paints after the lifted icon has been scaled. Our frame is
        // inside that layer, so cancel its zoom for all physical stroke widths.
        val zoom = if (depth?.id == item.id) deskFocusScale(item, size.width, density, depth.lift) else 1f
        val stroke = line.value.dp.toPx() / zoom
        val handle = grip.value.dp.toPx() / zoom
        val outset = stroke * .3f
        val profile = style.contourFor(item.w, item.h)
        val radius = frame.radius + if (profile == DeskContour.Oval) stroke * .5f else stroke
        if (profile == DeskContour.Smooth) {
            val bounds = Rect(-outset, -outset, size.width + outset, size.height + outset)
            drawPath(contour(bounds, radius), frameColor, alpha = alpha, style = Stroke(stroke))
        } else if (profile == DeskContour.Oval) {
            mask.deskSquircle(size, outset)
            drawPath(mask, frameColor, alpha = alpha, style = Stroke(stroke))
        } else drawRoundRect(
            frameColor, Offset(-outset, -outset), Size(size.width + 2 * outset, size.height + 2 * outset),
            CornerRadius(radius), alpha = alpha, style = Stroke(stroke),
        )
        // IResizeFramePainter anchors the grip to the original corner, not
        // the painted frame. The 32/46dp hit area is independent of this arc.
        val diameter = 2f * style.gripRadius(item, frame.radius * zoom, density) / zoom
        val shift = stroke * .5f
        val inset = diameter - shift
        val angle = (90f - frame.sweep) * .5f
        val rtl = layoutDirection == LayoutDirection.Rtl
        drawArc(
            color = handleColor, startAngle = if (rtl) 90f + angle else 90f - angle,
            sweepAngle = if (rtl) frame.sweep else -frame.sweep, useCenter = false,
            topLeft = Offset(if (rtl) -shift else size.width - inset, size.height - inset),
            size = Size(diameter, diameter), alpha = alpha, style = Stroke(handle, cap = StrokeCap.Round),
        )
    }
}
