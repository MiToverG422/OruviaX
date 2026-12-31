package com.mi.oruviax.ui.winter

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.withSave
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.repeatOnLifecycle
import com.mi.oruviax.ui.Slot
import com.mi.oruviax.ui.navigation.Page
import com.mi.oruviax.ui.season.SeasonOverlay
import com.mi.oruviax.ui.LocalDeskDepth
import com.mi.oruviax.ui.DeskDepth
import com.mi.oruviax.ui.season.EffectAmount
import com.mi.oruviax.ui.season.SolarSeason
import com.mi.uifoundation.LocalBottomBarContentOpacity
import com.mi.uifoundation.LocalBottomBarRouteManaged
import com.mi.uifoundation.LocalPreviewTextPlaceholders
import com.mi.uifoundation.LocalSnowSurface
import com.mi.uifoundation.SnowSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs

// Snow on the bar is painted outside its blur layer. Fade it together with
// falling particles so a sharp white ridge cannot float over an obscured bar.
private fun DeskDepth?.seasonOpacity(): Float {
    val focus = this?.progress ?: 0f
    val folder = this?.folderMotion?.fade?.value ?: 0f
    return (1f - maxOf(focus, folder)).coerceIn(0f, 1f)
}

/** One bounded field for the whole activity. A nested page never borrows the main bar's snow. */
internal class WinterState {
    val field = Snowfall()
    private val banks = mutableMapOf<Page, SnowBank>()
    fun bank(page: Page) = banks.getOrPut(page) { SnowBank() }
}

@Composable
internal fun rememberWinterState(enabled: Boolean, amount: EffectAmount): WinterState? {
    if (!enabled) return null
    val winter = remember { WinterState() }
    SideEffect { winter.field.amount = amount }
    return winter
}

private class WinterLayers(val state: WinterState, val page: Page, val painter: SnowPainter) {
    var active: SurfaceHost? = null
}

private val LocalWinterLayers = compositionLocalOf<WinterLayers?> { null }

private class SurfaceHost(
    private val bank: SnowBank,
    val units: Density,
    private val insets: WindowInsets,
    private val direction: LayoutDirection,
) {
    val density = units.density
    var origin: LayoutCoordinates? = null
    private var owner: SnowSurface? = null
    private var restSize = IntSize.Zero
    private var shake: SnowShake? = null
    private var last: Rect? = null
    val current get() = if (owner == null) null else bank
    var redraw by mutableIntStateOf(0)
        private set
    private var sequence = 0
    fun invalidate() { redraw = ++sequence }

    fun stopShake() { shake = null }

    fun sampleMotion(dt: Float, enabled: Boolean) {
        val motion = owner?.motion
        if (!enabled || motion?.active != true) return stopShake()
        val bounds = last ?: return
        val inertia = shake ?: SnowShake().also { shake = it }
        // Scale rates act on unscaled distances. The bank already uses the stretched bounds.
        inertia.step(
            bank, dt, motion.velocityX / density, motion.velocityY / density,
            motion.stretchRateX * restSize.width / bounds.width,
            motion.stretchRateY * restSize.height / bounds.height,
        )
    }

    private fun boundsOf(material: LayoutCoordinates): Rect? {
        val layer = origin ?: return null
        if (!layer.isAttached || !material.isAttached ||
            layer.findRootCoordinates() !== material.findRootCoordinates()) return null
        // The outer route can move completely off screen. Only clip to the local safe area.
        val bounds = layer.localBoundingBoxOf(material, clipBounds = false)
        return Rect(
            maxOf(bounds.left, insets.getLeft(units, direction).toFloat()),
            maxOf(bounds.top, insets.getTop(units).toFloat()),
            minOf(bounds.right, (layer.size.width - insets.getRight(units, direction)).toFloat()),
            minOf(bounds.bottom, (layer.size.height - insets.getBottom(units)).toFloat()),
        )
    }

    val report: (SnowSurface, LayoutCoordinates?) -> Unit = { key, material ->
        val bounds = material?.let(::boundsOf)
        if (bounds == null || bounds.width < 22f * density || bounds.height <= 1f) {
            if (owner === key) {
                stopShake()
                bank.release(cancel = true)
                owner = null
                last = null
                invalidate()
            }
        } else if (owner !== key || bounds != last) {
            if (owner !== key) stopShake()
            owner = key
            restSize = material.size
            last = bounds
            val radius = if (key.capsule) minOf(bounds.width, bounds.height) * .5f else 0f
            bank.place(bounds.left / density, bounds.top / density, bounds.right / density, radius / density)
            invalidate()
        }
    }
}

