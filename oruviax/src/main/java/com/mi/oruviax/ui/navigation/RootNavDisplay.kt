// Adapted from MiToverG422/ONextBox (ee2d691), ui/RootNavDisplay.kt
package com.mi.oruviax.ui.navigation

import android.view.RoundedCorner
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.rememberNavigationEventState
import com.mi.uifoundation.SmoothCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import androidx.navigation3.runtime.NavEntry
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.NavigationEventTransitionState.InProgress
import com.mi.oruviax.ui.DeskDragOverlay
import com.mi.oruviax.ui.LocalAppearance
import com.mi.oruviax.ui.Slot
import com.mi.couiopen17.LocalCouiOpen17Effects
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlin.math.abs

private data class PageInfo(val key: Any) : NavigationEventInfo()

/** A windowed surface has its own system crop. Null allows the launcher fallback on full screen. */
internal fun pageCornerRadiusPx(windowed: Boolean, vararg corners: Int): Int? {
    if (windowed) return 0
    // The page transform accepts a single radius, so avoid over-clipping asymmetric panels.
    return corners.filter { it > 0 }.minOrNull()
}

@Composable
private fun pageCornerRadius(): Dp? {
    val activity = LocalActivity.current
    val view = LocalView.current
    val viewport = LocalWindowInfo.current.containerSize
    val windowed = activity?.isInMultiWindowMode == true || activity?.isInPictureInPictureMode == true
    val root = view.rootWindowInsets
    val radius = remember(activity, viewport, windowed, root) {
        // The decor may not have received its initial insets yet. Metrics describe
        // this window on this display, including rotation and compatibility bounds.
        val insets = root ?: activity?.windowManager?.currentWindowMetrics?.windowInsets
        pageCornerRadiusPx(
            windowed,
            insets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0,
            insets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius ?: 0,
            insets?.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)?.radius ?: 0,
            insets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius ?: 0,
        )
    } ?: return null
    return with(LocalDensity.current) { radius.toDp() }
}

private class RootPageLayer<T : Any>(entry: NavEntry<T>, start: Float, order: Int) {
    var entry by mutableStateOf(entry)
    val offset = Animatable(start)
    var target by mutableFloatStateOf(start)
    var order by mutableIntStateOf(order)
    // Animatable clears its velocity on cancellation; keep it for the next motion.
    var velocity = 0f
}

