package com.mi.oruviax.ui.navigation

import android.content.ContentResolver
import android.provider.Settings
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventTransitionState.InProgress
import androidx.navigationevent.compose.NavigationEventState
import com.mi.couiopen17.rememberCouiOpen17WindowOutline
import com.mi.couiopen17.rememberCouiOpen17IconContour
import com.mi.couiopen17.rememberCouiOpen17WorkspaceBlur
import com.mi.oruviax.BuildConfig
import com.mi.oruviax.ui.DeskStyle
import com.mi.oruviax.ui.LocalDeskStyle
import com.mi.oruviax.ui.LocalPalette
import com.mi.oruviax.ui.deskSquircle
import com.mi.oruviax.ui.DeskContour
import com.mi.oruviax.ui.plateRadius
import com.mi.oruviax.ui.rememberLauncherHalo
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal class FeatureLaunchHost(private val stack: NavBackStack<NavKey>) {
    // Back-to-front. Only the last window may own a live route. The others
    // have already been popped, but keep their own surface until they land.
    val flights = mutableStateListOf<FeatureFlight>()
    val flight get() = flights.lastOrNull()
    var layout: LayoutCoordinates? = null
    var enabled = false
        private set
    private var displayedOwner: FeatureOwner? = null

    // The spring can finish one frame before the grid's normal click handlers
    // are active. Keep the returning workspace available until that handoff.
    fun syncInput(enabled: Boolean, displayedFlight: FeatureFlight?) {
        this.enabled = enabled
        displayedOwner = displayedFlight?.anchor?.owner
    }

    // NavEntry's default content key is key.toString(). Input must consult the
    // same live stack as pop(), even in the interval before the next composition.
    fun isTop(key: Any) = stack.last().toString() == key

    val returnOwner: FeatureOwner?
        get() = (flight?.anchor?.owner ?: displayedOwner)?.takeIf { isTop(it.key) }

    fun isPopped(motion: FeatureFlight) = stack.none { it.toString() == motion.target }

    fun pop() {
        if (stack.size <= 1) return
        val key = stack.removeAt(stack.lastIndex)
        if (BuildConfig.DEBUG) {
            flight?.takeIf { it.target == key.toString() }?.let {
                Log.d("FeatureMotion", "return $key mounted=${it.mounted} alpha=${it.taskAlpha}")
            }
        }
    }

    fun launch(anchor: FeatureAnchor, target: Any, create: (Rect) -> FeatureFlight): Boolean {
        if (!isTop(anchor.owner.key)) return false
        val front = flight
        if ((front != null || !enabled) && returnOwner !== anchor.owner) return false
        val existing = flights.firstOrNull { it.target == target }
        val next = existing ?: create(anchor.bounds(layout) ?: return false)
        // Promote the same window, even when another icon was opened in between.
        if (next !== front) {
            if (existing != null) flights.remove(existing)
            flights.add(next)
        }
        if (BuildConfig.DEBUG) Log.d("FeatureMotion", "open $target reuse=${existing != null} live=${flights.size}")
        return true
    }
}

internal class FeatureOwner(val host: FeatureLaunchHost, val key: Any) {
    var layout: LayoutCoordinates? = null
    var header: LayoutCoordinates? = null
    var scroll: NestedScrollDispatcher? = null
    fun covered(point: Offset): Boolean {
        val page = layout?.takeIf { it.isAttached } ?: return true
        val row = header?.takeIf { it.isAttached } ?: return false
        return point.y < page.localBoundingBoxOf(row, clipBounds = false).bottom
    }
    // Anchor identity survives a grid reflow while the detail is on top.
    private val anchors = mutableMapOf<Page, FeatureAnchor>()
    fun anchorFor(page: Page) = anchors.getOrPut(page) { FeatureAnchor(this) }
    fun hit(point: Offset) = anchors.values.firstOrNull { it.hit(point) }
}

internal val LocalFeatureOwner = staticCompositionLocalOf<FeatureOwner?> { null }