@Composable
internal fun WinterScene(
    state: WinterState?, page: Page, dark: Boolean, switching: Boolean,
    modifier: Modifier = Modifier, season: SolarSeason? = null,
    amount: EffectAmount = EffectAmount.Default, content: Slot,
) {
    val layers = if (state != null) {
        val painter = remember(dark) { SnowPainter(dark) }
        remember(state, page, painter) { WinterLayers(state, page, painter) }
    } else null
    // A shrinking or hidden bar is not a landing surface. Keep the airborne clock
    // running across the entire transition, including changes in the page density.
    val currentLayers by rememberUpdatedState(if (switching) null else layers)
    val frame = remember { mutableIntStateOf(0) }
    val field = state?.field
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val window = LocalWindowInfo.current
    val haptics = LocalHapticFeedback.current
    val bars = WindowInsets.systemBars
    // A focusable Popup or Dialog borrows input, but the activity remains visible.
    if (field != null) LaunchedEffect(field, lifecycle, bars, window) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var previous = withInfiniteAnimationFrameNanos { it }
            while (isActive) {
                val moving = coroutineContext[MotionDurationScale]?.scaleFactor != 0f
                // Match the display clock. Never sleep between active frames or queue missed frames.
                if (!moving && currentLayers?.active?.current?.playing != true) delay(50L)
                val now = withInfiniteAnimationFrameNanos { it }
                val dt = (now - previous).coerceIn(0L, 66_000_000L) * 1e-9f
                previous = now
                val host = currentLayers?.active
                val surface = host?.current
                if (!moving && surface?.playing != true) continue
                val revision = surface?.revision ?: -1
                if (moving) {
                    host?.sampleMotion(dt, window.isWindowFocused)
                    field.step(dt, surface)
                    frame.intValue++
                }
                if (host == null || surface == null) continue
                if (surface.playing) {
                    surface.step(dt, field.height, field.width, bars.getTop(host.units) / host.density)
                    host.invalidate()
                } else if (surface.revision != revision) {
                    host.invalidate()
                }
            }
        }
    }
    val depth = LocalDeskDepth.current
    val blocked = depth?.editor?.let { it.editing || it.folder != null || it.drag != null } == true
    // Removing a parent pointer node cancels the whole hit path, including
    // the long press that just opened the shortcut. Keep it mounted.
    val allowSnow = androidx.compose.runtime.rememberUpdatedState(!blocked && window.isWindowFocused && !switching)
    val input = if (layers != null) Modifier.snowGestures(layers, allowSnow) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    } else Modifier
    // Keep the navigation tree at the same call site across toggles and date changes.
    CompositionLocalProvider(LocalWinterLayers provides layers) {
        Box(input.then(modifier).fillMaxSize()) {
            content()
            // Keep the physics clock running through menu and folder transitions.
            val particles = Modifier.matchParentSize().graphicsLayer {
                alpha = depth.seasonOpacity()
            }
            if (layers == null || field == null) {
                if (season != null) SeasonOverlay(season, dark, particles, amount = amount)
                return@Box
            }
            Canvas(particles.testTag("winterSnowfall")) {
                // Switching kits changes dp even if the pixel size of the window stays the same.
                val unit = density
                field.resize(size.width / unit, size.height / unit)
                // Keep simulating while hidden, but only observe frames when the snow is visible.
                if (depth.seasonOpacity() == 0f) return@Canvas
                frame.intValue
                val top = bars.getTop(this).toFloat()
                val bottom = size.height - bars.getBottom(this)
                drawContext.canvas.nativeCanvas.withSave {
                    clipRect(0f, top, width.toFloat(), bottom)
                    scale(unit, unit)
                    layers.painter.drawFlakes(this, field, top / unit, bottom / unit)
                }
            }
        }
    }
}

