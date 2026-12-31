package com.mi.oruviax.ui.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import com.mi.couiopen17.LocalCouiOpen17ChromeForeground
import com.mi.couiopen17.LocalCouiOpen17Effects
import com.mi.couiopen17.couiOpen17AnimationLevel
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.navigationevent.NavigationEventTransitionState.InProgress
import androidx.navigationevent.compose.NavigationEventState
import com.mi.couiopen17.BottomBarHostHeight
import com.mi.couiopen17.BottomBarRouteHiddenOffset
import com.mi.couiopen17.couiOpen17BottomBarHidden
import com.mi.oruviax.ui.LocalAppearance
import com.mi.oruviax.ui.Slot
import com.mi.oruviax.ui.winter.BarSnowLayer
import com.mi.uifoundation.LocalBottomBarContentOpacity
import com.mi.uifoundation.LocalBottomBarRouteManaged
import com.mi.uifoundation.LocalSnowSurface
import com.mi.uifoundation.SnowSurface
import kotlinx.coroutines.flow.filterNotNull

// ONextBox ee2d691, BottomChromeRouteMotion and FeatureChromeLayer.
private val barTween = tween<Float>(360, easing = CubicBezierEasing(.4f, 0f, .6f, 1f))

// The pager owns the backdrop, while the navigation layer drives the bar.
// Share the same spring for the shadow, including interrupted predictive backs.
internal val LocalBottomBarRouteAlpha = compositionLocalOf<Animatable<Float, AnimationVector1D>?> { null }

/** The full-width route host includes empty insets. Only its visible material shields icons. */
internal class FeatureBarBounds {
    private var owner: SnowSurface? = null
    private var material: LayoutCoordinates? = null

    fun contains(rootPosition: Offset): Boolean {
        val node = material?.takeIf { it.isAttached } ?: return false
        // Resolve on touch so the route slide, workspace scale, jelly and folder collapse
        // are all included even when graphics layers move without a new layout pass.
        val point = node.localPositionOf(node.findRootCoordinates(), rootPosition)
        val width = node.size.width.toFloat()
        val height = node.size.height.toFloat()
        if (point.x !in 0f..<width || point.y !in 0f..<height) return false
        if (owner?.capsule != true) return true
        val radius = minOf(width, height) * .5f
        val dx = point.x - point.x.coerceIn(radius, width - radius)
        val dy = point.y - point.y.coerceIn(radius, height - radius)
        return dx * dx + dy * dy <= radius * radius
    }

    @Composable
    fun Track(content: Slot) {
        // All three bars mark their actual surface for snow, even when snow is disabled.
        val snow = LocalSnowSurface.current
        val report = remember(this, snow) {
            { key: SnowSurface, coordinates: LayoutCoordinates? ->
                if (coordinates != null || owner === key) {
                    owner = if (coordinates == null) null else key
                    material = coordinates
                }
                snow?.invoke(key, coordinates)
                Unit
            }
        }
        CompositionLocalProvider(LocalSnowSurface provides report, content = content)
    }
}