internal class FeatureAnchor(val owner: FeatureOwner) {
    var canHit = true
    var touchRegion: Rect? = null
    var spanX by mutableIntStateOf(1)
    var spanY by mutableIntStateOf(1)
    var icon: LayoutCoordinates? = null
    var tile: LayoutCoordinates? = null
    var interactions: MutableInteractionSource? = null
    var pressScale: (() -> Float)? = null
    private var tileCenter = Offset.Zero
    var launch: (() -> Unit)? = null
    var resting by mutableStateOf<Rect?>(null)
        private set

    private fun cell(): Rect? {
        val page = owner.layout?.takeIf { it.isAttached } ?: return null
        val button = tile?.takeIf { it.isAttached } ?: return null
        return page.localBoundingBoxOf(button, clipBounds = false).takeIf { it.isFinite && !it.isEmpty }
    }

    fun hit(point: Offset): Boolean {
        if (!canHit) return false
        val bounds = cell() ?: return false
        if (!bounds.contains(point)) return false
        val region = touchRegion ?: return true
        val size = tile?.size ?: return false
        return region.contains(Offset((point.x - bounds.left) * size.width / bounds.width,
            (point.y - bounds.top) * size.height / bounds.height))
    }

    // Store unpressed, unscaled workspace coordinates. Layout/scroll changes
    // retarget a closing window without inheriting the press graphics layer.
    fun updateResting() {
        val cell = cell() ?: return
        val plate = bounds() ?: return
        val size = icon?.size ?: return
        if (size.width == 0) return
        // Measure the actual plate. Two nested centering steps can differ by
        // a pixel from centering the nominal icon directly. Undo only press.
        val unscaled = size.width / plate.width
        tileCenter = cell.center
        val offset = tileCenter + (plate.topLeft - tileCenter) * unscaled - cell.topLeft
        val origin = cell.topLeft + Offset(offset.x.roundToInt().toFloat(), offset.y.roundToInt().toFloat())
        resting = Rect(origin, Size(size.width.toFloat(), size.height.toFloat()))
    }

    // Press scales the entire cell, whose pivot lies below the icon center.
    fun landingBounds(): Rect? {
        val base = resting ?: return null
        val scale = pressScale?.invoke() ?: 1f
        if (scale == 1f) return base
        return Rect(tileCenter + (base.topLeft - tileCenter) * scale, base.size * scale)
    }

    // Open from the pixels on screen (including workspace scale and press).
    // Return to the unscaled local anchor as the workspace settles.
    fun bounds(relativeTo: LayoutCoordinates? = owner.layout): Rect? {
        val child = icon?.takeIf { it.isAttached } ?: return null
        val page = relativeTo?.takeIf { it.isAttached } ?: return null
        val rect = page.localBoundingBoxOf(child, clipBounds = false)
        return rect.takeIf { it.isFinite && !it.isEmpty }
    }
}

internal fun readFeatureSpeed(resolver: ContentResolver): Int = try {
    featureSpeedLevel(Settings.Secure.getString(resolver, "setting_app_startup_anim_speed"))
} catch (_: SecurityException) {
    featureSpeedLevel(null)
}