/** Place inside the route's transform. Covered pages retain a still image of their own snow. */
@Composable
internal fun BarSnowLayer(page: Page, interactive: Boolean, content: Slot) {
    val layers = LocalWinterLayers.current
    if (LocalPreviewTextPlaceholders.current) {
        content()
        return
    }
    val density = LocalDensity.current
    val safeArea = WindowInsets.safeDrawing
    val direction = LocalLayoutDirection.current
    val host = remember(layers?.state, page, density, safeArea, direction) {
        layers?.let { SurfaceHost(it.state.bank(page), density, safeArea, direction) }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    if (interactive && layers?.page == page && host != null &&
        lifecycle.currentStateAsState().value == Lifecycle.State.RESUMED) {
        DisposableEffect(layers, host) {
            layers.active = host
            onDispose {
                if (layers.active === host) layers.active = null
                host.stopShake()
                if (host.current?.held != null) {
                    host.current?.release(cancel = true)
                    host.invalidate()
                }
            }
        }
    }
    val opacity = if (LocalBottomBarRouteManaged.current) LocalBottomBarContentOpacity.current else null
    val bars = WindowInsets.systemBars
    val placement = if (host == null) Modifier else Modifier.onPlaced { host.origin = it }
    Box(Modifier.fillMaxSize().then(placement)) {
        CompositionLocalProvider(LocalSnowSurface provides host?.report) { content() }
        if (host == null || layers == null) return@Box
        val depth = if (page == Page.Main) LocalDeskDepth.current else null
        Canvas(Modifier.matchParentSize().graphicsLayer {
            alpha = (opacity?.invoke()?.coerceIn(0f, 1f) ?: 1f) * depth.seasonOpacity()
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }) {
            host.redraw
            val bank = host.current ?: return@Canvas
            drawContext.canvas.nativeCanvas.withSave {
                clipRect(0f, bars.getTop(density).toFloat(), width.toFloat(), height - bars.getBottom(density).toFloat())
                scale(host.density, host.density)
                layers.painter.drawBank(this, bank)
            }
        }
    }
}

/** Observe from the parent, so the decorative canvas never masks the page's touch targets. */
private fun Modifier.snowGestures(
    layers: WinterLayers, enabled: androidx.compose.runtime.State<Boolean>, haptic: () -> Unit,
) = pointerInput(layers) {
    val pass = PointerEventPass.Initial
    awaitEachGesture {
        val down = awaitFirstDown(pass = pass)
        if (!enabled.value) return@awaitEachGesture
        val host = layers.active ?: return@awaitEachGesture
        val d = host.density
        val bank = host.current ?: return@awaitEachGesture
        val x = down.position.x / d
        val y = down.position.y / d
        val ball = bank.hit(x, y)
        val slop = viewConfiguration.touchSlop
        if (ball == null && !bank.hasSnowAt(x, y)) return@awaitEachGesture
        val tracker = VelocityTracker().apply { addPointerInputChange(down) }
        var lastMotion = down.uptimeMillis
        var engaged = false
        // Starting on a ball always keeps the original roll, lift and throw gestures.
        val stroke = if (ball == null) SnowStroke(x, down.uptimeMillis) else null
        var sweepX = x
        try {
            if (ball != null) {
                // A moving ball must stay under the finger while the hold is being decided.
                down.consume()
                bank.stop(ball)
                host.invalidate()
            }
            val holdAt = down.uptimeMillis + viewConfiguration.longPressTimeoutMillis
            var remaining = viewConfiguration.longPressTimeoutMillis
            while (enabled.value && layers.active === host && bank === host.current) {
                val event = if (ball != null && !engaged) {
                    withTimeoutOrNull(remaining) { awaitPointerEvent(pass) }
                } else awaitPointerEvent(pass)
                if (!enabled.value || layers.active !== host || bank !== host.current) break
                if (event == null) {
                    bank.grab(ball ?: break, x, y)
                    if (bank.held == null) break
                    engaged = true
                    tracker.resetTracking()
                    haptic()
                    host.invalidate()
                    continue
                }
                val change = event.changes.singleOrNull() ?: break
                if (change.id != down.id || change.isConsumed) break
                // A rolling ball may shatter or leave the shelf between pointer events.
                // Consume the remainder without creating a second ball from the same down.
                if (engaged && bank.held == null) {
                    change.consume()
                    if (!change.pressed) break
                    continue
                }
                tracker.addPointerInputChange(change)
                if (change.pressed && change.position != change.previousPosition) lastMotion = change.uptimeMillis
                if (bank.held == null) {
                    val delta = change.position - down.position
                    val pastSlop = delta.getDistance() >= slop
                    if (stroke != null) {
                        if (stroke.action != SnowStroke.Action.Sweep && abs(delta.y) >= abs(delta.x) && pastSlop) break
                        val end = change.position.x / d
                        when (stroke.sample(end, change.uptimeMillis, pastSlop, change.pressed)) {
                            SnowStroke.Action.Pending -> {
                                if (stroke.started) change.consume()
                                if (!change.pressed) break
                                continue
                            }
                            SnowStroke.Action.Sweep -> {
                                change.consume()
                                if (end != sweepX && abs(delta.y) / d < 28f) {
                                    bank.sweep(sweepX, end, stroke.speed)
                                    host.invalidate()
                                }
                                sweepX = end
                                if (!change.pressed) break
                                continue
                            }
                            SnowStroke.Action.Roll -> Unit
                        }
                    } else {
                        change.consume()
                        if (!change.pressed) break
                        if (!pastSlop) {
                            remaining = holdAt - change.uptimeMillis
                            continue
                        }
                        if (abs(delta.y) >= abs(delta.x)) break
                    }
                    bank.beginRoll(x, ball)
                    if (bank.held == null) break
                    engaged = true
                }
                change.consume()
                // A lifted ball follows the finger. A rolling ball has its own velocity.
                val track = !change.pressed || bank.dragging
                val velocity = if (track && change.uptimeMillis - lastMotion <= 50L) tracker.calculateVelocity() else null
                val vx = (velocity?.x ?: 0f) / d
                val vy = if (bank.dragging) (velocity?.y ?: 0f) / d else 0f
                bank.move(change.position.x / d, change.position.y / d, vx, vy)
                if (bank.held == null) {
                    host.invalidate()
                    break
                }
                if (!change.pressed) {
                    bank.release(vx = vx, vy = vy)
                    host.invalidate()
                    break
                }
                host.invalidate()
            }
        } finally {
            if (bank.held != null) {
                bank.release(cancel = true)
                host.invalidate()
            }
        }
    }
}
