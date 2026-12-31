package com.mi.couiopen17

import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

/**
 * C17 modal panel. Keep it composed and set [show] to false to play the exit.
 * The caller owns visibility. Give long content a verticalScroll or a LazyColumn
 * so dragging down at the start of the list can hand off to the panel.
 */
@Composable
fun CouiOpen17BottomSheet(
    show: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    titleForAccessibility: String? = null,
    draggable: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    onDismissFinished: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var mounted by remember { mutableStateOf(false) }
    if (!show && !mounted) return
    SideEffect { if (show) mounted = true }
    val visible by rememberUpdatedState(show)
    val request by rememberUpdatedState(onDismissRequest)
    val finished by rememberUpdatedState(onDismissFinished)
    val close by rememberUpdatedState<() -> Unit> { if (show) request() }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(
            usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false,
        ),
    ) {
        CouiOpen17CheckWindow()
        val root = LocalView.current
        val accessibility = remember(root) { root.context.getSystemService(AccessibilityManager::class.java) }
        val window = remember(root) {
            generateSequence(root.parent) { it.parent }.filterIsInstance<DialogWindowProvider>().firstOrNull()?.window
        }
        SideEffect {
            if (window != null && window.attributes.windowAnimations != 0) window.setWindowAnimations(0)
        }
        val density = LocalDensity.current
        val keyboard = LocalSoftwareKeyboardController.current
        val safe = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        val ime = WindowInsets.ime.getBottom(density)
        val navigation = safe.getBottom(density)
        val editing by rememberUpdatedState(ime > navigation)
        val viewport = LocalWindowInfo.current.containerDpSize
        val wide = viewport.width >= 600.dp
        val maxHeight = if (LocalConfiguration.current.smallestScreenWidthDp >= 600) 800.dp else 2000.dp
        val top = safe.asPaddingValues().calculateTopPadding()
        val clearance = if (top > 0.dp) maxOf(top, 40.dp) else 16.dp
        val bottom = with(density) { maxOf(ime, if (wide) maxOf(navigation, 64.dp.roundToPx()) else 0).toDp() }
        val innerBottom = with(density) { if (wide || editing) 0.dp else navigation.toDp() }
        val gestureNavigation = WindowInsets.tappableElement.getBottom(density) == 0
        val scope = rememberCoroutineScope()
        val motion = remember(scope) {
            BottomSheetMotion(scope) { if (editing) keyboard?.hide() else close() }
        }
        var measured by remember { mutableStateOf(false) }
        SideEffect {
            motion.peek = with(density) { (if (gestureNavigation) 82.dp else 66.dp).toPx() }
            motion.parent = with(density) { viewport.height.toPx() }
            motion.centered = wide
        }
        LaunchedEffect(show, measured) {
            if (!measured) return@LaunchedEffect
            if (!show) keyboard?.hide()
            motion.settle(show) {
                if (!visible) {
                    mounted = false
                    finished?.invoke()
                }
            }
        }
        val back = dialogBackProgress(show, close)
        val dark = LocalCouiOpen17Dark.current
        CouiOpen17DialogSystemBars(dark, CouiOpen17Theme.colorScheme.windowDimming.alpha * motion.dim * (1f - back.value))

        Box(Modifier.fillMaxSize()) {
            // A sibling avoids treating a tap on empty panel space as a tap outside.
            Box(Modifier.matchParentSize().pointerInput(show, dismissOnClickOutside) {
                detectTapGestures {
                    if (show && dismissOnClickOutside && accessibility?.isTouchExplorationEnabled != true) close()
                }
            })
            Box(
                Modifier.fillMaxSize().windowInsetsPadding(safe.only(WindowInsetsSides.Horizontal))
                    .padding(top = clearance, bottom = bottom),
                contentAlignment = if (wide) Alignment.Center else Alignment.BottomCenter,
            ) {
                val input = when {
                    !show -> Modifier.clearAndSetSemantics {}.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                        }
                    }
                    draggable -> Modifier.nestedScroll(motion).bottomSheetDrag(motion)
                    else -> Modifier
                }
                val panel = modifier.widthIn(max = 540.dp).heightIn(max = maxHeight).fillMaxWidth()
                    .onSizeChanged { motion.travel = it.height.toFloat(); measured = true }
                    // Keep pointer coordinates stationary while the surface follows the finger.
                    .then(input)
                    .graphicsLayer {
                        if (wide) {
                            // The centered .301 panel fades and scales. A finger
                            // still moves it vertically, independent of this fade.
                            translationY = motion.centerDrag * size.height
                            val fade = (motion.fraction - motion.centerDrag).coerceIn(0f, 1f)
                            alpha = if (motion.centerDrag > 0f) 1f - fade else motion.dim
                            scaleX = 1f - .2f * (fade + (1f - fade) * back.value)
                            scaleY = scaleX
                        } else {
                            val hidden = motion.fraction + (1f - motion.fraction) * back.value
                            translationY = hidden * (size.height + bottom.toPx())
                        }
                    }
                    .pointerInput(Unit) { detectTapGestures {} }
                    .semantics {
                        if (!titleForAccessibility.isNullOrEmpty()) paneTitle = titleForAccessibility
                        if (show) dismiss { close(); true }
                    }
                SheetSurface(panel, if (wide) 0.dp else 60.dp, dark) {
                    Column(Modifier.fillMaxWidth().padding(bottom = innerBottom)) {
                        if (draggable) {
                            Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.BottomCenter) {
                                Box(Modifier.size(36.dp, 4.dp).background(
                                    if (dark) Color(0x40FFFFFF) else Color(0x29000000), CircleShape,
                                ))
                            }
                        }
                        CompositionLocalProvider(LocalCouiOpen17DialogContent provides true) { content() }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetSurface(modifier: Modifier, extension: Dp, dark: Boolean, content: @Composable () -> Unit) {
    val effects = LocalCouiOpen17Effects.current
    val session = LocalCouiOpen17Render.current
    val density = LocalDensity.current.density
    val native = if (session.native && effects.backgroundBlur) session.generation else null
    val outline = remember(session, native) { CouiOpen17DialogShape(session) }
    // COUIBottomSheetBehavior subtracts the lower 60 dp from the fit-to-content
    // offset on phones. Continue the glass below the window, never the controls.
    Box(modifier.layout { measurable, constraints ->
        val extra = extension.roundToPx()
        val layer = measurable.measure(constraints.copy(
            minHeight = constraints.minHeight + extra, maxHeight = constraints.maxHeight + extra,
        ))
        layout(layer.width, (layer.height - extra).coerceAtLeast(0)) { layer.place(0, 0) }
    }.graphicsLayer { shape = outline; clip = true }) {
        val fallback = if (dark) Color(0xFF1E1E1E) else Color.White
        if (!effects.backgroundBlur) {
            Box(Modifier.matchParentSize().background(fallback))
        } else if (native == null) {
            CouiOpen17WindowBackdrop(Modifier.matchParentSize(), outline, MaterialContour.Panel, dark, fallback)
        }
        key(session, dark, density, effects.backgroundBlur, effects.outline) {
            AndroidView(
                factory = {
                    CouiOpen17DialogMaterialView(it, dark, CouiOpen17DialogMaterialView.Kind.Panel,
                        effects = effects, session = session, density = density)
                },
                modifier = Modifier.matchParentSize(),
                update = { it.syncMaterial(native) },
            )
        }
        Box(Modifier.fillMaxWidth().padding(bottom = extension)) { content() }
    }
}
