// Adapted from MiToverG422/ONextBox (ee2d691), ui/common/ColorOsPopup.kt
package com.mi.couiopen17

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.viewinterop.AndroidView
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

// ColorOS 17 (OS version > 37): coui_popup_round_frame_layout_corner_radius.
private val CouiOpen17PopupCornerRadius = 28.dp
internal fun popupFallbackColor(darkTheme: Boolean) = when {
    !darkTheme -> Color.White
    else -> Color(0xFF333333) // v36 coui_popup_window_background -> couiColorBackgroundTop
}

// Settings .301 passes response and bounce straight to AnimateKit. Its
// SpringValueCalculator uses 1 - bounce, distinct from the touch springs below.
private fun popupSpring(response: Float, bounce: Float = 0f) = spring<Float>(
    dampingRatio = 1f - bounce,
    stiffness = (2 * Math.PI / response).let { (it * it).toFloat() },
    visibilityThreshold = .001f,
)

internal val popupEnterPath = popupSpring(.29f, .13f)
internal val popupEnterScale = popupSpring(.40f, .20f)
internal val popupEnterOpacity = popupSpring(.27f)
internal val popupExitPath = popupSpring(.26f)
internal val popupExitScale = popupSpring(.21f)
internal val popupExitOpacity = popupSpring(.23f)

// The window blur takes the drawable's alpha. Child content also inherits
// RoundFrameLayout's alpha when the root and blurred wrapper fade together.
internal fun popupContentAlpha(progress: Float, blurred: Boolean): Float {
    val a = progress.coerceIn(0f, 1f)
    return if (blurred) a * a else a
}

// COUIPopupTouchMotionAnimator MAX tier. SpringData converts with
// dampingRatio = 1 - bounce * .5 and stiffness = 39.47 / response^2.
private const val CouiOpen17PopupDragDampingRatio = 0.925f
private const val CouiOpen17PopupDragStiffness = 1_754.22f
private const val CouiOpen17PopupReleaseDampingRatio = 0.675f
private const val CouiOpen17PopupReleaseStiffness = 194.91f
private const val CouiOpen17PopupRubberCurveRatio = 0.05f
private const val CouiOpen17PopupDeformCurveRatio = 0.55f
internal val popupDragLimit = 28.dp
private const val CouiOpen17PopupMaximumScale = 1.2f
private const val CouiOpen17PopupScaleAreaThreshold = 38_416f

private data class PopupPlacement(
    val size: IntSize,
    val position: IntOffset,
    val pivot: TransformOrigin,
    val path: PopupGravityPath,
)

// Use one centred transform for the blur silhouette, shadow, content and inverse touch mapping.
internal data class PopupTransform(
    val pivot: TransformOrigin,
    val entrance: Float,
    val stretchX: Float,
    val stretchY: Float,
    val drag: Offset,
    val pathOffset: Offset = Offset.Zero,
) {
    // TouchMotionCollector adds scale deltas.
    val scaleX get() = (entrance + (stretchX - 1f)).coerceAtLeast(0f)
    val scaleY get() = (entrance + (stretchY - 1f)).coerceAtLeast(0f)
    fun translation(width: Float, height: Float): Offset {
        val pivotOffset = Offset((pivot.pivotFractionX - .5f) * width, (pivot.pivotFractionY - .5f) * height)
        // The Android View pivot and COUIPopupTouchMotionAnimator's correction cancel for
        // the entrance. Only the finger deformation still uses the anchor as its pivot.
        return drag + pathOffset + Offset(pivotOffset.x * (entrance - scaleX), pivotOffset.y * (entrance - scaleY))
    }

    fun localPosition(position: Offset, size: IntSize): Offset {
        val center = Offset(size.width / 2f, size.height / 2f)
        val delta = position - center - translation(size.width.toFloat(), size.height.toFloat())
        return center + Offset(delta.x / scaleX.coerceAtLeast(.001f), delta.y / scaleY.coerceAtLeast(.001f))
    }
}

private data class PopupTouchTarget(
    val translationX: Float,
    val translationY: Float,
    val scaleX: Float,
    val scaleY: Float,
)