/** Explicit opt-in. Toolbar actions and list links to the same route stay on normal page motion. */
@Composable
internal fun FeatureLaunchSource(
    destination: Page,
    onOpen: () -> Unit,
    interactions: MutableInteractionSource,
    pressScale: () -> Float,
    onHandoff: () -> Unit,
    floatingIcon: @Composable () -> Unit,
    spanX: Int = 1,
    spanY: Int = 1,
    canHit: Boolean = true,
    touchRegion: Rect? = null,
    content: @Composable (anchor: Modifier, hitArea: Modifier, window: FeatureFlight?, launch: () -> Unit) -> Unit,
) {
    val owner = LocalFeatureOwner.current
    if (owner == null) {
        content(Modifier, Modifier, null, onOpen)
        return
    }
    val resolver = LocalContext.current.contentResolver
    val anchor = owner.anchorFor(destination)
    val host = owner.host
    val launch: () -> Unit = {
        anchor.updateResting()
        val reusing = host.flights.any { it.anchor === anchor }
        val started = host.launch(anchor, destination.toString()) { pressed ->
            FeatureFlight(anchor, destination.toString(), pressed, readFeatureSpeed(resolver), floatingIcon)
        }
        // A new window captured the compressed bounds. A reversal is still
        // following the cell, so let the current press release normally.
        if (started && !reusing) onHandoff()
        if (started || host.flight == null) onOpen()
    }
    SideEffect {
        anchor.canHit = canHit
        anchor.touchRegion = touchRegion
        anchor.spanX = spanX
        anchor.spanY = spanY
        anchor.interactions = interactions
        anchor.pressScale = pressScale
        anchor.launch = launch
    }
    DisposableEffect(anchor, interactions) {
        onDispose {
            if (anchor.interactions === interactions) {
                anchor.interactions = null
                anchor.pressScale = null
                anchor.launch = null
                anchor.tile = null
                anchor.icon = null
            }
        }
    }
    // Both the floating node and its source visibility change in composition.
    // A placement callback must never hide an icon before its replacement exists.
    val window = host.flights.firstOrNull { it.anchor === anchor }
    val modifier = Modifier.onGloballyPositioned {
        anchor.icon = it
        anchor.updateResting()
    }
    val hitArea = Modifier.onPlaced { anchor.tile = it }
    content(modifier, hitArea, window, launch)
}

private class Channel(initial: Float) {
    private var anim by mutableStateOf(Animatable(initial))
    // Cancellation clears Animatable.velocity. Take the last sample with us
    // on either reversal, including a transfer to a different icon.
    var speed = 0f
        private set
    val value get() = anim.value
    fun restart(at: Float) {
        anim = Animatable(at)
        speed = 0f
    }
    suspend fun springTo(target: Float, stiffness: Float, damping: Float = 1f, threshold: Float = .001f) {
        val spec = spring<Float>(damping, stiffness, threshold)
        anim.animateTo(target, spec, initialVelocity = speed) { speed = velocity }
        speed = 0f
    }
}

/** One background for the whole sequence. A new target inherits both spring velocities. */
private class FeatureWorkspace(initial: Float) {
    private val depth = Channel(initial)
    private val blur = Channel(initial)
    var gesture by mutableStateOf<State<Float>?>(null)
    private val handScale get() = gesture?.value ?: 1f
    private val progress get() = (depth.value * handScale).coerceIn(0f, 1f)
    val scale get() = 1f - .1f * progress
    val alpha get() = 1f - progress
    val blurProgress get() = (blur.value * handScale).coerceIn(0f, 1f)

    // Seed both springs from what is visible. Removing a second, opposing
    // spring here keeps an accepted back from briefly blurring the grid again.
    fun commitGesture() {
        if (gesture == null) return
        depth.restart(progress)
        blur.restart(blurProgress)
        gesture = null
    }

    suspend fun animate(target: Float, values: FeatureSprings) = coroutineScope {
        launch { depth.springTo(target, values.source) }
        launch { blur.springTo(target, values.sourceBlur) }
    }
}