@Composable
internal fun BottomBarRouteLayer(
    modifier: Modifier,
    atRoot: Boolean,
    transitioning: Boolean,
    gesture: NavigationEventState<*>?,
    flight: FeatureFlight?,
    featureBar: FeatureBarBounds,
    content: Slot,
) {
    val collapsed = couiOpen17BottomBarHidden()
    // The launch window is pushed before its opening spring. Keep the material
    // under it until it covers the workspace, including a cancelled return.
    val show = !collapsed && (atRoot || flight?.settled == false)
    val appearance = LocalAppearance.current
    val floating = appearance.floatingBar
    val c17 = appearance.usesCouiGlassBar
    val effects = LocalCouiOpen17Effects.current
    val blur = c17 && effects.animationBlur && effects.backgroundBlur
    val regular = couiOpen17AnimationLevel?.let { it < 0 || it in 1..2 } ?: true
    val scale = remember { Animatable(if (show) 1f else 0f) }
    val focus = remember { Animatable(if (show) 1f else 0f) }
    val visibility = LocalBottomBarRouteAlpha.current ?: remember { Animatable(if (show) 1f else 0f) }
    // .301 COUIBottomFloatingNavigationBarMenuView drives separate alpha, scale and
    // foreground blur springs. All three are seekable during predictive back.
    LaunchedEffect(show, gesture, collapsed, c17, regular, visibility) {
        if (gesture != null && !collapsed) {
            // Interrupt an in-flight hide without jumping to either endpoint.
            val start = visibility.value
            val startScale = scale.value
            val startFocus = focus.value
            snapshotFlow { (gesture.transitionState as? InProgress)?.latestEvent?.progress }
                .filterNotNull().collect { progress ->
                    val t = progress.coerceIn(0f, 1f)
                    visibility.snapTo(start + (1f - start) * t)
                    if (c17) {
                        scale.snapTo(startScale + (1f - startScale) * t)
                        focus.snapTo(startFocus + (1f - startFocus) * t)
                    }
                }
        } else if (c17) {
            val target = if (show) 1f else 0f
            fun motion(response: Float, bounce: Float = 0f) = spring<Float>(
                dampingRatio = 1f - bounce, stiffness = 39.47842f / (response * response),
                visibilityThreshold = .001f,
            )
            launch { scale.animateTo(target, if (regular) motion(.35f, .35f) else motion(.45f, .30f)) }
            launch { focus.animateTo(target, motion(.30f)) }
            visibility.animateTo(target, motion(if (regular) .20f else .25f))
        } else {
            visibility.animateTo(if (show) 1f else 0f, barTween)
        }
    }
    val arrived by remember(visibility) { derivedStateOf { visibility.value == 1f } }
    val interactive = atRoot && !transitioning && !collapsed && arrived
    var heightPx by remember { mutableIntStateOf(0) }
    val opacity = remember(flight, visibility, c17) {
        { (if (c17) 1f else visibility.value) * (flight?.workspaceAlpha ?: 1f) }
    }
    CompositionLocalProvider(
        LocalCouiOpen17ChromeForeground provides LocalCouiOpen17ChromeForeground.current.then(
            if (!blur) Modifier else Modifier.graphicsLayer {
                val radius = 30f * (1f - focus.value.coerceIn(0f, 1f))
                renderEffect = if (radius > .01f && visibility.value > 0f) {
                    BlurEffect(radius, radius, TileMode.Clamp)
                } else null
            }
        ),
        LocalBottomBarRouteManaged provides true,
        LocalBottomBarContentOpacity provides opacity,
    ) {
        // Never blur or fade the material with the workspace. Filtering its
        // parent breaks the vendor backdrop and attenuates the rim twice.
        Box(modifier.fillMaxSize().graphicsLayer {
            val v = visibility.value
            scaleX = flight?.workspaceScale ?: 1f
            scaleY = scaleX
            compositingStrategy = CompositingStrategy.ModulateAlpha
            alpha = if (v == 0f) 0f else 1f
            val travel = when {
                c17 -> 0f
                floating -> BottomBarRouteHiddenOffset.toPx()
                heightPx > 0 -> heightPx.toFloat()
                else -> BottomBarHostHeight.toPx()
            }
            translationY = if (v == 0f) size.height else scaleY * (1f - v) * travel
        }) {
            BarSnowLayer(Page.Main, interactive) {
                Box(
                    Modifier.fillMaxSize().imePadding().then(if (interactive) Modifier else Modifier.clearAndSetSemantics { }),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    // Block only the moving bar's hit region. The rest of the
                    // screen still belongs to the page and its back gesture.
                    val transform = if (!c17) Modifier else Modifier.graphicsLayer {
                        // Modulate the glass directly. Offscreen filtering here would break
                        // vendor backdrop sampling and render the chrome twice during flight.
                        scaleX = .8f + .2f * scale.value
                        scaleY = scaleX
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                        alpha = visibility.value.coerceIn(0f, 1f)
                    }
                    Box(transform.onSizeChanged { heightPx = it.height }.then(
                        if (interactive) Modifier else Modifier.pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                            }
                        },
                    )) { featureBar.Track(content) }
                }
            }
        }
    }
}