private fun rubberBand(distance: Float, ratio: Float, maximumDistance: Float): Float {
    if (distance == 0f || maximumDistance <= 0f) return 0f
    return sign(distance) *
        (1f - 1f / (abs(distance) * ratio / maximumDistance + 1f)) *
        maximumDistance
}

private fun inverseRubberBand(value: Float, ratio: Float, maximumDistance: Float): Float {
    val absoluteValue = abs(value).coerceAtMost(maximumDistance - 0.001f)
    if (absoluteValue == 0f || maximumDistance <= 0f || ratio <= 0f) return 0f
    return sign(value) * absoluteValue * maximumDistance /
        (ratio * (maximumDistance - absoluteValue))
}

private fun popupMaximumDeformScale(width: Float, height: Float): Float {
    val minimumSide = min(width, height)
    val area = width * height
    if (minimumSide <= 0f || area <= CouiOpen17PopupScaleAreaThreshold) {
        return CouiOpen17PopupMaximumScale
    }
    val aspectRatio = max(width, height) / minimumSide
    val attenuation = min(
        0.35f * ln(area / CouiOpen17PopupScaleAreaThreshold) + 0.015f * (aspectRatio - 1f),
        1f,
    )
    return max(
        (CouiOpen17PopupMaximumScale - 1.03f) * (1f - attenuation) + 1.03f,
        1.03f,
    )
}

private fun popupTouchTarget(
    deltaX: Float,
    deltaY: Float,
    width: Float,
    height: Float,
    maximumStretchDistance: Float,
    maximumDeformDistance: Float,
): PopupTouchTarget {
    val x = deltaX
    val y = deltaY
    val translationX = rubberBand(x, CouiOpen17PopupRubberCurveRatio, maximumStretchDistance)
    val translationY = rubberBand(y, CouiOpen17PopupRubberCurveRatio, maximumStretchDistance)
    val maximumScale = popupMaximumDeformScale(width, height)
    val xRubber = abs(rubberBand(x, CouiOpen17PopupDeformCurveRatio, maximumDeformDistance))
    val yRubber = abs(rubberBand(y, CouiOpen17PopupDeformCurveRatio, maximumDeformDistance))
    val xAxisScale = 1f + xRubber / maximumDeformDistance * (maximumScale - 1f)
    val yAxisScale = 1f + yRubber / maximumDeformDistance * (maximumScale - 1f)
    val distanceSum = abs(x) + abs(y)
    if (distanceSum == 0f) {
        return PopupTouchTarget(translationX, translationY, 1f, 1f)
    }

    // C17 logarithmically blends the X/Y deformation pairs so their area stays constant.
    val xWeight = abs(x) / distanceSum
    val yWeight = abs(y) / distanceSum
    val scaleX = exp(ln(xAxisScale) * xWeight + ln(1f / yAxisScale) * yWeight)
    val scaleY = exp(ln(1f / xAxisScale) * xWeight + ln(yAxisScale) * yWeight)
    return PopupTouchTarget(translationX, translationY, scaleX, scaleY)
}

private class PopupTouchMotionState {
    var translationX by mutableFloatStateOf(0f)
        private set
    var translationY by mutableFloatStateOf(0f)
        private set
    var scaleX by mutableFloatStateOf(1f)
        private set
    var scaleY by mutableFloatStateOf(1f)
        private set

    private val translationXAnimation = SpringAnimation(FloatValueHolder(0f))
    private val translationYAnimation = SpringAnimation(FloatValueHolder(0f))
    private val scaleXAnimation = SpringAnimation(FloatValueHolder(1f))
    private val scaleYAnimation = SpringAnimation(FloatValueHolder(1f))
    private val animations = listOf(
        translationXAnimation,
        translationYAnimation,
        scaleXAnimation,
        scaleYAnimation,
    )
    private var dragging = false
    private var moved = false
    private var baseDistanceX = 0f
    private var baseDistanceY = 0f