/** A single live NavEntry, with independent geometry and hand-follow channels. */
internal class FeatureFlight(
    val anchor: FeatureAnchor,
    val target: Any,
    private val pressed: Rect,
    private val speedLevel: Int,
    val icon: @Composable () -> Unit,
    restored: Boolean,
) {
    constructor(
        anchor: FeatureAnchor, target: Any, pressed: Rect, speedLevel: Int,
        icon: @Composable () -> Unit,
    ) : this(anchor, target, pressed, speedLevel, icon, false)

    val source = anchor.owner.key
    val spanX get() = anchor.spanX
    val spanY get() = anchor.spanY
    private val initial = if (restored) 1f else 0f
    private val geometry = Channel(initial)
    private val closingStiffness = featureSprings(speedLevel, true).geometry
    private val radius = Channel(initial)
    private val workspace: FeatureWorkspace = anchor.owner.host.flight?.workspace ?: FeatureWorkspace(initial)
    private class Swipe(val minimum: Float, val serial: Int) {
        val back = AnimationState(0f)
        var vertical by mutableFloatStateOf(0f)
        var edge by mutableIntStateOf(NavigationEvent.EDGE_NONE)
    }
    private var swipe by mutableStateOf<Swipe?>(null)
    private var released by mutableStateOf<FeatureBackCommit?>(null)
    private var residual by mutableStateOf(FeatureBackFrame.Identity)
    private var blend by mutableStateOf(Animatable(0f))
    private val handScale = derivedStateOf {
        val live = swipe?.let { featureBackScale(it.back.value, it.minimum) } ?: 1f
        live + (residual.scale - live) * blend.value
    }
    var gestureDensity = 1f
    var swipeSerial by mutableIntStateOf(0)
        private set
    private var backStartY = Float.NaN
    private val initialSize = anchor.owner.layout?.size
    private var returnOrigin: Rect? = null
    private var interruptedAt = 0f
    private var useCloseAlpha = false
    var mounted by mutableStateOf(restored)
    var settled by mutableStateOf(restored)
        private set

    val workspaceScale get() = workspace.scale
    val workspaceAlpha get() = workspace.alpha
    val workspaceBlur get() = workspace.blurProgress
    val taskAlpha get() = featureAlpha(geometry.value, useCloseAlpha)

    val geometryProgress get() = geometry.value
    // Unattached windows have no source to carry the light.
    val sourceHaloShare: Float
        get() {
            val progress = geometry.value
            if (returnOrigin == null || anchor.icon?.isAttached != true) return 0f
            return featureGridGlow(progress, geometry.speed, closingStiffness)
        }
    val radiusProgress get() = radius.value.coerceIn(0f, 1f)

    fun radiusPx(style: DeskStyle, viewport: Size, density: Float, windowRadiusPx: Float): Float {
        // A folder child can be much smaller than the workspace setting. Apply
        // the radius to its measured plate before press and workspace scaling.
        val origin = frameOrigin(viewport)
        val measured = anchor.resting ?: returnOrigin ?: origin
        val icon = style.launchRadius(measured.size, spanX > 1 || spanY > 1, density) *
            (origin.width / measured.width)
        return icon + (windowRadiusPx - icon) * radiusProgress
    }

    private fun landing(viewport: Size): Rect {
        val resting = anchor.landingBounds() ?: returnOrigin ?: pressed
        val scale = workspaceScale
        val center = Offset(viewport.width / 2, viewport.height / 2)
        return Rect(center + (resting.topLeft - center) * scale, center + (resting.bottomRight - center) * scale)
    }

    private fun frameOrigin(viewport: Size): Rect {
        val resized = initialSize != null &&
            (initialSize.width.toFloat() != viewport.width || initialSize.height.toFloat() != viewport.height)
        val start = if (resized) anchor.resting ?: pressed else pressed
        return returnOrigin?.let {
            val destination = landing(viewport)
            if (interruptedAt > 0f) {
                val t = (geometry.value / interruptedAt).coerceIn(0f, 1f)
                androidx.compose.ui.geometry.lerp(destination, start, t)
            } else destination
        } ?: start
    }

    fun frame(viewport: Size): Rect {
        val origin = frameOrigin(viewport)
        val returnStart = returnOrigin?.let { if (interruptedAt > 0f) interruptedAt else 1f }
        return featureFrame(origin, viewport, geometry.value, returnStart)
    }

    fun startSwipe(event: NavigationEvent) {
        backStartY = event.touchY
        swipeSerial++
    }

    fun gesture(viewport: Size, density: Float): FeatureBackFrame {
        released?.let { return it.transform(viewport, frame(viewport), landing(viewport), geometry.value) }
        val live = swipe?.let {
            featureBackFrame(viewport, it.back.value, it.edge, it.vertical,
                (10f * density).roundToInt().toFloat(), it.minimum)
        } ?: FeatureBackFrame.Identity
        return if (blend.value == 0f) live else live.towards(residual, blend.value)
    }

    private fun handoff(closing: Boolean, preview: Boolean) {
        if (!preview && swipe == null && released == null && blend.value == 0f) return
        val size = anchor.owner.host.layout?.size ?: anchor.owner.layout?.size ?: initialSize ?: return
        val viewport = Size(size.width.coerceAtLeast(1).toFloat(), size.height.coerceAtLeast(1).toFloat())
        val hand = gesture(viewport, gestureDensity)
        val current = hand.transform(frame(viewport))
        val commit = closing && hand != FeatureBackFrame.Identity && geometry.value > 0f
        if (closing && workspace.gesture === handScale) workspace.commitGesture()
        if (commit) {
            // Drop the unfinished opening velocity when accepting an early back.
            geometry.restart(geometry.value)
            radius.restart(radius.value)
        }
        released = if (commit) FeatureBackCommit(current, viewport, geometry.value) else null
        // Cancellation and side changes both interpolate from the exact previous
        // transform, never applying the incoming edge to the old spring progress.
        residual = if (closing) FeatureBackFrame.Identity else hand
        blend = Animatable(if (residual == FeatureBackFrame.Identity) 0f else 1f)
        swipe = if (preview) Swipe(featureBackMinimum(current.width, viewport.width), swipeSerial) else null
        if (preview) workspace.gesture = handScale
    }

    private suspend fun follow(state: NavigationEventState<*>, input: Swipe) {
        val back = input.back
        var previousTarget = 0f
        snapshotFlow { state.transitionState }.collectLatest { transition ->
            // A cancel followed by START can arrive before Compose restarts
            // settle(). Keep the last frame of the old edge intact until then.
            if (transition !is InProgress || input.serial != swipeSerial) return@collectLatest
            val event = transition.latestEvent
            if (backStartY.isNaN()) backStartY = event.touchY
            input.edge = event.swipeEdge
            input.vertical = event.touchY - backStartY
            // Oplus hm5 drives a 0..100 spring with a 0.1 threshold. Carry both
            // frame time and velocity when new samples interrupt a moving spring.
            val continuing = back.value != previousTarget
            val button = input.edge == NavigationEvent.EDGE_NONE
            previousTarget = if (button) 1f else event.progress.coerceIn(0f, 1f)
            back.animateTo(previousTarget, spring(1f, if (button) 200f else 1500f, .001f),
                sequentialAnimation = continuing)
        }
    }

    suspend fun settle(closing: Boolean, preview: NavigationEventState<*>?) {
        if (settled && !closing && preview == null && geometry.value == 1f) return
        settled = false
        handoff(closing, preview != null)
        if (closing) {
            // Keep the current curve and origin through repeated reversals
            // in mid-fade. The close and open curves join at full opacity.
            if (geometry.value >= .6f) useCloseAlpha = true
            if (returnOrigin == null) {
                interruptedAt = geometry.value.takeIf { it < .999f } ?: 0f
                returnOrigin = anchor.resting ?: anchor.bounds() ?: pressed
            }
        } else if (geometry.value <= .2f) {
            useCloseAlpha = false
        }
        val target = if (closing) 0f else 1f
        val values = featureSprings(speedLevel, closing)
        coroutineScope {
            // A tap followed by BACK may leave an unplaced task at the top
            // for a frame. It has no surface and never owns the grid springs.
            if (anchor.owner.host.flights.lastOrNull { it.mounted } === this@FeatureFlight) {
                launch { workspace.animate(target, values) }
            }
            launch { radius.springTo(target, values.radius) }
            launch { geometry.springTo(target, values.geometry, values.damping, .0005f) }
            // An early back gesture only controls the outer transform. The task
            // must still finish its reveal underneath, including the alpha ramp.
            if (blend.value != 0f) launch { blend.animateTo(0f, spring(1f, 400f, .0005f)) }
            if (preview != null) swipe?.let { follow(preview, it) }
        }
        if (workspace.gesture === handScale) workspace.gesture = null
        if (!closing) returnOrigin = null
        settled = true
    }
}

