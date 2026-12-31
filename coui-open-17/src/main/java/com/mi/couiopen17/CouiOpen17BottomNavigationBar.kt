// Adapted from MiToverG422/ONextBox (ee2d691), ui/layout/ColorOs17BottomNavigationBar.kt
package com.mi.couiopen17


import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.mi.uifoundation.LocalBottomBarContentOpacity
import com.mi.uifoundation.LocalPreviewTextPlaceholders
import com.mi.uifoundation.PreviewTextLine
import com.mi.uifoundation.SnowSurfaceMotion
import com.mi.uifoundation.snowSurface
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

@Composable
internal fun CouiOpen17BottomNavigationBar(
    items: List<CouiOpen17BottomBarItem>,
    selectedIndex: Int,
    onItemSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    selectedIcons: List<ImageVector>? = null,
    unselectedIcons: List<ImageVector>? = null,
    hideLabels: Boolean = false,
    startupRevealProgress: () -> Float = { 1f },
    collapseState: BottomBarCollapseState? = null,
    onCapsuleBoundsChanged: (Rect) -> Unit = {},
) {
    if (items.isEmpty()) return

    val contentOpacity = LocalBottomBarContentOpacity.current
    val colors = CouiOpen17Theme.colorScheme
    val darkTheme = LocalCouiOpen17Dark.current
    val customSurfaces = LocalCouiOpen17Options.current.surfaces != null
    val selectedColor = if (customSurfaces) colors.onTertiaryContainer
        else if (darkTheme) Color(0xE6FFFFFF) else Color(0xE6000000)
    val unselectedColor = if (customSurfaces) colors.onSurfaceSecondary
        else if (darkTheme) Color(0xB8FFFFFF) else Color(0xB8000000)
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val exactTitleSize = with(density) { 10.dp.toSp() }
    val currentStartupRevealProgress by rememberUpdatedState(startupRevealProgress)
    val currentSelectedIndex = selectedIndex.coerceIn(items.indices)
    val currentOnItemSelected by rememberUpdatedState<(Int) -> Unit> { index ->
        if (index != currentSelectedIndex) onItemSelected(index)
    }

    var pressed by remember { mutableStateOf(false) }
    // A slide is only a preview until UP. Cancellation must restore even if this
    // pointer input coroutine is restarted by a geometry, selection or item change.
    var slidePreview by remember { mutableStateOf<Int?>(null) }
    val previewIndex = slidePreview ?: currentSelectedIndex
    val miniature = LocalReadOnlyBar.current || LocalPreviewTextPlaceholders.current
    val window = LocalWindowInfo.current
    val interactive by remember(collapseState, miniature, window) {
        derivedStateOf {
            !miniature && window.isWindowFocused && currentStartupRevealProgress() >= 1f &&
                collapseState?.interactionReady != false
        }
    }
    val pressScale = remember { Animatable(1f) }
    val touchMotion = rememberCouiOpen17BottomBarTouchMotion()
    val spotlightHolder = remember { ChromeSpotlightHolder() }

    DisposableEffect(Unit) {
        onDispose {
            spotlightHolder.bind(null)
            touchMotion.cancel()
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(BottomBarHostHeight),
        contentAlignment = Alignment.Center,
    ) {
        val metrics = with(density) { measureFloatingBar(constraints.maxWidth, items.size) }
        val barWidth = with(density) { metrics.width.toDp() }
        val itemWidth = with(density) { metrics.itemWidth.toDp() }
        val itemTop = with(density) { (BottomBarHeight.roundToPx() - BottomBarItemHeight.roundToPx()) / 2 }
        val barSize = IntSize(metrics.width, with(density) { BottomBarHeight.roundToPx() })
        val pressedTargetScale = couiOpen17PressedScale(
            widthPx = barSize.width.toFloat(), heightPx = barSize.height.toFloat(),
            density = density.density,
        )
        val candyMotion = max(barSize.width, barSize.height) > 2 * min(barSize.width, barSize.height)

        LaunchedEffect(pressed, pressedTargetScale, candyMotion) {
            if (pressed) {
                pressScale.animateTo(
                    targetValue = pressedTargetScale,
                    animationSpec = spring(
                        dampingRatio = 1f,
                        stiffness = springStiffness(if (candyMotion) .3f else .25f),
                        visibilityThreshold = .001f,
                    ),
                    initialVelocity = 0f,
                )
            } else {
                pressScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = if (candyMotion) 0.5f else 0.4f,
                        stiffness = springStiffness(.5f),
                        visibilityThreshold = 0.0001f,
                    ),
                )
            }
        }

        Box(
            modifier = Modifier
                .bottomBarCollapseGeometry(collapseState, barWidth, BottomBarHeight, maxWidth)
                .width(barWidth)
                .height(BottomBarHeight)
                .testTag("standardBottomBarSurface")
                .onGloballyPositioned { onCapsuleBoundsChanged(it.boundsInWindow()) }
                .bottomBarStartupReveal(startupRevealProgress)
                .graphicsLayer {
                    val nativeMotion = 1f - (collapseState?.progress ?: 0f)
                    translationX = touchMotion.translationX * nativeMotion
                    translationY = touchMotion.translationY * nativeMotion
                    // The native compose-motion aggregator adds each unit's delta from 1.
                    scaleX = 1f + (pressScale.value + touchMotion.scaleX - 2f) * nativeMotion
                    scaleY = 1f + (pressScale.value + touchMotion.scaleY - 2f) * nativeMotion
                    clip = false
                }
                .bottomBarCollapseGestures(collapseState, startupRevealProgress)
                .pointerInput(
                    items.map { it.label }, currentSelectedIndex, metrics, itemTop,
                    layoutDirection, collapseState, interactive, hideLabels,
                ) {
                    val itemBottom = itemTop + BottomBarItemHeight.roundToPx()
                    val maxStretchDistancePx = BottomBarMaxStretchDistance.toPx()
                    val maxDeformDistancePx = BottomBarMaxDeformDistance.toPx()

                    fun itemIndexAt(position: Offset): Int? = metrics.touchItem(
                        position, itemTop, itemBottom, items.size, layoutDirection,
                    )

                    awaitEachGesture {
                        val down = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial,
                        )
                        if (down.isConsumed || miniature || !window.isWindowFocused ||
                            collapseState?.interactionReady == false
                        ) return@awaitEachGesture
                        if (currentStartupRevealProgress() < 1f) {
                            down.consume()
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.forEach { it.consume() }
                            } while (event.changes.any { it.pressed })
                            return@awaitEachGesture
                        }
                        // This pointer node is inside the animated layer, matching Android View's
                        // inverse-transformed local MotionEvent coordinates used by C17.
                        val downPosition = down.position
                        var lastPosition = downPosition
                        var releaseItem: Int? = null
                        var released = false
                        val velocityTracker = VelocityTracker().apply {
                            addPosition(down.uptimeMillis, down.position)
                        }

                        touchMotion.beginDrag(maxStretchDistancePx)
                        pressed = true
                        spotlightHolder.down(downPosition)

                        try {
                            while (true) {
                                // Observe the final pass so a parent can take the gesture
                                // (scroll or collapse) without also committing a tab.
                                val event = awaitPointerEvent(PointerEventPass.Final)
                                val change = event.changes.singleOrNull() ?: break
                                if (change.id != down.id || change.isConsumed || !interactive) break
                                if (!change.previousPressed) continue // Final pass of the original DOWN.
                                lastPosition = change.position
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val localPosition = lastPosition
                                val rawDrag = Offset(
                                    x = touchMotion.correctedDeltaX(
                                        localPosition.x - downPosition.x,
                                    ),
                                    y = touchMotion.correctedDeltaY(
                                        localPosition.y - downPosition.y,
                                    ),
                                )
                                if (change.pressed) {
                                    spotlightHolder.move(localPosition)
                                    // Preview on entering a child, independently of the 5 px motion gate.
                                    // Keep the preview across gaps but roll it back outside the capsule.
                                    slidePreview = if (localPosition.x in 0f..size.width.toFloat() &&
                                        localPosition.y in 0f..size.height.toFloat()
                                    ) {
                                        itemIndexAt(localPosition) ?: slidePreview
                                    } else null
                                    if (
                                        abs(rawDrag.x) >= BottomBarMotionDeadZonePx ||
                                        abs(rawDrag.y) >= BottomBarMotionDeadZonePx
                                    ) {
                                        val deform = couiOpen17BottomBarDeform(
                                            rawDrag = rawDrag,
                                            widthPx = size.width.toFloat(),
                                            heightPx = size.height.toFloat(),
                                            maxDistancePx = maxDeformDistancePx,
                                        )
                                        touchMotion.dragTo(
                                            target = BottomBarMotionTarget(
                                                translationX = couiOpen17RubberBand(
                                                    offset = rawDrag.x,
                                                    curveRatio = BottomBarRubberCurveRatio,
                                                    maxDistancePx = maxStretchDistancePx,
                                                ),
                                                translationY = couiOpen17RubberBand(
                                                    offset = rawDrag.y,
                                                    curveRatio = BottomBarRubberCurveRatio,
                                                    maxDistancePx = maxStretchDistancePx,
                                                ),
                                                scaleX = deform.scaleX,
                                                scaleY = deform.scaleY,
                                            ),
                                        )
                                    }
                                } else {
                                    // A pending slide survives the space between children. A tap
                                    // in a gap has no preview, and parent capture never reaches UP.
                                    releaseItem = itemIndexAt(localPosition) ?: slidePreview?.takeIf {
                                        localPosition.x in 0f..size.width.toFloat() &&
                                            localPosition.y in 0f..size.height.toFloat()
                                    }
                                    released = true
                                    break
                                }
                            }
                        } finally {
                            slidePreview = null
                            pressed = false
                            spotlightHolder.release(lastPosition)
                            val releaseVelocity = if (released) {
                                runCatching { velocityTracker.calculateVelocity() }.getOrNull()
                            } else {
                                null
                            }
                            touchMotion.release(
                                released = released,
                                velocityX = releaseVelocity?.x ?: 0f,
                                velocityY = releaseVelocity?.y ?: 0f,
                                size = size,
                                density = this.density,
                            )
                        }
                        releaseItem?.let(currentOnItemSelected)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            CollapsibleBottomBarSurface(collapseState, background = {
                FloatingBarMaterial(darkTheme, spotlightHolder,
                    Modifier.fillMaxSize().bottomBarStartupMaterialWidth(startupRevealProgress)
                        .snowSurface(capsule = true, motion = touchMotion),
                    Modifier.fillMaxSize(),
                )
            }) {

            Box(
                modifier = Modifier.fillMaxSize()
                    .then(LocalCouiOpen17ChromeForeground.current)
                    .graphicsLayer {
                        alpha = contentOpacity().coerceIn(0f, 1f) * (collapseState?.expandedContentAlpha ?: 1f)
                        clip = collapseState != null
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
                        .then(if (collapseState?.folderCollapsed == true) Modifier.clearAndSetSemantics {} else Modifier),
                contentAlignment = Alignment.Center,
            ) {
            Row(
                modifier = Modifier.requiredWidth(barWidth).height(BottomBarHeight)
                    .bottomBarStartupContentClip(startupRevealProgress)
                    .padding(horizontal = BottomBarHorizontalPadding)
                    .padding(top = with(density) { itemTop.toDp() }),
                horizontalArrangement = Arrangement.spacedBy(BottomBarItemSpacing),
                verticalAlignment = Alignment.Top,
            ) {
                items.forEachIndexed { index, item ->
                    val itemSelected = index == previewIndex
                    val itemColor = if (itemSelected) selectedColor else unselectedColor
                    val logicalCenter = metrics.center(index)
                    Column(
                        modifier = Modifier
                            .width(itemWidth)
                            .height(BottomBarItemHeight)
                            .graphicsLayer {
                                val collapse = collapseState?.progress ?: 0f
                                val width = with(density) { barWidth.toPx() }
                                val center = if (layoutDirection == LayoutDirection.Ltr) logicalCenter else width - logicalCenter
                                translationX = (width / 2f - center) *
                                    (1f - currentStartupRevealProgress().coerceIn(0f, 1f) * (1f - collapse))
                            }
                            .floatingItemMask(
                                enabled = interactive,
                                showMask = !hideLabels,
                                itemKey = item.label,
                                dark = darkTheme,
                                focusColor = couiOpen17FocusColor(colors.primary, darkTheme),
                            ) { currentOnItemSelected(index) }
                            .clearAndSetSemantics {
                                selected = itemSelected
                                role = Role.Tab
                                contentDescription = item.label
                                onClick(label = item.label) {
                                    if (interactive) {
                                        currentOnItemSelected(index)
                                        true
                                    } else false
                                }
                            },
                        verticalArrangement = if (hideLabels) Arrangement.Center else Arrangement.Top,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (!hideLabels) {
                            Spacer(modifier = Modifier.height(BottomBarIconTopMargin))
                        }
                        // COUIFadeMaskImageView draws DST_IN on a new, empty layer *after*
                        // drawing the icon. Applying it to this vector would erase its tint.
                        Image(
                            imageVector = if (itemSelected) {
                                selectedIcons?.getOrNull(index) ?: item.icon
                            } else {
                                unselectedIcons?.getOrNull(index) ?: item.icon
                            },
                            contentDescription = null,
                            modifier = Modifier.size(BottomBarIconSize),
                            colorFilter = ColorFilter.tint(itemColor),
                        )
                        if (!hideLabels) {
                            Spacer(modifier = Modifier.height(BottomBarIconTitleGap))
                            if (LocalPreviewTextPlaceholders.current) {
                                PreviewTextLine(20.dp, 4.dp, itemColor.copy(alpha = .7f))
                            } else BasicText(
                                text = item.label,
                                modifier = Modifier.fillMaxWidth(),
                                style = TextStyle(
                                    color = itemColor,
                                    fontFamily = FontFamily.SansSerif,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = exactTitleSize,
                                    textAlign = TextAlign.Center,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
            }
            BottomBarFolderIcon(collapseState, BottomBarHeight, selectedColor, contentOpacity)
            }
        }
    }
}

@Composable
private fun rememberCouiOpen17BottomBarTouchMotion(): CouiOpen17BottomBarTouchMotion {
    return remember { CouiOpen17BottomBarTouchMotion() }
}

/** Retargetable bottom-bar spring for drag translation and deformation. */
private class CouiOpen17BottomBarTouchMotion : SnowSurfaceMotion {
    // These are polled by the existing snow clock. No extra snapshot writes or animations.
    override var velocityX = 0f
        private set
    override var velocityY = 0f
        private set
    override var stretchRateX = 0f
        private set
    override var stretchRateY = 0f
        private set
    private var pulled = false
    override val active get() = pulled && (
        translationXAnimation.isRunning || translationYAnimation.isRunning ||
            scaleXAnimation.isRunning || scaleYAnimation.isRunning
        )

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
    private var baseDistanceX = 0f
    private var baseDistanceY = 0f

    init {
        attach(
            animation = translationXAnimation,
            finalPosition = 0f,
            minimumVisibleChange = BottomBarRubberVisibilityThreshold,
            onUpdate = { value, speed ->
                translationX = value
                velocityX = speed
            },
        )
        attach(
            animation = translationYAnimation,
            finalPosition = 0f,
            minimumVisibleChange = BottomBarRubberVisibilityThreshold,
            onUpdate = { value, speed ->
                translationY = value
                velocityY = speed
            },
        )
        attach(
            animation = scaleXAnimation,
            finalPosition = 1f,
            minimumVisibleChange = BottomBarDeformVisibilityThreshold,
            onUpdate = { value, speed ->
                scaleX = value
                stretchRateX = speed
            },
        )
        attach(
            animation = scaleYAnimation,
            finalPosition = 1f,
            minimumVisibleChange = BottomBarDeformVisibilityThreshold,
            onUpdate = { value, speed ->
                scaleY = value
                stretchRateY = speed
            },
        )
    }

    private inline fun attach(
        animation: SpringAnimation,
        finalPosition: Float,
        minimumVisibleChange: Float,
        crossinline onUpdate: (Float, Float) -> Unit,
    ) {
        animation.spring = SpringForce(finalPosition)
        animation.minimumVisibleChange = minimumVisibleChange
        animation.addUpdateListener { _, value, speed -> onUpdate(value, speed) }
    }

    private fun configureSprings(stiffness: Float, dampingRatio: Float) {
        animations.forEach { animation ->
            animation.spring.stiffness = stiffness
            animation.spring.dampingRatio = dampingRatio
        }
    }

    fun beginDrag(maximumStretchDistance: Float) {
        cancel()
        configureSprings(springStiffness(.15f), .85f)
        baseDistanceX = couiOpen17InverseRubberBand(
            result = translationX,
            curveRatio = BottomBarRubberCurveRatio,
            maxDistancePx = maximumStretchDistance,
        )
        baseDistanceY = couiOpen17InverseRubberBand(
            result = translationY,
            curveRatio = BottomBarRubberCurveRatio,
            maxDistancePx = maximumStretchDistance,
        )
    }

    fun correctedDeltaX(rawDelta: Float): Float = baseDistanceX + rawDelta

    fun correctedDeltaY(rawDelta: Float): Float = baseDistanceY + rawDelta

    fun dragTo(target: BottomBarMotionTarget) {
        pulled = true
        translationXAnimation.animateToFinalPosition(target.translationX)
        translationYAnimation.animateToFinalPosition(target.translationY)
        scaleXAnimation.animateToFinalPosition(target.scaleX)
        scaleYAnimation.animateToFinalPosition(target.scaleY)
    }

    fun release(
        released: Boolean,
        velocityX: Float,
        velocityY: Float,
        size: IntSize,
        density: Float,
    ) {
        // Lifting outside the bar is a valid rebound. A captured/cancelled gesture is not.
        if (!released) pulled = false
        animations.forEach { it.cancel() }
        val stiffness = springStiffness(handUpResponse(size, density))
        fun releaseAxis(animation: SpringAnimation, value: Float, rest: Float, velocity: Float) {
            val initial = handUpVelocity(velocity, value - rest, density)
            animation.spring.stiffness = stiffness
            animation.spring.dampingRatio = handUpDamping(initial)
            animation.setStartValue(value)
            animation.setStartVelocity(initial)
            animation.animateToFinalPosition(rest)
        }
        releaseAxis(translationXAnimation, translationX, 0f, velocityX)
        releaseAxis(translationYAnimation, translationY, 0f, velocityY)
        // COUIDeformAnimatorUnit settles each axis independently within its rest epsilon.
        if (abs(scaleX - 1f) < .002f) {
            scaleX = 1f
            stretchRateX = 0f
            scaleXAnimation.setStartValue(1f).setStartVelocity(0f)
        } else releaseAxis(scaleXAnimation, scaleX, 1f, velocityX)
        if (abs(scaleY - 1f) < .002f) {
            scaleY = 1f
            stretchRateY = 0f
            scaleYAnimation.setStartValue(1f).setStartVelocity(0f)
        } else releaseAxis(scaleYAnimation, scaleY, 1f, velocityY)
    }

    fun cancel() {
        pulled = false
        animations.forEach { it.cancel() }
        velocityX = 0f
        velocityY = 0f
        stretchRateX = 0f
        stretchRateY = 0f
    }
}

private data class BottomBarMotionTarget(
    val translationX: Float,
    val translationY: Float,
    val scaleX: Float,
    val scaleY: Float,
) {
    companion object {
        val Rest = BottomBarMotionTarget(
            translationX = 0f,
            translationY = 0f,
            scaleX = 1f,
            scaleY = 1f,
        )
    }
}

private data class BottomBarDeformTarget(
    val scaleX: Float,
    val scaleY: Float,
)

/** C17 TouchMotionRubberBand: M * (1 - 1 / (ratio * |offset| / M + 1)). */
private fun couiOpen17RubberBand(
    offset: Float,
    curveRatio: Float,
    maxDistancePx: Float,
): Float {
    if (maxDistancePx <= 0f) return 0f
    return (1f - 1f / (curveRatio * abs(offset) / maxDistancePx + 1f)) *
        maxDistancePx * sign(offset)
}

private fun couiOpen17InverseRubberBand(
    result: Float,
    curveRatio: Float,
    maxDistancePx: Float,
): Float {
    if (maxDistancePx <= 0f) return result
    val magnitude = abs(result)
    if (magnitude >= maxDistancePx) return maxDistancePx * sign(result)
    val remaining = maxDistancePx - magnitude
    if (curveRatio <= 0f || remaining <= 0f) return result
    return maxDistancePx * magnitude / (curveRatio * remaining) * sign(result)
}

private fun couiOpen17BottomBarDeform(
    rawDrag: Offset,
    widthPx: Float,
    heightPx: Float,
    maxDistancePx: Float,
): BottomBarDeformTarget {
    if (maxDistancePx <= 0f) return BottomBarDeformTarget(1f, 1f)

    val maxScale = couiOpen17BottomBarMaxDeformScale(widthPx, heightPx)

    fun axisScale(distance: Float): Float {
        val rubberDistance = couiOpen17RubberBand(
            offset = abs(distance),
            curveRatio = BottomBarDeformCurveRatio,
            maxDistancePx = maxDistancePx,
        )
        return 1f + rubberDistance / maxDistancePx * (maxScale - 1f)
    }

    val absX = abs(rawDrag.x)
    val absY = abs(rawDrag.y)
    val horizontalStretch = axisScale(absX)
    val verticalStretch = axisScale(absY)
    val horizontal = BottomBarDeformTarget(
        scaleX = horizontalStretch,
        scaleY = 1f / horizontalStretch,
    )
    val vertical = BottomBarDeformTarget(
        scaleX = 1f / verticalStretch,
        scaleY = verticalStretch,
    )
    val total = absX + absY
    if (total <= 0f) return BottomBarDeformTarget(1f, 1f)
    if (absY <= 0f) return horizontal
    if (absX <= 0f) return vertical

    val horizontalWeight = absX / total
    val verticalWeight = absY / total
    return BottomBarDeformTarget(
        scaleX = exp(
            ln(horizontal.scaleX) * horizontalWeight +
                ln(vertical.scaleX) * verticalWeight,
        ),
        scaleY = exp(
            ln(horizontal.scaleY) * horizontalWeight +
                ln(vertical.scaleY) * verticalWeight,
        ),
    )
}

private fun couiOpen17BottomBarMaxDeformScale(widthPx: Float, heightPx: Float): Float {
    if (widthPx <= 0f || heightPx <= 0f) return 1f
    val area = widthPx * heightPx
    if (area <= BottomBarDeformReferenceAreaPx) return BottomBarMaxDeformScale

    val aspectRatio = max(widthPx, heightPx) / min(widthPx, heightPx)
    val decay = (
        BottomBarDeformAreaDecay * ln(area / BottomBarDeformReferenceAreaPx) +
            BottomBarDeformAspectDecay * (aspectRatio - 1f)
        ).coerceAtMost(1f)
    return max(
        (BottomBarMaxDeformScale - BottomBarMinDeformScale) * (1f - decay) +
            BottomBarMinDeformScale,
        BottomBarMinDeformScale,
    )
}

private val BottomBarIconTopMargin = 4.dp
private val BottomBarIconTitleGap = 2.dp
private val BottomBarMaxStretchDistance = 28.dp
private val BottomBarMaxDeformDistance = 150.dp

private const val BottomBarMotionDeadZonePx = 5f
private const val BottomBarRubberCurveRatio = 0.05f
private const val BottomBarDeformCurveRatio = 0.55f
private const val BottomBarMaxDeformScale = 1.2f
private const val BottomBarMinDeformScale = 1.03f
private const val BottomBarDeformReferenceAreaPx = 38_416f
private const val BottomBarDeformAreaDecay = 0.35f
private const val BottomBarDeformAspectDecay = 0.015f
private const val BottomBarRubberVisibilityThreshold = 0.5f
private const val BottomBarDeformVisibilityThreshold = 0.0005f

@Composable
internal fun FloatingBarMaterial(
    darkTheme: Boolean,
    spotlightHolder: ChromeSpotlightHolder, modifier: Modifier, lightModifier: Modifier,
) {
    val effects = LocalCouiOpen17Effects.current
    ChromeGlassSurface(ChromeSurface.FloatingBar, darkTheme, modifier)

    // BaseBottomFloatingMenuView draws the spotlight after its material edge but before
    // dispatching child icons/text, so the content stays crisp above the moving light.
    val spotStyle = CouiOpen17SpotlightRenderer.Style.FloatingBar
    if (effects.spotlight) AndroidView(
        factory = { context ->
            CouiOpen17TopBarSpotlightView(
                context = context,
                darkTheme = darkTheme,
                style = spotStyle,
            )
        },
        update = { view ->
            view.spotlight.updateAppearance(spotStyle, darkTheme)
            spotlightHolder.bind(view.spotlight)
        },
        modifier = lightModifier,
    ) else SideEffect { spotlightHolder.bind(null) }
}