    init {
        attach(
            animation = translationXAnimation,
            finalPosition = 0f,
            minimumVisibleChange = 0.5f,
            onUpdate = { translationX = it },
        )
        attach(
            animation = translationYAnimation,
            finalPosition = 0f,
            minimumVisibleChange = 0.5f,
            onUpdate = { translationY = it },
        )
        attach(
            animation = scaleXAnimation,
            finalPosition = 1f,
            minimumVisibleChange = 0.0005f,
            onUpdate = { scaleX = it },
        )
        attach(
            animation = scaleYAnimation,
            finalPosition = 1f,
            minimumVisibleChange = 0.0005f,
            onUpdate = { scaleY = it },
        )
    }

    private fun attach(
        animation: SpringAnimation,
        finalPosition: Float,
        minimumVisibleChange: Float,
        onUpdate: (Float) -> Unit,
    ) {
        animation.spring = SpringForce(finalPosition)
        animation.minimumVisibleChange = minimumVisibleChange
        animation.addUpdateListener { _, value, _ -> onUpdate(value) }
    }

    private fun configureSprings(stiffness: Float, dampingRatio: Float) {
        animations.forEach { animation ->
            animation.spring.stiffness = stiffness
            animation.spring.dampingRatio = dampingRatio
        }
    }

    fun beginDrag(maximumStretchDistance: Float) {
        animations.forEach { it.cancel() }
        configureSprings(CouiOpen17PopupDragStiffness, CouiOpen17PopupDragDampingRatio)
        baseDistanceX = inverseRubberBand(
            translationX,
            CouiOpen17PopupRubberCurveRatio,
            maximumStretchDistance,
        )
        baseDistanceY = inverseRubberBand(
            translationY,
            CouiOpen17PopupRubberCurveRatio,
            maximumStretchDistance,
        )
        dragging = true
        moved = false
    }

    fun dragTo(target: PopupTouchTarget) {
        moved = true
        translationXAnimation.animateToFinalPosition(target.translationX)
        translationYAnimation.animateToFinalPosition(target.translationY)
        scaleXAnimation.animateToFinalPosition(target.scaleX)
        scaleYAnimation.animateToFinalPosition(target.scaleY)
    }

    fun correctedDeltaX(rawDelta: Float): Float = baseDistanceX + rawDelta

    fun correctedDeltaY(rawDelta: Float): Float = baseDistanceY + rawDelta

    fun release() {
        if (!dragging) return
        dragging = false
        configureSprings(CouiOpen17PopupReleaseStiffness, CouiOpen17PopupReleaseDampingRatio)
        val alreadyAtRest = !moved &&
            abs(translationX) < 0.5f && abs(translationY) < 0.5f &&
            abs(scaleX - 1f) < 0.0005f && abs(scaleY - 1f) < 0.0005f
        if (alreadyAtRest) return
        translationXAnimation.animateToFinalPosition(0f)
        translationYAnimation.animateToFinalPosition(0f)
        scaleXAnimation.animateToFinalPosition(1f)
        scaleYAnimation.animateToFinalPosition(1f)
    }

    fun dispose() {
        dragging = false
        animations.forEach { it.cancel() }
    }
}

/** Coordinates are physical window pixels in both layout directions. */
internal fun popupPosition(
    available: IntRect,
    anchor: IntRect,
    horizontalAnchor: Float,
    menu: IntSize,
    gap: Int,
): IntOffset {
    val x = (horizontalAnchor - menu.width / 2f).toInt()
        .coerceIn(available.left, maxOf(available.left, available.right - menu.width))
    val below = maxOf(anchor.bottom + gap, available.top)
    val above = minOf(anchor.top - gap, available.bottom) - menu.height
    val y = when {
        below + menu.height <= available.bottom -> below
        above >= available.top -> above
        else -> available.top
    }
    return IntOffset(x, y)
}

/** A non-modal shortcut menu leaves the original icon and resize handle in
 * the host touch region. Its separate window still owns the same material,
 * backdrop sampling, springs and touch deformation as a preference dropdown. */
data class CouiOpen17ShortcutAnchor(
    val above: Boolean, val pivotX: Float, val width: Dp, val height: Dp,
    val fastDismiss: Boolean = false,
    val dismissMillis: Int? = null,
    /** Draw the projection in the anchor's stacking order, behind the held item. */
    val shadowInHost: Boolean = false,
    /** Launcher path origin relative to the zero-height anchor, in physical pixels. */
    val pathOrigin: Offset? = null,
)