// Match LauncherIcon's miniature and stretched paths. Only 1×1 artwork
// grows a temporary tail below the square during a portrait launch.
private fun DeskStyle.launchRadius(size: Size, extended: Boolean, density: Float): Float =
    if (extended) plateRadius(size, iconDp * density)
    else minOf(size.width * radiusDp / iconDp, size.minDimension * .5f)

/** A fixed-size page is scaled and cropped. Its text and toolbar never reflow
 * to icon dimensions. The same transform owns all four edges, also in RTL. */
private data class WindowCrop(
    val bounds: Rect,
    val radius: Float,
    val windowPart: Float,
    val geometry: Float,
    val native: ((Rect, Float, Float, Float) -> Outline?)?,
    val squircle: Boolean = false,
    val iconContour: ((Rect, Float) -> Path)? = null,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        if (squircle) return Outline.Generic(Path().apply {
            deskSquircle(bounds.size)
            translate(bounds.topLeft)
        })
        return native?.invoke(bounds, radius, windowPart, geometry)
            ?: iconContour?.let { Outline.Generic(it(bounds, radius)) }
            ?: Outline.Rounded(RoundRect(bounds, CornerRadius(radius)))
    }
}

private fun Modifier.followHand(
    motion: FeatureFlight, viewport: Size, density: Float, pageOffset: State<Float>? = null,
) = graphicsLayer {
    val hand = motion.gesture(viewport, density)
    transformOrigin = TransformOrigin(0f, 0f)
    translationX = hand.left + (pageOffset?.value ?: 0f) * viewport.width
    translationY = hand.top
    scaleX = hand.scale
    scaleY = hand.scale
}

