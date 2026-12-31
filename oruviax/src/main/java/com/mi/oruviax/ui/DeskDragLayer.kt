package com.mi.oruviax.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Closed-form spring for the launcher's response (seconds) and bounce.
 * Retargeting preserves momentum, including across 60/120 Hz frame changes. */
internal class DeskSpring(initial: Offset) {
    var value by mutableStateOf(initial)
        private set
    var velocity = Offset.Zero

    fun snap(target: Offset) {
        value = target
        velocity = Offset.Zero
    }

    fun advance(target: Offset, dt: Float, response: Float, bounce: Float, resize: Boolean = false) {
        if (dt <= 0f) return
        val delta = value - target
        if (delta == Offset.Zero && velocity == Offset.Zero) return
        val omega = 2f * PI.toFloat() / response
        val damping = (1f - bounce) * omega
        val freq = sqrt((omega * omega - damping * damping).coerceAtLeast(0f))
        val decay = exp(-damping * dt)
        val c = cos(freq * dt)
        val s = if (freq == 0f) dt else sin(freq * dt) / freq
        value = target + (delta * (c + damping * s) + velocity * s) * decay
        velocity = (velocity * (c - damping * s) - delta * (omega * omega * s)) * decay
        if (resize) {
            // C17 pixel properties settle independently at .75 px and .75 px / 16 ms.
            val dx = kotlin.math.abs(value.x - target.x) < .75f && kotlin.math.abs(velocity.x) < 46.875f
            val dy = kotlin.math.abs(value.y - target.y) < .75f && kotlin.math.abs(velocity.y) < 46.875f
            if (dx || dy) {
                value = Offset(if (dx) target.x else value.x, if (dy) target.y else value.y)
                velocity = Offset(if (dx) 0f else velocity.x, if (dy) 0f else velocity.y)
            }
        } else if ((value - target).getDistanceSquared() < .0001f && velocity.getDistanceSquared() < .01f) snap(target)
    }
}

private class Follower(start: Rect, val size: Size, initialScale: Float) {
    val position = DeskSpring(start.center)
    val extent = DeskSpring(Offset(start.width, start.height) * initialScale)
    var target = start.center
    var releaseCenter = start.center
    var releaseSize = extent.value
}

private fun progress(time: Float, response: Float): Float {
    val elapsed = time * (2f * PI.toFloat() / response)
    return 1f - (1f + elapsed) * exp(-elapsed)
}

// FolderDropManager runs the normalized 0.8 s, zero-bounce interpolator over 600 ms.
internal fun deskFolderDropProgress(seconds: Float): Float =
    progress((seconds / .6f).coerceIn(0f, 1f), .8f) / progress(1f, .8f)

// DrawableInDragIcon starts its own critically damped spring on the first
// animation frame. The geometry interpolator above runs for a fixed 600 ms.
internal fun deskFolderIconProgress(seconds: Float): Float {
    val omega = sqrt(438.65)
    val t = omega * seconds.coerceAtLeast(0f)
    val decay = kotlin.math.exp(-t)
    val remaining = (1.0 + t) * decay
    return if (remaining < .00075 && omega * t * decay < .046875) 1f else (1.0 - remaining).toFloat()
}

internal class DeskForeground(val layer: GraphicsLayer) {
    var position by mutableStateOf(Offset.Zero)
}

/** Only the artwork leaves the grid. The original page keeps pointer capture,
 * edge scrolling and drop validation, even while the finger crosses a bar. */
@Composable
internal fun DeskDragOverlay(modifier: Modifier) {
    val depth = LocalDeskDepth.current ?: return
    val desk = depth.editor ?: return
    val layer = rememberGraphicsLayer()
    val foreground = remember(layer) { DeskForeground(layer) }
    DisposableEffect(depth, foreground) {
        depth.foreground = foreground
        onDispose { if (depth.foreground === foreground) depth.foreground = null }
    }
    val drag = desk.drag
    val raised = if (drag == null) depth.folderMotion == null && desk.item(depth.id) != null
        else drag.destination == null
    if (!raised) return
    var origin by remember { mutableStateOf(Offset.Zero) }
    Spacer(modifier.fillMaxSize().onPlaced { origin = it.positionInRoot() }.drawBehind {
        val point = foreground.position - origin
        translate(point.x, point.y) { drawLayer(layer) }
    })
}