@Composable
fun CouiOpen17Popup(
    show: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    minWidth: Dp = 168.dp,
    maxWidth: Dp = 256.dp,
    maxHeight: Dp? = null,
    anchorCenterX: Float? = null,
    shortcut: CouiOpen17ShortcutAnchor? = null,
    content: @Composable () -> Unit,
) {
    var popupMounted by remember { mutableStateOf(false) }
    if (!show && !popupMounted) return

    var menuSize by remember { mutableStateOf(IntSize.Zero) }
    var placement by remember { mutableStateOf<PopupPlacement?>(null) }
    var textureReady by remember { mutableStateOf(false) }
    val awaitingBackdrop by rememberUpdatedState(popupAwaitingBackdrop(textureReady))
    val onTextureReady: () -> Unit = remember {
        {
            if (menuSize != IntSize.Zero && placement?.size == menuSize) textureReady = true
        }
    }
    val scaleProgress = remember { Animatable(0f) }
    val alphaProgress = remember { Animatable(0f) }
    val pathProgress = remember { Animatable(0f) }

    LaunchedEffect(show) {
        if (show) {
            if (popupMounted && popupReopenFromScratch(scaleProgress.value, alphaProgress.value)) {
                // A mostly invisible, still wide card must restart at the anchor. Otherwise
                // resume all three channels from their interrupted frame.
                alphaProgress.snapTo(0f)
                scaleProgress.snapTo(0f)
                pathProgress.snapTo(0f)
            }
            popupMounted = true
            // C17 records the stationary crop even at zero scale. Wait for its
            // first valid texture, not just the host display list. Bound the
            // wait for software windows or a stalled host.
            if (scaleProgress.value == 0f) {
                snapshotFlow { menuSize != IntSize.Zero && placement?.size == menuSize }.first { it }
                var frames = 0
                while (awaitingBackdrop && frames++ < 3) {
                    withFrameNanos { }
                }
            }
            coroutineScope {
                launch { pathProgress.animateTo(1f, popupEnterPath) }
                launch { scaleProgress.animateTo(1f, popupEnterScale) }
                launch { alphaProgress.animateTo(1f, popupEnterOpacity) }
            }
        } else if (popupMounted && shortcut != null && (shortcut.fastDismiss || shortcut.dismissMillis != null)) {
            alphaProgress.animateTo(0f, androidx.compose.animation.core.tween(shortcut.dismissMillis ?: 100))
            scaleProgress.snapTo(0f)
            pathProgress.snapTo(0f)
            popupMounted = false
        } else if (popupMounted) {
            coroutineScope {
                launch { pathProgress.animateTo(0f, popupExitPath) }
                launch { scaleProgress.animateTo(0f, popupExitScale) }
                launch { alphaProgress.animateTo(0f, popupExitOpacity) }
            }
            popupMounted = false
        }
    }

    val density = LocalDensity.current
    // Measure the scroll viewport inside the same bounds used to position the menu.
    val edge = with(density) { 16.dp.roundToPx() }
    val safe = WindowInsets.safeDrawing
    val direction = LocalLayoutDirection.current
    val left = maxOf(edge, safe.getLeft(density, direction))
    val right = maxOf(edge, safe.getRight(density, direction))
    val status = WindowInsets.statusBars.getTop(density)
    val navigation = WindowInsets.navigationBars.getBottom(density)
    // PopupMenuLocateHelper's 16/32 dp barriers apply to the corresponding
    // system bars. Do not add a navigation-bar margin to an IME or side bar.
    val top = maxOf(safe.getTop(density), status + edge)
    val bottom = maxOf(
        safe.getBottom(density),
        if (navigation == 0) edge else navigation + with(density) { 32.dp.roundToPx() },
    )
    val window = LocalWindowInfo.current.containerSize
    val available = IntRect(left, top, maxOf(left, window.width - right), maxOf(top, window.height - bottom))
    val viewportWidth = with(density) { available.width.toDp() }
    val viewportHeight = with(density) { available.height.toDp() }
    val widthLimit = minOf(maxWidth, viewportWidth)
    val measured = menuSize
    // The downward arc of an upper shortcut can cross the anchor during dismissal.
    // DeskMenu leaves a second, truncated 8 dp inset between this anchor and the icon.
    // Include only that empty strip, leaving the resize handle outside the popup window.
    val shortcutTailPx = if (shortcut?.above == true)
        (shortcut.pathOrigin?.y ?: 0f).toInt().coerceAtLeast(0) else 0
    val positionProvider = remember(density, anchorCenterX, measured, available, shortcut) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset = with(density) {
                val verticalGap = 8.dp.roundToPx()
                if (shortcut != null) {
                    val x = anchorBounds.left.coerceIn(available.left, maxOf(available.left, available.right - measured.width))
                    val above = shortcut.above
                    val edgeY = if (above) popupContentSize.height - shortcutTailPx else 0
                    val y = if (above) edgeY - measured.height - verticalGap else verticalGap
                    val origin = shortcut.pathOrigin ?: Offset(shortcut.pivotX * measured.width, 0f)
                    val anchor = origin + Offset(0f, (edgeY - y).toFloat())
                    val pivotX = if (measured.width == 0) shortcut.pivotX
                        else (origin.x / measured.width).coerceIn(0f, 1f)
                    placement = PopupPlacement(measured, IntOffset(x, y),
                        TransformOrigin(pivotX, if (above) 1f else 0f),
                        popupGravityPath(measured, anchor))
                    return@with IntOffset(0, if (above) anchorBounds.top - edgeY else anchorBounds.bottom)
                }
                // PreciseClickHelper records the DOWN point. COUIPopupListWindow collapses the
                // anchor to that point, centers the popup on it, then clamps at the window edges.
                // Settings dropdowns retain their row-based vertical anchor and only use the
                // precise horizontal coordinate.
                val horizontalAnchor = anchorCenterX ?: (anchorBounds.left + anchorBounds.width / 2f)
                val position = popupPosition(available, anchorBounds, horizontalAnchor, measured, verticalGap)
                // ColorOS PopupMenuDomain uses the anchor centre, clamped into the popup, as the
                // horizontal scale pivot. The vertical pivot is the edge nearest the anchor.
                val pivotX = if (measured.width > 0) {
                    ((horizontalAnchor - position.x) / measured.width).coerceIn(0f, 1f)
                } else {
                    if (layoutDirection == LayoutDirection.Ltr) 1f else 0f
                }
                val below = position.y + measured.height / 2 > anchorBounds.center.y
                val anchor = Offset(horizontalAnchor - position.x,
                    ((if (below) anchorBounds.bottom else anchorBounds.top) - position.y).toFloat())
                placement = PopupPlacement(measured, position, TransformOrigin(pivotX, if (below) 0f else 1f),
                    popupGravityPath(measured, anchor))
                // COUIPopupListWindow occupies the application window; only its menu is offset.
                // The transparent host leaves room for the native elevation shadow.
                IntOffset.Zero
            }
        }
    }

    val touchMotion = remember { PopupTouchMotionState() }
    val session = LocalCouiOpen17Render.current
    // RoundFrameLayout chooses its ordinary shadow independently of the blur switch.
    val nativeGeneration = if (session.native) session.generation else null
    val profile = systemMenuContour
    val shape = remember(session, nativeGeneration, density.density, profile) {
        val corner = if (profile == MaterialContour.ReducedMenu) 19.dp else CouiOpen17PopupCornerRadius
        PopupContour(with(density) { corner.toPx() }, session.takeIf { nativeGeneration != null }, profile)
    }

    DisposableEffect(touchMotion) {
        onDispose { touchMotion.dispose() }
    }

    fun transform() = PopupTransform(
        placement?.pivot ?: TransformOrigin.Center, scaleProgress.value, touchMotion.scaleX, touchMotion.scaleY,
        Offset(touchMotion.translationX, touchMotion.translationY),
        placement?.path?.point(pathProgress.value) ?: Offset.Zero,
    )

    // A shortcut window ends before the resize handle so it stays touchable.
    // Its elevation would overlap the lifted icon and stop abruptly at the surface inset.
    val shadowInHost = shortcut?.shadowInHost == true
    if (shadowInHost && measured != IntSize.Zero && !LocalFlatControls.current) {
        PopupAnchorShadow(measured, shortcut.above, shape, LocalCouiOpen17Dark.current,
            transform = { transform() }, alpha = { alphaProgress.value })
    }
    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(
            focusable = shortcut == null,
            dismissOnBackPress = shortcut == null,
            dismissOnClickOutside = shortcut == null,
            clippingEnabled = false,
        ),
    ) {
        CouiOpen17CheckWindow()
        val host = if (shortcut == null) Modifier.fillMaxSize()
            else Modifier.fillMaxWidth().height(shortcut.height + 8.dp + with(density) { shortcutTailPx.toDp() })
        Box(host) {
            Box(Modifier.matchParentSize().pointerInput(onDismissRequest) {
                detectTapGestures { onDismissRequest() }
            })
            CouiOpen17PopupSurface(
                shape = shape,
                touchMotion = touchMotion,
                transform = transform(),
                shadowInHost = shadowInHost,
                alphaProgress = alphaProgress.value,
                onTextureReady = onTextureReady,
                modifier = modifier
                    .align(AbsoluteAlignment.TopLeft)
                    .absoluteOffset { placement?.position ?: IntOffset.Zero }
                    .widthIn(min = minOf(minWidth, widthLimit), max = widthLimit)
                    .width(IntrinsicSize.Max)
                    .onSizeChanged { menuSize = it }
                    .heightIn(max = minOf(maxHeight ?: viewportHeight, viewportHeight)),
                content = content,
            )
        }
    }
}