/** Single-pane root pages, with physical offsets instead of eased timeline fractions. */
@Composable
internal fun <T : Any> RootNavDisplay(
    entries: List<NavEntry<T>>,
    featureHost: FeatureLaunchHost,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    handleBack: Boolean = true,
    clipPageCorners: Boolean,
    bottomBar: Slot? = null,
    onTransitionRunningChanged: (Boolean) -> Unit = {},
) {
    // Each page already has one decorated NavEntry. Keep outgoing entries alive until
    // their spring finishes, including when a predictive back gesture is cancelled.
    val entry = entries.last()
    val previousEntry = entries.getOrNull(entries.lastIndex - 1)
    val stackKeys = entries.map { it.contentKey }
    val navigationState = key(handleBack) {
        rememberNavigationEventState(
            currentInfo = PageInfo(entry.contentKey),
            backInfo = stackKeys.dropLast(1).map(::PageInfo),
        )
    }
    val featureBar = remember { FeatureBarBounds() }
    val flights = featureHost.flights.toList()
    val flight = flights.lastOrNull()
    val returning = flight != null && flight.target !in stackKeys
    NavigationBackHandler(
        state = navigationState,
        isBackEnabled = handleBack && (previousEntry != null || returning),
        // During a return the *live* stack may already contain a new, unplaced task.
        onBackCompleted = { if (handleBack) featureHost.pop() },
    )

    // System back and in-page swipes share this dispatcher. Always handle completion,
    // even when the user has opted out of the interactive preview.
    val appearance = LocalAppearance.current
    val iconMotion = animate && appearance.style.isCoui
    val canPreview = appearance.predictiveBack && handleBack && previousEntry != null
    val dragging by remember(canPreview, navigationState) {
        derivedStateOf { canPreview && navigationState.transitionState is InProgress }
    }
    val currentKey by rememberUpdatedState(entry.contentKey)
    val currentDragging by rememberUpdatedState(dragging)
    val layers = remember(featureHost) {
        mutableStateListOf<RootPageLayer<T>>().apply {
            // A restored launcher page needs the real grid underneath it, including
            // the original scroll position and the new window's measured anchors.
            entries.forEachIndexed { index, page ->
                val covered = page.contentKey == flight?.target && index != entries.lastIndex
                if (page.contentKey == flight?.source || covered || index == entries.lastIndex) {
                    add(RootPageLayer(page, if (covered) RootCoveredPageOffset else 0f, index))
                }
            }
        }
    }
    val previousKeys = remember { mutableListOf<Any>().apply { addAll(stackKeys) } }
    val featureDrag = dragging && entry.contentKey == flight?.target
    TrackFeatureBackStart(flight?.takeIf { canPreview && entry.contentKey == it.target })
    val transitionRunning by remember(layers, entry.contentKey, dragging, flights, returning) {
        derivedStateOf {
            dragging || returning || flights.size > 1 || flight?.settled == false || layers.any {
                val k = it.entry.contentKey
                (k != entry.contentKey && k != flight?.source && k != flight?.target) ||
                    it.offset.isRunning || abs(it.offset.value - it.target) >= 0.001f
            }
        }
    }
    // Observe here, in composition: a SideEffect-only read is not subscribed to
    // the final layer removal / isRunning change from the BoxWithConstraints scope.
    val reportedTransitionRunning = transitionRunning
    SideEffect {
        featureHost.syncInput(enabled = iconMotion && !reportedTransitionRunning, displayedFlight = flight.takeIf { iconMotion })
        onTransitionRunningChanged(reportedTransitionRunning)
    }

    fun ensureLayer(page: NavEntry<T>, start: Float): RootPageLayer<T> =
        layers.firstOrNull { it.entry.contentKey == page.contentKey } ?: RootPageLayer(
            page, start, stackKeys.indexOf(page.contentKey).coerceAtLeast(0),
        ).also { layers.add(it) }

    SideEffect {
        layers.forEach { layer ->
            entries.firstOrNull { it.contentKey == layer.entry.contentKey }?.let { layer.entry = it }
        }
        val start = when {
            !animate || entry.contentKey == flight?.target -> 0f
            entry.contentKey in previousKeys -> RootCoveredPageOffset
            else -> 1f
        }
        ensureLayer(entry, start)
        run {
            layers.forEach { layer ->
                val index = stackKeys.indexOf(layer.entry.contentKey)
                if (index >= 0) layer.order = index
                layer.target = when {
                    layer.entry.contentKey == flight?.source -> 0f
                    index < 0 && flights.any { it.target == layer.entry.contentKey } -> 0f
                    layer.entry.contentKey == entry.contentKey -> 0f
                    index >= 0 -> RootCoveredPageOffset
                    else -> 1f
                }
            }
            if (!animate && !dragging) layers.removeAll { it.entry.contentKey != entry.contentKey }
        }
        previousKeys.clear()
        previousKeys.addAll(stackKeys)
    }

    fun removeFinishedLayers() {
        val current = layers.firstOrNull { it.entry.contentKey == currentKey } ?: return
        // A prediction still needs the covered page, but an older popped
        // sheet can finish sliding offscreen during that gesture. Its offset
        // effect won't restart when an icon return takes over. Leaving that
        // sheet mounted would keep its full-screen input blocker alive.
        val currentSettled = !currentDragging && !current.offset.isRunning && abs(current.offset.value) < 0.001f
        val outgoingMoving = layers.any { it.target == 1f && it.offset.isRunning }
        layers.removeAll { layer ->
            featureHost.flights.none { it.source == layer.entry.contentKey || it.target == layer.entry.contentKey } &&
                layer !== current && !layer.offset.isRunning && (
                (layer.target == 1f && abs(layer.offset.value - 1f) < 0.001f) ||
                    (layer.target == RootCoveredPageOffset && currentSettled && !outgoingMoving)
                )
        }
    }

    // Key by window, not foreground position. Starting B must not restart A's
    // close. Reopening A cancels only A's close and reuses its decorated entry.
    for (motion in flights) key(motion) {
        val closing = motion.target !in stackKeys
        val preview = motion === flight && featureDrag
        val orphaned = !iconMotion || motion.source !in stackKeys || (!closing && motion !== flight)
        LaunchedEffect(closing, preview, orphaned, if (preview) motion.swipeSerial else 0) {
            if (orphaned) {
                featureHost.flights.remove(motion)
                if (closing) layers.removeAll { it.entry.contentKey == motion.target }
                return@LaunchedEffect
            }
            // First placement is not part of the opening spring.
            if (!closing) snapshotFlow { motion.mounted }.first { it }
            if (motion.mounted) motion.settle(closing, navigationState.takeIf { preview })
            if (closing && featureHost.isPopped(motion)) {
                // Once the front icon lands, hand all residual exits back to their
                // resting tiles together. A later same-frame launch takes precedence.
                // An unplaced task has never taken control of the workspace.
                // Aborting it must leave the previous window's close in flight.
                val finished = if (motion.mounted && featureHost.flight === motion) {
                    featureHost.flights.filter(featureHost::isPopped)
                } else listOf(motion)
                featureHost.flights.removeAll(finished)
                layers.removeAll { layer -> finished.any { it.target == layer.entry.contentKey } }
            }
        }
    }

    LaunchedEffect(dragging, navigationState, entry.contentKey, previousEntry?.contentKey, featureDrag) {
        if (!dragging || previousEntry == null || featureDrag || returning) return@LaunchedEffect
        val front = ensureLayer(entry, 0f)
        val behind = ensureLayer(previousEntry, RootCoveredPageOffset)
        front.offset.stop()
        behind.offset.stop()
        val frontStart = front.offset.value
        val behindStart = behind.offset.value
        var lastTime = System.nanoTime()
        snapshotFlow { navigationState.transitionState }.collectLatest { state ->
            if (state !is InProgress) return@collectLatest
            val progress = state.latestEvent.progress
            val frontNext = rootGesturePageOffset(frontStart, 1f, progress)
            val behindNext = rootGesturePageOffset(behindStart, 0f, progress)
            val now = System.nanoTime()
            val elapsed = (now - lastTime) / 1_000_000_000f
            if (elapsed >= 0.001f) {
                front.velocity = ((frontNext - front.offset.value) / elapsed).coerceIn(-6f, 6f)
                behind.velocity = ((behindNext - behind.offset.value) / elapsed).coerceIn(-6f, 6f)
            }
            lastTime = now
            front.offset.snapTo(frontNext)
            behind.offset.snapTo(behindNext)
        }
    }

    val physicalCorner = if (clipPageCorners || flight != null) pageCornerRadius() else null
    val corner = if (clipPageCorners) physicalCorner ?: 0.dp else 0.dp
    // Only the workspace behind the moving sheet is blurred. Reuse the effects as the
    // user scrubs a predictive-back gesture, leaving button and toolbar materials alone.
    val blurWorkspace = appearance.style.isCoui && LocalCouiOpen17Effects.current.animationBlur
    val blurSteps = remember(blurWorkspace) {
        if (blurWorkspace) List(12) { BlurEffect(it + 1f, it + 1f, TileMode.Clamp) } else emptyList()
    }
    val featureCorner = if (flight != null) physicalCorner ?: 30.dp else 0.dp
    val background = androidx.compose.material3.MaterialTheme.colorScheme.background
    val display = if (iconMotion) modifier.featureReturnInput(featureHost, featureBar) else modifier
    BoxWithConstraints(modifier = if (flight != null) display.background(background) else display) {
        val width = constraints.maxWidth.coerceAtLeast(1).toFloat()
        val viewport = Size(width, constraints.maxHeight.coerceAtLeast(1).toFloat())
        // The new icon also outranks a nested sheet still exiting above a
        // closing sibling. Keep regular push/pop order within one window.
        val promoted = flight?.target?.takeIf { flights.size > 1 && it == entry.contentKey }
        val orderedLayers = layers.sortedWith(compareBy<RootPageLayer<T>> {
            if (it.entry.contentKey == promoted) Int.MAX_VALUE else it.order
        }.thenBy { layer ->
            flights.indexOfFirst { it.target == layer.entry.contentKey }
        })
        val top = orderedLayers.lastOrNull()
        val rootKey = stackKeys.first()
        val rootFlight = flight?.takeIf { it.source == rootKey }
        orderedLayers.forEachIndexed { drawOrder, layer ->
            key(layer.entry.contentKey) {
                val layerKey = layer.entry.contentKey
                val owner = remember(featureHost) {
                    flights.firstOrNull { it.source == layerKey }?.anchor?.owner ?: FeatureOwner(featureHost, layerKey)
                }
                val workspace = flight?.takeIf { it.source == layerKey }
                val window = flights.firstOrNull { it.target == layerKey }
                val outgoing = window != null && layerKey !in stackKeys
                val followsGesture = rootLayerFollowsGesture(
                    layerKey, entry.contentKey, previousEntry?.contentKey, dragging && !featureDrag && !returning,
                )
                // A normal subpage may still be sliding out when the same route
                // opens from an icon. Only one transform can own its position.
                // On a double pop the *parent* is already sliding back into place.
                // Preserve that movement through its own close, including the icon.
                val iconControlsPosition = window != null && layerKey == entry.contentKey &&
                    !window.settled && !dragging
                LaunchedEffect(layer.target, followsGesture, animate, iconControlsPosition) {
                    if (followsGesture) return@LaunchedEffect
                    if (iconControlsPosition) {
                        layer.offset.snapTo(0f)
                    } else if (animate) {
                        layer.offset.animateTo(
                            layer.target,
                            animationSpec = RootPageSpring,
                            initialVelocity = layer.velocity,
                        ) { layer.velocity = velocity }
                    } else {
                        layer.offset.snapTo(layer.target)
                    }
                    layer.velocity = 0f
                    removeFinishedLayers()
                }
                val lifecycle = rememberLifecycleOwner(
                    maxLifecycle = if (layer.entry.contentKey == entry.contentKey &&
                        !dragging && !returning && !layer.offset.isRunning && window?.settled != false) Lifecycle.State.RESUMED
                    else Lifecycle.State.STARTED,
                )
                val rounded = if (!iconControlsPosition && corner > 0.dp && layer === top &&
                    (dragging || layer.offset.isRunning)) {
                    Modifier.clip(SmoothCornerShape(corner, leftOnly = true))
                } else Modifier
                val blocked = layerKey != entry.contentKey || returning || window?.settled == false || featureDrag
                // The hit path is fixed at DOWN. A blocker added after pop cannot
                // cancel a press already held by a button inside the outgoing page.
                val token by rememberUpdatedState(remember(blocked) { if (blocked) null else Any() })
                val input = Modifier.pointerInput(featureHost, layerKey, navigationState) {
                    awaitPointerEventScope {
                        var pressToken: Any? = null
                        while (true) {
                            val changes = awaitPointerEvent(PointerEventPass.Initial).changes
                            if (changes.none { it.previousPressed }) pressToken = token
                            if (pressToken == null || pressToken !== token || !featureHost.isTop(layerKey) ||
                                (featureHost.flight?.target == layerKey && navigationState.transitionState is InProgress)
                            ) {
                                pressToken = null
                                changes.forEach { it.consume() }
                            }
                        }
                    }
                }
                // A parked source must not leak clickable nodes to accessibility.
                val invisible by remember(window) { derivedStateOf { window != null && window.taskAlpha <= 0f } }
                val parked = when {
                    workspace != null || returning || invisible ||
                        (window != null && layerKey != entry.contentKey) -> Modifier.clearAndSetSemantics { }
                    blocked && window != null -> Modifier.semantics { hideFromAccessibility() }
                    else -> Modifier
                }
                Box(
                    Modifier.fillMaxSize()
                        .then(input)
                        .then(parked)
                        .zIndex(drawOrder.toFloat())
                        .graphicsLayer {
                            val offset = if (animate && !iconControlsPosition) layer.offset.value else 0f
                            translationX = offset * width
                            val step = (offset / RootCoveredPageOffset * blurSteps.size).toInt()
                            renderEffect = if (layer !== top) blurSteps.getOrNull(step - 1) else null
                        }
                        .then(rounded),
                ) {
                    CompositionLocalProvider(LocalLifecycleOwner provides lifecycle, LocalFeatureOwner provides owner) {
                        if (window != null) {
                            FeatureWindow(window, viewport, featureCorner, showIcon = rootFlight == null) {
                                layer.entry.Content()
                            }
                        } else {
                            Box(
                                Modifier.fillMaxSize().featureWorkspace(workspace)
                                    .onGloballyPositioned { owner.layout = it },
                            ) { layer.entry.Content() }
                        }
                    }
                    if (top != null && layer !== top && workspace == null && !outgoing) {
                        Box(
                            Modifier.fillMaxSize()
                                .graphicsLayer {
                                    alpha = (1f - top.offset.value.coerceIn(0f, 1f)) *
                                        .5f
                                }
                                .background(Color.Black),
                        )
                    }
                }
            }
        }
        // Launch/return icons sit below the bar and all task surfaces. A parked
        // root has index -1, so its bar stays below the first mounted page (0).
        val rootIndex = orderedLayers.indexOfFirst { it.entry.contentKey == rootKey }
        if (rootFlight != null) {
            Box(Modifier.fillMaxSize().zIndex(rootIndex + .5f)) {
                for (motion in flights) key(motion) {
                    val offset = if (motion.target in stackKeys) null else
                        orderedLayers.firstOrNull { it.entry.contentKey == motion.target }?.offset?.asState()
                    FeatureWindowIcon(motion, viewport, featureCorner, offset)
                }
            }
        }
        if (bottomBar != null) {
            val follow = dragging && previousEntry?.contentKey == rootKey && rootFlight == null
            BottomBarRouteLayer(
                modifier = Modifier.zIndex(rootIndex + .75f),
                atRoot = stackKeys.size == 1,
                transitioning = reportedTransitionRunning,
                gesture = if (follow) navigationState else null,
                flight = rootFlight,
                featureBar = featureBar,
                content = bottomBar,
            )
        }
        // A live drag belongs above the header and the bar (root + .75),
        // but below the next page (root + 1). Keep it out of nested navigators.
        if (rootKey == Page.Main.name) {
            DeskDragOverlay(Modifier.zIndex(rootIndex + .875f))
        }
    }
}
