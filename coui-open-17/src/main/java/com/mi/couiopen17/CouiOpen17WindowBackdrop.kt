package com.mi.couiopen17

import android.util.Log
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerCompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toIntSize
import kotlin.math.ceil
import kotlin.math.floor

private class WindowSource(val view: View) {
    var readers by mutableIntStateOf(0)
    var coordinates: LayoutCoordinates? = null
    var recorded by mutableStateOf<GraphicsLayer?>(null)
}

private val LocalWindowSource = staticCompositionLocalOf<WindowSource?> { null }

/** No readiness delay for native windows, solid menus or standalone previews. */
@Composable
internal fun popupAwaitingBackdrop(textureReady: Boolean): Boolean {
    if (LocalCouiOpen17Render.current.native || !LocalCouiOpen17Effects.current.backgroundBlur) return false
    val source = LocalWindowSource.current ?: return false
    return source.view.isHardwareAccelerated && (source.recorded == null || !textureReady)
}

/** Each independent UI (including a miniature preview) owns its own subtree. */
@Composable
internal fun CouiOpen17BackdropRoot(content: @Composable () -> Unit) {
    val view = LocalView.current
    val source = remember(view) { WindowSource(view) }
    val capture = if (source.readers > 0) {
        val layer = rememberGraphicsLayer()
        DisposableEffect(layer) {
            onDispose {
                source.recorded = null
                source.coordinates = null
            }
        }
        Modifier.onGloballyPositioned { source.coordinates = it }
            .drawWithContent {
                if (size.isEmpty() || !drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                    source.recorded = null
                    drawContent()
                } else {
                    // Replay the same display list on the host. Never draw an AndroidView twice.
                    layer.record(size.toIntSize()) { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                    source.recorded = layer
                }
            }
    } else Modifier
    CompositionLocalProvider(LocalWindowSource provides source) {
        Box(capture, propagateMinConstraints = true) { content() }
    }
}

/** All offsets and the blur radius are physical screen pixels, relative to the source. */
internal data class CouiOpen17WindowSample(
    val sourceScale: Offset,
    val targetScale: Offset,
    val targetOrigin: Offset,
    val sampleOrigin: Offset,
    val sampleSize: IntSize,
)

internal fun couiOpen17WindowSample(
    source: Rect,
    sourceSize: IntSize,
    target: Rect,
    targetSize: IntSize,
    radiusPx: Float,
    step: Float,
    kernel: WindowKawase? = null,
    overscan: Offset = Offset.Zero,
): CouiOpen17WindowSample? {
    if (!source.isFinite || !target.isFinite || source.isEmpty || target.isEmpty ||
        !step.isFinite() || step <= 0f || !radiusPx.isFinite() || radiusPx <= 0f ||
        !source.overlaps(target) || sourceSize.width <= 0 || sourceSize.height <= 0 ||
        targetSize.width <= 0 || targetSize.height <= 0
    ) return null

    // Anchor the downsample grid to the host while the sheet slides or stretches.
    val origin = target.topLeft - source.topLeft
    val padding = kernel?.supportPx?.toFloat() ?: (2 * radiusPx)
    // During an edge drag the portion beyond the host must still get an opaque fill.
    val begin = origin - overscan
    val end = target.bottomRight - source.topLeft + overscan
    val x = floor((begin.x - padding).coerceAtLeast(minOf(0f, begin.x)) / step)
    val y = floor((begin.y - padding).coerceAtLeast(minOf(0f, begin.y)) / step)
    val right = ceil((end.x + padding).coerceAtMost(maxOf(source.width, end.x)) / step)
    val bottom = ceil((end.y + padding).coerceAtMost(maxOf(source.height, end.y)) / step)
    // RenderEffect freezes the sampling limits. Reallocating the chain for every
    // 16 px of the opening spring is expensive on a high-density display. Reserve
    // the unscaled viewport once, still covering the full kernel on both edges
    // when dragged or stretched. Keep the compatibility Gaussian crop unchanged.
    fun length(required: Float, measured: Int, host: Float): Int {
        if (kernel == null) return required.toInt()
        val resting = ceil(minOf(measured + 2 * radiusPx, host) / step)
        val align = 16 / kernel.step
        return ((maxOf(required, resting).toInt() + align - 1) / align) * align
    }
    fun start(first: Float, last: Float, span: Int, host: Float): Float {
        if (kernel == null) return first * step
        val hostEnd = ceil(host / step)
        // The clamped interval must contain [first, last] even when the popup
        // extends beyond the host. The grid stays anchored to screen pixels.
        val desired = floor((first + last - span) / 2).coerceIn(0f, maxOf(0f, hostEnd - span))
        return desired.coerceIn(last - span, first) * step
    }
    val width = length(right - x, targetSize.width, source.width)
    val height = length(bottom - y, targetSize.height, source.height)
    return CouiOpen17WindowSample(
        sourceScale = Offset(source.width / sourceSize.width, source.height / sourceSize.height),
        targetScale = Offset(target.width / targetSize.width, target.height / targetSize.height),
        targetOrigin = origin,
        sampleOrigin = Offset(start(x, right, width, source.width), start(y, bottom, height, source.height)),
        sampleSize = IntSize(width, height),
    )
}

private fun LayoutCoordinates.screenRect(): Rect {
    val end = Offset(size.width.toFloat(), size.height.toFloat())
    return Rect(localToScreen(Offset.Zero), localToScreen(end))
}

private class WindowReader(
    val source: WindowSource,
    val view: View,
    val radius: Float,
    val step: Float,
    val kernel: WindowKawase?,
    val menuTravel: Float?,
) {
    var coordinates: LayoutCoordinates? = null
    var area by mutableStateOf<CouiOpen17WindowSample?>(null)
    var frame by mutableIntStateOf(0)
    // A temporary null coordinate must not repaint a live menu as a white
    // rectangle. Only reuse this reader's own filtered layer and geometry.
    var recordedMenu: CouiOpen17WindowSample? = null
    var recordedLayer: GraphicsLayer? = null
    var recordedSize = Size.Zero

    fun update() {
        val from = source.coordinates
        val to = coordinates
        area = if (from?.isAttached == true && to?.isAttached == true &&
            source.view.windowToken != null && view.windowToken != null &&
            view.windowToken != source.view.windowToken && view.rootView !== source.view.rootView
        ) {
            val target = to.screenRect()
            val overscan = menuTravel?.let { popupOverscan(target.width, target.height, it) } ?: Offset.Zero
            couiOpen17WindowSample(from.screenRect(), from.size, target, to.size, radius, step, kernel, overscan)
        } else null
    }
}

/** An empty backing layer in a Popup/Dialog. Its owner's border and press light stay above it. */
@Composable
internal fun CouiOpen17WindowBackdrop(
    modifier: Modifier,
    shape: Shape,
    contour: MaterialContour,
    dark: Boolean,
    fallback: Color,
    hdr: Boolean = false,
    onMenuTextureReady: (() -> Unit)? = null,
) {
    val source = LocalWindowSource.current
    val view = LocalView.current
    val fixedMenu = onMenuTextureReady != null
    val solid = fallback.copy(alpha = 1f)
    // The built-in C17 menu clips the stationary texture through its moving mask.
    // Keep solid fallbacks large enough to cover the same stretched footprint.
    val menuTravel = if (fixedMenu) with(LocalDensity.current) { popupDragLimit.toPx() } else null
    fun DrawScope.fillWindow(color: Color) {
        val extra = menuTravel?.let { popupOverscan(size.width, size.height, it) } ?: Offset.Zero
        drawRect(color, -extra, Size(size.width + 2 * extra.x, size.height + 2 * extra.y))
    }
    if (source == null || source.view.rootView === view.rootView ||
        (source.view.isAttachedToWindow && !source.view.isHardwareAccelerated) ||
        (view.isAttachedToWindow && !view.isHardwareAccelerated) ||
        !LocalCouiOpen17Effects.current.backgroundBlur
    ) {
        Box(if (fixedMenu) modifier.drawBehind { fillWindow(solid) } else modifier.background(solid, shape))
        return
    }

    val material = remember(contour, dark, hdr) { windowMaterial(contour, dark, hdr) }
    val filter = remember(contour, material) {
        try {
            BuiltinWindowFilter(contour.blurPx, material)
        } catch (error: RuntimeException) {
            Log.w("CouiOpen17Window", "Kawase shader unavailable, using compatibility blur", error)
            null
        }
    }
    val menu = contour != MaterialContour.Panel
    val radiusPx = contour.blurPx.toFloat()
    val step = filter?.kernel?.step?.toFloat() ?: if (radiusPx >= 128f) 8f else if (radiusPx >= 32f) 4f else 1f
    val reader = remember(source, view, radiusPx, filter, menuTravel, solid) {
        WindowReader(source, view, radiusPx, step, filter?.kernel, menuTravel)
    }
    val texture = rememberGraphicsLayer()
    val intermediate = if (filter != null && filter.kernel.reduction > 1) rememberGraphicsLayer() else null
    // HWUI can crop RuntimeShader inputs to the current canvas clip. Resolve the
    // full light menu blur (including its sampling margin) on the working grid
    // before the moving contour can trim the filter's input to integer texels.
    val resolved = if (fixedMenu && !dark && filter != null) rememberGraphicsLayer() else null
    val compatBlur = remember(radiusPx, step) {
        BlurEffect(radiusPx / step, radiusPx / step, TileMode.Clamp)
    }
    // Some drivers accept the shader and reject an effect or a chained pass
    // later. Remember failure per material so a bad chain is never retried each frame.
    val failure = remember(filter) { booleanArrayOf(false) }
    DisposableEffect(reader) {
        // A parent graphicsLayer can animate without relayout, and a host child layer can
        // repaint without rerecording the host. Observe both windows only while visible.
        val hostTree = source.view.viewTreeObserver
        val popupTree = view.viewTreeObserver
        // Coalesce host updates. The stationary menu already reuses one crop
        // through motion; a 64 ms throttle here would visibly step its material.
        var pending = false
        val refresh = Runnable {
            pending = false
            if (source.view.isAttachedToWindow && view.isAttachedToWindow) reader.frame++
        }
        val hostDraw = ViewTreeObserver.OnPreDrawListener {
            if (!pending && source.view.rootView !== view.rootView) {
                if (fixedMenu) {
                    pending = true
                    view.postOnAnimation(refresh)
                } else pending = view.postDelayed(refresh, 64L)
            }
            true
        }
        val popupDraw = ViewTreeObserver.OnPreDrawListener {
            reader.update()
            true
        }
        hostTree.addOnPreDrawListener(hostDraw)
        popupTree.addOnPreDrawListener(popupDraw)
        source.readers++
        onDispose {
            // Observers registered before attachment are merged into the window's live tree.
            val liveHost = if (hostTree.isAlive) hostTree else source.view.viewTreeObserver
            val livePopup = if (popupTree.isAlive) popupTree else view.viewTreeObserver
            view.removeCallbacks(refresh)
            liveHost.removeOnPreDrawListener(hostDraw)
            livePopup.removeOnPreDrawListener(popupDraw)
            source.readers--
        }
    }

    Box(
        (if (fixedMenu) modifier else modifier.clip(shape))
            .onGloballyPositioned {
                reader.coordinates = it
                reader.update()
            }
            .drawBehind {
                reader.frame
                val layer = source.recorded
                val current = reader.area
                val hardware = drawContext.canvas.nativeCanvas.isHardwareAccelerated
                val sample = if (hardware && layer != null && !layer.isReleased && current != null) {
                    val start = current.sampleOrigin
                    val extent = current.sampleSize
                    if (filter != null && !failure[0]) {
                        try {
                            filter.configure(extent)
                        } catch (error: RuntimeException) {
                            failure[0] = true
                            Log.w("CouiOpen17Window", "Kawase chain unavailable, using compatibility blur", error)
                        }
                    }
                    val active = filter?.takeUnless { failure[0] }
                    val capture = if (active != null && intermediate != null) intermediate else texture
                    val divisor = active?.kernel?.captureDivisor?.toFloat() ?: step
                    val captureScale = current.sourceScale / divisor
                    capture.renderEffect = active?.reductionEffect ?: active?.textureEffect ?: compatBlur
                    val area = if (capture !== texture) IntSize(extent.width * 4, extent.height * 4) else extent
                    capture.record(area) {
                        clipRect {
                            translate(-start.x / divisor, -start.y / divisor) {
                                scale(captureScale.x, captureScale.y, Offset.Zero) {
                                    clipRect(right = layer.size.width.toFloat(), bottom = layer.size.height.toFloat()) {
                                        drawLayer(layer)
                                    }
                                }
                            }
                        }
                        // Fill only missing pixels inside the isolated, blurred texture.
                        drawRect(solid, blendMode = BlendMode.DstOver)
                    }
                    if (intermediate != null && active != null) {
                        texture.renderEffect = active.textureEffect
                        texture.record(extent) {
                            scale(.25f, .25f, Offset.Zero) { drawLayer(intermediate) }
                        }
                    }
                    if (resolved != null) {
                        resolved.compositingStrategy = LayerCompositingStrategy.Offscreen
                        resolved.record(extent) { drawLayer(texture) }
                    }
                    if (fixedMenu) {
                        reader.recordedMenu = current
                        reader.recordedLayer = layer
                        reader.recordedSize = size
                        onMenuTextureReady()
                    }
                    current
                } else if (hardware && fixedMenu && size == reader.recordedSize &&
                    source.view.isAttachedToWindow && view.isAttachedToWindow &&
                    reader.recordedLayer?.isReleased == false && !texture.isReleased && resolved?.isReleased != true
                ) {
                    reader.recordedMenu
                } else null
                if (sample == null) {
                    fillWindow(solid)
                    return@drawBehind
                }
                val shift = sample.sampleOrigin - sample.targetOrigin
                val target = sample.targetScale
                translate(shift.x / target.x, shift.y / target.y) {
                    scale(step / target.x, step / target.y, Offset.Zero) { drawLayer(resolved ?: texture) }
                }
                if (filter == null || failure[0]) {
                    fillWindow(when {
                        menu -> if (dark) Color(0x8C242426) else Color(0xA6F3F3F6)
                        dark -> Color(0xDB222222)
                        else -> Color(0xEDFFFFFF)
                    })
                }
            },
    )
}