// RoundFrameLayout requires a blur-capable popup before enabling either light.
internal fun CouiOpen17Effects.forPopup(): CouiOpen17Effects = when {
    !backgroundBlur -> copy(outline = false, spotlight = false)
    else -> this
}

/** Keeps the edge shader, but paints the preview's own theme instead of sampling the host window. */
@Composable
internal fun CouiOpen17PopupMiniatureMaterial(
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val outline = LocalCouiOpen17Effects.current.forPopup().outline
    val shape = remember(density) { PopupContour(with(density) { 19.dp.toPx() }, null) }
    key(darkTheme, density.density, outline) {
        AndroidView(
            factory = { context ->
                CouiOpen17PopupMaterialView(
                    context, darkTheme, outline, false, BuiltinPreviewSession, shape, density.density,
                )
            },
            modifier = modifier.clip(shape).background(if (darkTheme) Color(0xFF19191B) else Color(0xFFFDFDFE)),
        )
    }
}

internal val LocalCancelMenuLight = staticCompositionLocalOf<() -> Unit> { {} }

@Composable
private fun CouiOpen17PopupSurface(
    shape: PopupContour,
    touchMotion: PopupTouchMotionState,
    transform: PopupTransform,
    shadowInHost: Boolean,
    alphaProgress: Float,
    onTextureReady: () -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val effects = LocalCouiOpen17Effects.current.forPopup()
    val darkTheme = LocalCouiOpen17Dark.current
    val blurViewHolder = remember { PopupBlurViewHolder() }
    val session = LocalCouiOpen17Render.current
    val nativeGeneration = if (session.native) session.generation else null
    val hdr = rememberMenuHdr()
    val currentTransform by rememberUpdatedState(transform)
    val contentMotion = Modifier.graphicsLayer {
        alpha = popupContentAlpha(alphaProgress, blurred = effects.backgroundBlur)
    }
    val interactionModifier = modifier
            .pointerInput(density.density) {
                val maximumStretchDistance = popupDragLimit.toPx()
                val maximumDeformDistance = 150.dp.toPx()
                val deadZone = 5.dp.toPx()
                fun spotlightLocalPosition(position: Offset) = currentTransform.localPosition(position, size)
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial,
                        )
                        val startPosition = down.position
                        var lastPosition = startPosition
                        blurViewHolder.cancelled = false
                        touchMotion.beginDrag(maximumStretchDistance)
                        spotlightLocalPosition(startPosition).let { position ->
                            blurViewHolder.view?.spotlightDown(position.x, position.y)
                        }

                        try {
                            var tracking = true
                            while (tracking) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change != null) {
                                    lastPosition = change.position
                                }
                                if (change == null || event.changes.size > 1) blurViewHolder.cancel()
                                if (change == null || blurViewHolder.cancelled || !change.pressed) {
                                    tracking = false
                                    continue
                                }

                                // Spotlight receives every MOVE, including the deformation
                                // deadzone, just like RoundFrameLayout.dispatchTouchEvent().
                                spotlightLocalPosition(change.position).let { position ->
                                    blurViewHolder.view?.spotlightMove(position.x, position.y)
                                }

                                val rawDeltaX = change.position.x - startPosition.x
                                val rawDeltaY = change.position.y - startPosition.y
                                // C17 ignores the MOVE only while both axes remain in the
                                // deadzone. Once crossed it forwards the complete raw distance.
                                if (abs(rawDeltaX) < deadZone && abs(rawDeltaY) < deadZone) {
                                    continue
                                }
                                touchMotion.dragTo(
                                    popupTouchTarget(
                                        deltaX = touchMotion.correctedDeltaX(rawDeltaX),
                                        deltaY = touchMotion.correctedDeltaY(rawDeltaY),
                                        width = size.width.toFloat(),
                                        height = size.height.toFloat(),
                                        maximumStretchDistance = maximumStretchDistance,
                                        maximumDeformDistance = maximumDeformDistance,
                                    ),
                                )
                            }
                        } finally {
                            if (!blurViewHolder.cancelled) spotlightLocalPosition(lastPosition).let { position ->
                                blurViewHolder.view?.spotlightUp(position.x, position.y)
                            }
                            touchMotion.release()
                        }
                    }
                }
            }

    Box(interactionModifier, propagateMinConstraints = true) {
        if (LocalFlatControls.current) {
            // Shortcut actions keep the anchor motion and hit region without a
            // captured window, shadow caster or Android material view.
            Box(Modifier.popupMotion { transform }.then(contentMotion).clip(shape)
                .background(CouiOpen17Theme.card)
                .border(1.dp, CouiOpen17Theme.onSurface.copy(alpha = .14f), shape)) { content() }
            return@Box
        }
        if (nativeGeneration == null) {
            // Like a window blur, the source stays in screen space. Only the
            // silhouette and shadow move with the spring and the finger.
            CouiOpen17PopupUnderlay(
                Modifier.matchParentSize(), shape, darkTheme, hdr, transform, alphaProgress,
                drawShadow = !shadowInHost, onTextureReady = onTextureReady,
            )
        }
        Box(Modifier.popupMotion { transform }) {
            // Keep the spring and finger position across backend, outline and theme changes.
            key(session, density.density, shadowInHost) {
                AndroidView(
                    factory = { context ->
                        CouiOpen17PopupMaterialView(
                            context, darkTheme, effects.outline, effects.spotlight,
                            session, shape, density.density, shadowInHost = shadowInHost,
                        ).also { blurViewHolder.view = it }
                    },
                    // Capture each frame explicitly. An equal local function reference can leave
                    // the AndroidView at the opening frame (zero edge alpha and a stale radius).
                    update = { view ->
                        view.updateTransition(
                            progress = alphaProgress,
                            scaleX = transform.scaleX,
                            scaleY = transform.scaleY,
                            shape = shape,
                            hdr = hdr,
                            nativeGeneration = nativeGeneration,
                            darkTheme = darkTheme,
                            effects = effects,
                        )
                    },
                    onRelease = { view ->
                        view.release()
                        if (blurViewHolder.view === view) blurViewHolder.view = null
                    },
                    modifier = Modifier.matchParentSize(),
                )
            }
            CompositionLocalProvider(LocalCancelMenuLight provides remember(blurViewHolder) { { blurViewHolder.cancel() } }) {
                Box(contentMotion.clip(shape)) { content() }
            }
        }
    }
}

private class PopupBlurViewHolder {
    var view: CouiOpen17PopupMaterialView? = null
    var cancelled = false
    fun cancel() {
        cancelled = true
        view?.releaseSpotlight()
    }
}