/** Keep one set of springs and followers throughout the gesture. Only a held
 * drag is replayed over the chrome. On release draw in the page itself so the
 * bar's backdrop includes the returning icons, even during an edge scroll. */
@Composable
internal fun DeskDragArtwork(desk: DeskEditor, drag: DeskDrag) {
    val foreground = if (drag.destination == null) desk.depth?.foreground else null
    val capture = if (foreground == null) Modifier else Modifier.drawWithContent {
        foreground.layer.record { this@drawWithContent.drawContent() }
    }
    val pref = LocalDeskStyle.current
    val columns = desk.metrics?.columns ?: pref.columns
    val style = if (columns == pref.columns) pref else pref.copy(columns = columns)
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().onPlaced {
        origin = it.positionInRoot()
        foreground?.position = origin
    }.then(capture).semantics { hideFromAccessibility() }) {
        CompositionLocalProvider(LocalDeskStyle provides style) {
            DeskDragLayer(desk, drag, origin)
        }
    }
}

@Composable
private fun BoxScope.DeskDragLayer(desk: DeskEditor, drag: DeskDrag, origin: Offset) {
    val density = LocalDensity.current
    val style = LocalDeskStyle.current
    val color = LocalPalette.current.primary
    val batch = drag.ids.size > 1
    val tablet = LocalConfiguration.current.smallestScreenWidthDp >= 600
    val view = LocalView.current
    val followers = remember(drag) {
        drag.items.mapIndexed { index, item ->
            val start = drag.sources[index]
            val size = desk.metrics?.plate(item)?.size ?: start.size
            // BatchDragView starts at the selected scale and grows to full size.
            Follower(start, size, if (!batch) drag.initialScale else if (index == 0) .85f else .9f)
        }
    }
    var lift by remember(drag) { mutableFloatStateOf(drag.initialLift) }
    var landing by remember(drag) { mutableFloatStateOf(0f) }
    var artworkAlpha by remember(drag) { mutableFloatStateOf(1f) }
    val dropping = drag.destination != null
    // FlexibleFolderIcon uses FolderDropManager for a new folder and for
    // every closed preview. Dropping in the open panel uses the regular spring.
    val destination = if (!dropping || drag.returning) null else desk.layout.items.firstOrNull {
        it.folder && drag.head.id in it.members
    }
    val folderDrop = destination != null && desk.folder == null
    val fullHaloSlots = remember(destination) { destination?.fullHaloSlots ?: 0 }
    val extra = with(density) { 6.dp.toPx() }
    LaunchedEffect(drag) {
        var previous = 0L
        var elapsed = 0f
        var nextSample = .25f
        var released = false
        var wasHovering = false
        var intoPreview = false
        var wholeFolder = false
        var releaseMillis = 0L
        var springMillis = 0L
        while (desk.drag === drag) {
            val time = withFrameNanos { it }
            if (desk.drag !== drag) break
            val durationScale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
            val instant = durationScale == 0f
            val dt = if (previous == 0L || instant) 0f else ((time - previous) / 1e9f / durationScale).coerceAtMost(.08f)
            previous = time
            val dropping = drag.destination != null
            if (dropping && instant) {
                desk.drag = null
                break
            }
            if (dropping && !released) {
                released = true
                elapsed = 0f
                releaseMillis = time / 1_000_000L
                springMillis = releaseMillis
                val velocity = drag.dropVelocity()
                intoPreview = !drag.returning && desk.folder == null && desk.layout.items.any {
                    it.folder && drag.head.id in it.members
                }
                wholeFolder = !intoPreview && drag.landsAsFolder(desk)
                for ((i, icon) in followers.withIndex()) {
                    if (i == 0 && !batch) icon.position.snap(drag.center)
                    if (batch && !drag.returning) icon.position.velocity = velocity
                    icon.releaseCenter = icon.position.value
                    icon.releaseSize = icon.extent.value
                }
            }
            elapsed = if (intoPreview || wholeFolder) (time / 1_000_000L - releaseMillis) / (1000f * durationScale)
                else elapsed + dt
            if (dropping) {
                // ShortcutSmoothAnimationManager uses separate translation and scale
                // springs. A batch carries its release velocity into the shorter drop.
                val response = if (!batch) .45f else if (drag.returning) .35f else .4f
                val blend = when {
                    intoPreview -> deskFolderDropProgress(elapsed)
                    wholeFolder -> DeskFolderLanding.translation(elapsed, drag.head.smallFolder)
                    else -> 0f
                }
                var settled = true
                var nearTarget = true
                for ((i, icon) in followers.withIndex()) {
                    val rect = desk.landingRect(drag, i, style, density)
                    val size = Offset(rect.width, rect.height)
                    if (intoPreview || wholeFolder) {
                        icon.position.snap(icon.releaseCenter + (rect.center - icon.releaseCenter) * blend)
                        icon.extent.snap(if (wholeFolder) {
                            DeskFolderLanding.extent(elapsed, icon.releaseSize, icon.size, size, tablet)
                        } else icon.releaseSize + (size - icon.releaseSize) * blend)
                    } else {
                        icon.position.advance(rect.center, dt, response, if (batch && tablet) .15f else .2f)
                        icon.extent.advance(size, dt, if (batch) .45f else .5f, if (batch) 0f else .15f)
                    }
                    val distance = (rect.center - icon.position.value).getDistanceSquared()
                    val tolerance = rect.minDimension * .15f
                    if (distance > tolerance * tolerance) nearTarget = false
                    if (distance > 1f ||
                        (size - icon.extent.value).getDistanceSquared() > 1f ||
                        icon.position.velocity.getDistanceSquared() > 62.5f * 62.5f ||
                        icon.extent.velocity.getDistanceSquared() > 62.5f * 62.5f) settled = false
                }
                landing = if (intoPreview) {
                    // pb3.doAnimationFrame uses unscaled display milliseconds
                    // and snaps jitter within half a refresh period to one tick.
                    val now = time / 1_000_000L
                    if (now != releaseMillis && springMillis - releaseMillis < 460L) {
                        val hz = view.display?.refreshRate?.takeIf { it > 0f } ?: 60f
                        val period = (1000f / hz).toLong().coerceAtLeast(1)
                        val delta = now - springMillis
                        springMillis += if (delta - period <= period / 2) period else delta
                    }
                    deskFolderIconProgress((springMillis - releaseMillis) * .001f)
                } else progress(elapsed, .3f)
                // Fade names back once, as the icons reach their cells. The spring
                // can still rebound, and only the overlay owns the artwork until it settles.
                if (nearTarget && landing >= .85f) drag.labelsReady = true
                // Both shortcut snapshots occupy the *moving* rectangle. Since
                // the artwork is identical, compose their alpha once instead of
                // showing a second, stationary copy at the destination.
                val oldAlpha = 1f - progress(elapsed, .5f)
                // A folder carries its own complete preview, with no second
                // shortcut bitmap to take over during the drop.
                artworkAlpha = if (batch || intoPreview || drag.head.folder) 1f
                    else oldAlpha + landing * (1f - oldAlpha)
                val done = when {
                    intoPreview -> elapsed >= .6f
                    wholeFolder -> elapsed >= DeskFolderLanding.duration
                    batch -> landing >= 255f / 256f
                    else -> oldAlpha <= 1f / 256f
                }
                if (settled && done) {
                    drag.reveal = 1f
                    desk.drag = null
                    break
                }
            } else {
                lift = if (instant) 1f else drag.initialLift + (1f - drag.initialLift) * progress(elapsed, .3f)
                val hover = drag.hover != null
                if (hover) wasHovering = true
                val collecting = batch && !instant && elapsed < .25f
                val u = .5f - .5f * cos(PI.toFloat() * (elapsed / .25f).coerceAtMost(1f))
                val response = (.3f * (1f - u * u * u)).coerceAtLeast(.05f)
                // BatchDragTailAnimation samples the preceding icon every 15 ms.
                // Sample before advancing any follower to avoid a frame-order bias.
                if (batch && !collecting && (instant || elapsed >= nextSample)) {
                    for (i in 1 until followers.size) {
                        val previousIcon = followers[i - 1]
                        val icon = followers[i]
                        // BatchDragView aligns translations (top left), including
                        // non-square followers reduced to 30% during collection.
                        icon.target = previousIcon.position.value + Offset(2f, 0f) +
                            (icon.extent.value - previousIcon.extent.value) * .5f
                        val drift = icon.target - icon.position.value
                        if (nextSample == .25f && (kotlin.math.abs(drift.x) >= 10f ||
                                kotlin.math.abs(drift.y) >= 10f)) icon.position.snap(icon.target)
                    }
                    // Keep the period independent of frame time. At 60 Hz adding
                    // 15 ms to each frame would progressively discard samples.
                    do { nextSample += .015f } while (nextSample <= elapsed)
                }
                for ((i, icon) in followers.withIndex()) {
                    val item = drag.items[i]
                    val largeTail = batch && i > 0 && (item.w > 1 || item.h > 1)
                    if (!batch || instant) icon.position.snap(drag.center + Offset(2f * i, 0f))
                    else if (collecting) {
                        val anchor = (icon.extent.value - followers.first().extent.value) * .5f
                        icon.position.advance(drag.center + Offset(2f * i, 0f) + anchor, dt,
                            response, if (tablet) .15f else .2f)
                    }
                    else icon.position.advance(if (i == 0) drag.center else icon.target, dt, .05f, .05f)

                    val scale = when {
                        largeTail -> .3f
                        hover -> .8f
                        wasHovering && !desk.editing -> 1f
                        batch || item.w == 1 && (item.folder || item.h > 1) -> 1f
                        item.folder -> 1.02f
                        else -> 1f + extra / icon.size.width
                    }
                    val size = Offset(icon.size.width, icon.size.height) * scale
                    when {
                        instant -> icon.extent.snap(size)
                        wasHovering -> icon.extent.advance(size, dt, .4f, .12f)
                        else -> icon.extent.advance(size, dt, if (batch) .45f else .5f, 0f)
                    }
                }
            }
        }
    }
    for (i in followers.indices.reversed()) {
        val follower = followers[i]
        val item = drag.items[i]
        val direct = folderDrop && destination.members.indexOf(item.id) in 0 until fullHaloSlots
        val width = with(density) { follower.size.width.toDp() }
        val height = with(density) { follower.size.height.toDp() }
        val outline = style.deskOutline(item)
        val tag = if (dropping) "deskLanding-" else "deskDrag-"
        Box(Modifier.align(AbsoluteAlignment.TopLeft).requiredSize(width, height).graphicsLayer {
            val delta = follower.position.value - origin - Offset(size.width / 2, size.height / 2)
            translationX = delta.x
            translationY = delta.y
            val amount = lift * (1f - landing)
            scaleX = follower.extent.value.x / size.width
            scaleY = follower.extent.value.y / size.height
            rotationZ = if (!batch || i == 0) 0f else (if (i % 2 == 0) 2f else -2f) * amount
            // Landing fades the whole icon into an offscreen layer. Keep its glow
            // outside the plate without moving the pivot, shadow or drop target.
            if (!batch && !item.folder && style.iconGlow) outsets = launcherHaloOutsets
            alpha = artworkAlpha
            // Even a subpixel Z can keep the previous outline's contact
            // shadow fully visible after the extended drawable has faded.
            val shadow = Color.Black.copy(alpha = 1f - landing)
            ambientShadowColor = shadow
            spotShadowColor = shadow
            shadowElevation = if (amount < 1f / 255f) 0f else (if (batch) 8.dp else 30.dp).toPx() * amount
            shape = outline
        }.testTag(tag + item.id)) {
            if (item.folder) {
                DeskFolderPreview(item, Modifier.fillMaxSize(), editing = true, onOpen = null) { _, _ -> }
            } else if (destination != null && (item.w > 1 || item.h > 1)) {
                DeskFolderHandoff(item, color, follower.size, folderDrop && !direct,
                    { Size(follower.extent.value.x, follower.extent.value.y) }, { landing })
            } else {
                LauncherIcon(FeatureTile.valueOf(item.id), color, Modifier.fillMaxSize(),
                    spanX = item.w, spanY = item.h, haloScale = {
                        if (direct) follower.size.width / follower.extent.value.x.coerceAtLeast(1f) else 1f
                    })
            }
            if (i == 0 && batch) {
                Box(Modifier.align(Alignment.TopEnd).offset(7.dp, (-3).dp)
                    .graphicsLayer {
                        alpha = lift * (1f - landing)
                        scaleX = alpha
                        scaleY = alpha
                    }
                    .height(19.dp).widthIn(min = 19.dp).background(color, CircleShape)
                    .padding(horizontal = 5.dp).testTag("deskCount"),
                    contentAlignment = Alignment.Center) {
                    Text(followers.size.toString(), fontSize = with(density) { 12.dp.toSp() },
                        lineHeight = with(density) { 14.dp.toSp() }, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}
