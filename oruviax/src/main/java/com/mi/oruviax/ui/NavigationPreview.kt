package com.mi.oruviax.ui

import android.animation.ValueAnimator
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.mi.couiopen17.CouiOpen17PreviewHost
import com.mi.couiopen17.CouiOpen17Theme
import com.mi.couiopen17.LocalCouiOpen17ChromeShadowProgress
import com.mi.couiopen17.rememberCouiOpen17PreviewBarControl
import com.mi.oruviax.ui.navigation.BottomBarRouteLayer
import com.mi.oruviax.ui.navigation.FeatureBarBounds
import com.mi.oruviax.ui.navigation.LocalBottomBarRouteAlpha
import com.mi.uifoundation.LocalBottomBarContentOpacity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/** The real tab bar controls a local pager. Programmatic swipes bypass tab click haptics. */
@Composable
internal fun NavigationPreview(
    sample: Appearance, dark: Boolean, modifier: Modifier = Modifier, active: Boolean = true,
) {
    val tabs = MainTab.entries
    val pager = rememberPagerState(initialPage = MainTab.Home.ordinal) { tabs.size }
    val scope = rememberCoroutineScope()
    val resumed = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value == Lifecycle.State.RESUMED
    val window = LocalWindowInfo.current
    val motion = scope.coroutineContext[MotionDurationScale]?.scaleFactor != 0f &&
        ValueAnimator.areAnimatorsEnabled() && !touchExplorationEnabled()
    var visible by remember { mutableStateOf(false) }
    val animate = active && motion && resumed && visible
    val playing = animate && window.isWindowFocused
    val touches = remember { PreviewTouches() }
    val modifierWithTour = modifier.observeTouches(touches)
        .onGloballyPositioned { bounds ->
            visible = bounds.size.height > 0 && bounds.boundsInWindow().height >= bounds.size.height * .6f
        }

    // Replace the bar only once the outgoing surface has faded. Two simultaneous
    // instances would also attach two viewport measurements to the same PagerState.
    var shown by remember { mutableStateOf(sample) }
    val reveal = remember { Animatable(1f) }
    LaunchedEffect(sample, animate) {
        if (!animate) {
            shown = sample
            reveal.snapTo(1f)
            return@LaunchedEffect
        }
        if (shown.style != sample.style || shown.barMode != sample.barMode || shown.collapse != sample.collapse ||
            shown.materialFloating != sample.materialFloating || shown.hideLabels != sample.hideLabels) {
            if (shown.barVisible) reveal.animateTo(0f, tween(105)) else reveal.snapTo(0f)
        }
        shown = sample
        if (sample.barVisible && reveal.value != 1f) {
            reveal.animateTo(1f, spring(.86f, 480f))
        }
    }

    val kit = shown.style.kit
    BoxWithConstraints(modifierWithTour.clip(RoundedCornerShape(24.dp))) {
        val scale = shown.style.pageDensity(Density(constraints.maxWidth.coerceAtLeast(1) / 360f))
        CompositionLocalProvider(
            LocalAppearance provides shown,
            LocalDensity provides scale,
            LocalThemePreview provides true,
            LocalBottomBarContentOpacity provides { 1f },
        ) {
            CouiOpen17PreviewHost(Modifier.fillMaxSize().consumeWindowInsets(WindowInsets.safeDrawing),
                interactiveBar = true) {
                kit.Theme(dark, shown.accent) {
                    val surface = if (shown.style.isCoui) CouiOpen17Theme.surface
                        else MaterialTheme.colorScheme.surfaceContainer
                    val palette = kit.palette
                    val inset by animateDpAsState(if (sample.barVisible) 76.dp else 0.dp,
                        tween(if (motion) 290 else 0), label = "previewHeadingInset")
                    CompositionLocalProvider(LocalPalette provides palette) {
                        PreviewPage(shown, dark, surface, tabs[pager.targetPage],
                            { page -> if (active) scope.launch { pager.animateScrollToPage(page) } },
                            interactiveBar = true,
                            barModifier = Modifier.graphicsLayer {
                                val t = reveal.value
                                alpha = t.coerceIn(0f, 1f)
                                scaleX = .92f + .08f * t
                                scaleY = scaleX
                                translationY = (1f - t) * 14.dp.toPx()
                            }) {
                            TabTour(pager, playing && shown == sample, shown, touches)
                            HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = active && sample.canSwipe) { index ->
                                Box(Modifier.fillMaxSize().padding(bottom = inset), contentAlignment = Alignment.Center) {
                                    BasicText(stringResource(tabs[index].title), Modifier.graphicsLayer {
                                        val away = abs(pager.getOffsetDistanceInPages(index)).coerceAtMost(1f)
                                        alpha = 1f - away
                                        scaleX = 1f - .12f * away
                                        scaleY = scaleX
                                    }, style = TextStyle(palette.foreground, 23.sp, FontWeight.SemiBold))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Use the same bottom-exit spring, blur, shadow and hit testing as the main navigation. */
@Composable
internal fun PreviewBarRouteLayer(content: Slot) {
    val visibility = remember { Animatable(1f) }
    CompositionLocalProvider(
        LocalBottomBarRouteAlpha provides visibility,
        LocalCouiOpen17ChromeShadowProgress provides { visibility.value.coerceIn(0f, 1f) },
    ) {
        BottomBarRouteLayer(
            modifier = Modifier, atRoot = true, transitioning = false,
            gesture = null, flight = null, featureBar = remember { FeatureBarBounds() }, content = content,
        )
    }
}

@Composable
private fun TabTour(pager: PagerState, playing: Boolean, settings: Appearance, touches: PreviewTouches) {
    // Only the scoped COUI host has a controller. Hidden bars, "Off" and MD3E
    // retain the normal page tour and never invent a collapse direction.
    val collapse = rememberCouiOpen17PreviewBarControl()
    var direction by remember { mutableIntStateOf(-1) }
    LaunchedEffect(playing, pager, settings, collapse) {
        if (!pager.isScrollInProgress && pager.currentPageOffsetFraction != 0f) {
            pager.scrollToPage(pager.currentPage)
        }
        if (!playing) return@LaunchedEffect
        var demonstrate = true
        try {
            while (isActive) {
                snapshotFlow { !touches.held && !pager.isScrollInProgress }.first { it }
                val before = touches.sequence
                fun interrupted() = touches.held || before != touches.sequence || pager.isScrollInProgress
                if (collapse != null && demonstrate) {
                    // Show the chosen direction as soon as the option is changed,
                    // then repeat on each return to Home, never during a page turn.
                    delay(850)
                    if (interrupted()) continue
                    collapse(true)
                    delay(1_200)
                    snapshotFlow { !touches.held }.first { it }
                    collapse(false)
                    demonstrate = false
                    if (interrupted()) continue
                    delay(1_050)
                } else {
                    delay(1_800)
                }
                if (interrupted()) continue
                val current = pager.currentPage
                if (current == 0) direction = 1
                if (current == pager.pageCount - 1) direction = -1
                // A manual swipe may cancel this child without cancelling the next idle period.
                launch {
                    pager.animateScrollToPage(current + direction,
                        animationSpec = tween(470, easing = CubicBezierEasing(.30f, 0f, .12f, 1f)))
                }.join()
                demonstrate = pager.currentPage == MainTab.Home.ordinal
            }
        } finally {
            // Losing focus or changing a setting must never strand a bar below the screen.
            collapse?.invoke(false)
        }
    }
}

private class PreviewTouches {
    var sequence = 0
        private set
    var held by mutableStateOf(false)
        private set

    fun update(pressed: Boolean) {
        if (held != pressed) {
            held = pressed
            sequence++
        }
    }
}

private fun Modifier.observeTouches(touches: PreviewTouches) = pointerInput(touches) {
    try {
        awaitPointerEventScope {
            while (true) {
                touches.update(awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed })
            }
        }
    } finally {
        touches.update(false)
    }
}

@Composable
private fun touchExplorationEnabled(): Boolean {
    val manager = LocalContext.current.getSystemService(AccessibilityManager::class.java) ?: return false
    val enabled by produceState(manager.isTouchExplorationEnabled, manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { value = it }
        manager.addTouchExplorationStateChangeListener(listener)
        awaitDispose { manager.removeTouchExplorationStateChangeListener(listener) }
    }
    return enabled
}