@Composable
internal fun FeatureWindowIcon(
    motion: FeatureFlight, viewport: Size, windowCorner: Dp, pageOffset: State<Float>? = null,
    haloColor: Color = LocalPalette.current.primary,
) {
    val iconVisible by remember(motion) { derivedStateOf { motion.taskAlpha < 1f } }
    val haloVisible by remember(motion) { derivedStateOf { featureIconGlow(motion.geometryProgress) > 0f } }
    if (!iconVisible && !haloVisible) return
    val halo = rememberLauncherHalo(haloColor)
    val style = LocalDeskStyle.current
    val profile = style.contourFor(motion.spanX, motion.spanY)
    val mask = if (profile == DeskContour.Oval) remember { Path() } else null
    val contour = if (profile == DeskContour.Smooth) rememberCouiOpen17IconContour() else null
    val extended = motion.spanX > 1 || motion.spanY > 1
    val pageDensity = LocalDensity.current
    val radius = with(pageDensity) { windowCorner.toPx() }
    val outline = rememberCouiOpen17WindowOutline()
    // A portrait spring can also be wider than tall for its entire negative
    // overshoot. Clip only the artwork. The light shares its hand transform and
    // the current grid opacity, including a tap during another icon's return.
    val surface = Modifier.fillMaxSize().followHand(motion, viewport, pageDensity.density, pageOffset)
        .drawBehind {
            val strength = featureIconGlow(motion.geometryProgress) * motion.workspaceAlpha *
                (1f - motion.sourceHaloShare)
            if (strength > 0f && halo != null) {
                val frame = motion.frame(viewport)
                val plate = if (extended || frame.height <= frame.width) frame
                    else Rect(frame.topLeft, Size(frame.width, frame.width))
                val plateRadius = style.launchRadius(plate.size, extended, pageDensity.density)
                // LauncherHalo draws a supplied path in canvas coordinates.
                mask?.apply {
                    deskSquircle(plate.size)
                    translate(plate.topLeft)
                }
                halo.draw(this, plate, strength, plateRadius, contour?.invoke(plate, plateRadius) ?: mask)
            }
        }
    if (!iconVisible) {
        Box(surface)
        return
    }
    // Measure in pixels but draw at the continuous spring bounds. Rounding the
    // left edge and the width separately makes the center jump on alternate frames.
    Layout(
        content = motion.icon,
        modifier = surface,
    ) { children, constraints ->
        val frame = motion.frame(viewport)
        val width = frame.width.roundToInt().coerceAtLeast(1)
        // A wide source is already a complete rectangle. Forcing it through
        // the square overhang used by 1×1 clips the glyph and the lower glow.
        val artHeight = if (extended) frame.height else maxOf(frame.width, frame.height)
        val height = artHeight.roundToInt().coerceAtLeast(1)
        val icon = children.single().measure(Constraints.fixed(width, height))
        layout(constraints.maxWidth, constraints.maxHeight) {
            icon.placeWithLayer(0, 0) {
                transformOrigin = TransformOrigin(0f, 0f)
                translationX = frame.left
                translationY = frame.top
                scaleX = frame.width / width
                scaleY = artHeight / height
                // Keep the same layer across the bounce. Clip in local
                // coordinates and leave the shared halo outside this layer.
                clip = extended || frame.height < frame.width
                if (clip) {
                    shape = WindowCrop(
                        Rect(0f, 0f, width.toFloat(), frame.height / scaleY),
                        style.launchRadius(frame.size, extended, pageDensity.density) / scaleX,
                        radius * motion.radiusProgress / scaleX, motion.geometryProgress,
                        outline.takeIf { contour != null }, squircle = mask != null, iconContour = contour,
                    )
                }
            }
        }
    }
}

