package com.mi.couiopen17

import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.navigationevent.findViewTreeNavigationEventDispatcherOwner
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

internal object DialogWindowMetrics {
    val OuterWidth = 392.dp
    val OuterHeight = 632.dp
    val SideInset = 16.dp
    val BottomInset = 32.dp

    fun center(width: Dp, height: Dp, foldable: Boolean): Boolean {
        if (foldable) return false
        return (width >= 840.dp && height >= 480.dp) || (height >= 840.dp && width >= 480.dp)
    }

    fun extraBottom(navigation: Dp, gestures: Boolean): Dp {
        val edge = if (gestures) BottomInset else 60.dp
        return if (navigation > 0.dp && navigation < edge) edge - navigation else BottomInset
    }
}

/** In C17 the side insets are part of the outer cap. Resolve each resource in physical pixels. */
internal fun Density.dialogPanelWidthPx(available: Int): Int {
    val max = DialogWindowMetrics.OuterWidth.roundToPx()
    val padding = 2 * DialogWindowMetrics.SideInset.roundToPx()
    return maxOf(0, minOf(max, available) - padding)
}

private val PanelIn = CubicBezierEasing(.3f, 0f, .1f, 1f)
private val PanelOut = CubicBezierEasing(.3f, 0f, 1f, 1f)

/**
 * x is the remaining entrance, y the completed exit. The bottom sheet enters by
 * its own height and leaves by a window height. Keeping separate weights lets
 * either transition reverse mid-frame without changing the translation basis.
 */
internal fun dialogSlidePx(weights: Offset, sheetHeight: Float, windowHeight: Float, back: Float): Float =
    (weights.x + back) * sheetHeight + weights.y * windowHeight

@Composable
internal fun CouiOpen17DialogWindow(
    show: Boolean,
    onDismissRequest: () -> Unit,
    onDismissFinished: (() -> Unit)?,
    content: @Composable () -> Unit,
) {
    var retainingWindow by remember { mutableStateOf(false) }
    if (!show && !retainingWindow) return

    val viewport = LocalWindowInfo.current.containerDpSize
    val manager = LocalContext.current.packageManager
    val hinge = remember(manager) {
        manager.hasSystemFeature("oplus.hardware.type.fold") ||
            manager.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE)
    }
    val centered = DialogWindowMetrics.center(viewport.width, viewport.height, hinge)
    val finish by rememberUpdatedState(onDismissFinished)
    val request by rememberUpdatedState(onDismissRequest)
    val close: () -> Unit = { if (show) request() }

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            // The full-window backdrop handles this together with touch exploration.
            dismissOnClickOutside = false,
        ),
    ) {
        CouiOpen17CheckWindow()
        val root = LocalView.current
        val window = remember(root) {
            generateSequence(root.parent) { it.parent }.filterIsInstance<DialogWindowProvider>().firstOrNull()?.window
        }
        SideEffect {
            // Compose owns panel motion. Keep the existing platform dim layer.
            if (window != null && window.attributes.windowAnimations != 0) window.setWindowAnimations(0)
        }

        val motion = remember { Animatable(Offset(1f, 0f), Offset.VectorConverter) }
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(show) {
            if (show) {
                retainingWindow = true
                motion.animateTo(Offset.Zero, tween(250, easing = PanelIn))
            } else {
                keyboard?.hide()
                motion.animateTo(Offset(0f, 1f), tween(if (centered) 150 else 250, easing = PanelOut))
                retainingWindow = false
                finish?.invoke()
            }
        }

        val back = dialogBackProgress(show, close)
        val navigation = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val buttonArea = WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding()
        val gap = DialogWindowMetrics.extraBottom(navigation, gestures = buttonArea == 0.dp)
        val safe = WindowInsets.systemBars.union(WindowInsets.displayCutout).union(WindowInsets.ime)
        val bottom = safe.asPaddingValues().calculateBottomPadding() + gap
        val accessibility = remember(root) { root.context.getSystemService(AccessibilityManager::class.java) }
        val frame = Modifier.fillMaxSize()
            .pointerInput(show, accessibility) {
                detectTapGestures {
                    val exploring = accessibility?.isEnabled == true && accessibility.isTouchExplorationEnabled
                    if (!exploring) close()
                }
            }
            .semantics {
                if (show) dismiss {
                    close()
                    true
                }
            }
            .windowInsetsPadding(safe)
            .padding(bottom = gap)
        val panel = Modifier.graphicsLayer {
            val weights = motion.value
            if (centered) {
                alpha = (1f - weights.x - weights.y).coerceIn(0f, 1f)
                scaleX = (1f - .2f * weights.x) * (1f - .2f * back.value)
                scaleY = scaleX
            } else {
                translationY = dialogSlidePx(weights, size.height + bottom.toPx(), viewport.height.toPx(), back.value)
            }
        }.pointerInput(Unit) { detectTapGestures { } }
        val heightLimit = DialogWindowMetrics.OuterHeight - DialogWindowMetrics.BottomInset
        Layout(content = { Box(panel) { content() } }, modifier = frame) { children, space ->
            val width = dialogPanelWidthPx(space.maxWidth)
            val height = minOf(space.maxHeight, heightLimit.roundToPx())
            val sheet = children.single().measure(space.copy(
                minWidth = 0, maxWidth = width, minHeight = 0, maxHeight = height,
            ))
            val left = (space.maxWidth - sheet.width) / 2
            val free = space.maxHeight - sheet.height
            layout(space.maxWidth, space.maxHeight) {
                sheet.placeRelative(left, if (centered) free / 2 else free)
            }
        }
    }
}

/** Register against the dialog's dispatcher so a back gesture cannot pop the underlying page. */
@Composable
internal fun dialogBackProgress(active: Boolean, commit: () -> Unit): State<Float> {
    val view = LocalView.current
    val progress = remember(view) { Animatable(0f) }
    val dispatcher = remember(view) { view.findViewTreeNavigationEventDispatcherOwner() }
        ?: LocalNavigationEventDispatcherOwner.current ?: return progress.asState()
    val interactive = LocalCouiOpen17Options.current.predictiveBack
    val scope = rememberCoroutineScope()
    CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides dispatcher) {
        val events = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
        NavigationBackHandler(
            state = events,
            isBackEnabled = active,
            onBackCompleted = commit,
            onBackCancelled = {
                if (interactive) scope.launch { progress.animateTo(0f, tween(150)) }
            },
        )
        LaunchedEffect(active, interactive, events) {
            // Hold the last drag value while closing, including when the IME drops.
            if (!active) return@LaunchedEffect
            progress.snapTo(0f)
            if (!interactive) return@LaunchedEffect
            snapshotFlow { events.transitionState }.collectLatest { event ->
                val drag = event as? NavigationEventTransitionState.InProgress ?: return@collectLatest
                if (drag.direction == NavigationEventTransitionState.TRANSITIONING_BACK) {
                    progress.snapTo(drag.latestEvent.progress.coerceIn(0f, 1f))
                }
            }
        }
    }
    return progress.asState()
}