@Composable
internal fun FeatureWindow(
    motion: FeatureFlight,
    viewport: Size,
    windowCorner: Dp,
    showIcon: Boolean,
    content: @Composable () -> Unit,
) {
    val pageDensity = LocalDensity.current
    val style = LocalDeskStyle.current
    val radius = with(pageDensity) { windowCorner.toPx() }
    val outline = rememberCouiOpen17WindowOutline()
    val contour = if (style.contourFor(motion.spanX, motion.spanY) == DeskContour.Smooth)
        rememberCouiOpen17IconContour() else null
    if (showIcon) FeatureWindowIcon(motion, viewport, windowCorner)
    Box(Modifier.fillMaxSize().followHand(motion, viewport, pageDensity.density)) {
        Box(
            Modifier.fillMaxSize().onPlaced {
                if (!motion.mounted && it.size.width > 0 && it.size.height > 0) motion.mounted = true
            }.graphicsLayer {
                val frame = motion.frame(viewport)
                val factor = maxOf(frame.width / viewport.width, frame.height / viewport.height)
                val inset = (viewport.width - frame.width / factor) * .5f
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = factor
                scaleY = factor
                translationX = frame.left - inset * factor
                translationY = frame.top
                alpha = motion.taskAlpha
                clip = !motion.settled
                shape = WindowCrop(
                    Rect(inset, 0f, viewport.width - inset, frame.height / factor),
                    motion.radiusPx(style, viewport, pageDensity.density, radius) / factor,
                    radius * motion.radiusProgress / factor, motion.geometryProgress, outline,
                    iconContour = contour,
                )
            }.background(MaterialTheme.colorScheme.background),
        ) { content() }
    }
}

@Composable
internal fun Modifier.featureWorkspace(motion: FeatureFlight?): Modifier {
    if (motion == null) return this
    val effectFor = rememberCouiOpen17WorkspaceBlur()
    return graphicsLayer {
        scaleX = motion.workspaceScale
        scaleY = scaleX
        alpha = motion.workspaceAlpha
        renderEffect = if (alpha > 0f) effectFor(motion.workspaceBlur) else null
    }
}
