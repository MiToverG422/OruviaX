package com.mi.couiopen17

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.registerOnLayoutRectChanged
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toIntSize
import androidx.compose.ui.unit.toSize
import kotlin.math.roundToInt

/**
 * One page owns a display list. Its readers (header, edge light and glass)
 * keep references to this same list, never a bitmap copied on a previous frame.
 * Publish geometry as well as coordinates: Compose reuses the coordinates object
 * when a pager moves underneath fixed navigation.
 */
@Stable
internal class LayerBackdrop(
    val layer: GraphicsLayer,
    private val painter: State<ContentDrawScope.() -> Unit>,
    internal val underlay: LayerBackdrop?,
) {
    private data class Placement(
        val owner: Modifier.Node,
        val layout: LayoutCoordinates,
        val window: Rect,
        val visible: Rect,
    )

    private val placement = mutableStateOf<Placement?>(null)
    // Layout may precede the very first recording, especially when a scrolling
    // header starts sampling its own overlay. GraphicsLayer.size does not notify
    // Compose. Publish only a completed recording, and only on size/owner changes.
    private val published = mutableStateOf<Modifier.Node?>(null)
    private val pixels = mutableStateOf(IntSize.Zero)
    internal val recordedSize: IntSize get() = pixels.value
    private val ready: Placement?
        get() = placement.value?.takeIf { it.owner === published.value && it.layout.isAttached }
    val source: LayoutCoordinates? get() = ready?.layout

    internal fun publish(owner: Modifier.Node, size: IntSize) {
        pixels.value = size
        published.value = owner
    }

    internal fun bind(owner: Modifier.Node, layout: LayoutCoordinates) {
        val end = Offset(layout.size.width.toFloat(), layout.size.height.toFloat())
        val frame = Rect(layout.localToWindow(Offset.Zero), layout.localToWindow(end))
        placement.value = Placement(owner, layout, frame, layout.boundsInWindow())
    }

    internal fun unbind(owner: Modifier.Node) {
        // An outgoing header can detach after its replacement has already bound.
        if (placement.value?.owner === owner) placement.value = null
        if (published.value === owner) {
            published.value = null
            pixels.value = IntSize.Zero
        }
    }

    internal fun paint(scope: ContentDrawScope) = painter.value.invoke(scope)

    internal fun footprint(target: LayoutCoordinates, pixels: IntSize, radius: Float): GlassFootprint? {
        val current = ready ?: return null
        if (!target.isAttached) return null
        fun Rect.inTarget() = Rect(target.windowToLocal(topLeft), target.windowToLocal(bottomRight))
        return glassFootprint(current.window.inTarget(), current.visible.inTarget(), recordedSize, pixels, radius)
    }
}

@Composable
internal fun rememberLayerBackdrop(
    underlay: LayerBackdrop? = null,
    record: ContentDrawScope.() -> Unit,
): LayerBackdrop {
    val painter = rememberUpdatedState(record)
    val displayList = rememberGraphicsLayer()
    return remember(displayList, underlay) { LayerBackdrop(displayList, painter, underlay) }
}

/** The caustic samples the sharp page, in page-local pixels, before the glass is drawn. */
internal fun LayerBackdrop.originOf(anchor: LayoutCoordinates?): Offset? {
    val page = source ?: return null
    if (anchor?.isAttached != true) return null
    val point = page.windowToLocal(anchor.localToWindow(Offset.Zero))
    return point.takeIf { it.x.isFinite() && it.y.isFinite() }
}

/** A node uses at most one private recording, including during resize and drag. */
private abstract class LayerNode : Modifier.Node(), DrawModifierNode {
    private var local: GraphicsLayer? = null

    protected fun recording(): GraphicsLayer = local ?: requireGraphicsContext().createGraphicsLayer().also {
        local = it
    }

    override fun onDetach() {
        local?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        local = null
    }
}

internal fun Modifier.layerBackdrop(backdrop: LayerBackdrop, drawRecorded: Boolean = false): Modifier =
    then(PageLayer(backdrop, drawRecorded))

private data class PageLayer(val page: LayerBackdrop, val opaque: Boolean) : ModifierNodeElement<PageNode>() {
    override fun create() = PageNode(this)
    override fun update(node: PageNode) = node.replace(this)
    override fun InspectorInfo.inspectableProperties() { name = "couiPageLayer" }
}

private class PageNode(private var spec: PageLayer) : LayerNode(), GlobalPositionAwareModifierNode {
    private var layout: LayoutCoordinates? = null

    fun replace(next: PageLayer) {
        if (spec.page !== next.page) {
            spec.page.unbind(this)
            layout?.takeIf { it.isAttached }?.let { next.page.bind(this, it) }
        }
        spec = next
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        layout = coordinates
        spec.page.bind(this, coordinates)
    }

    override fun ContentDrawScope.draw() {
        if (size.isEmpty() || !drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
            drawContent()
            return
        }
        val page = spec.page
        val pixels = size.toIntSize()
        if (spec.opaque) {
            page.layer.record(pixels) { page.paint(this@draw) }
            drawLayer(page.layer)
        } else {
            // The pager must remain transparent above its moving wallpaper.
            // Record its children once and replay the same commands both on the
            // window and over the opaque sampling background. No second traversal
            // of AndroidViews, scroll state or a press animation in this frame.
            val children = recording()
            children.record(pixels) { this@draw.drawContent() }
            val replay = object : ContentDrawScope by this@draw {
                override fun drawContent() = drawLayer(children)
            }
            page.layer.record(pixels) { page.paint(replay) }
            drawLayer(children)
        }
        page.publish(this@PageNode, pixels)
    }

    override fun onDetach() {
        spec.page.unbind(this)
        layout = null
        super.onDetach()
    }
}

/**
 * All coordinates are in the consumer's pixel space. Only the visible part of a
 * translated header is a valid source. Including its hidden, transparent part
 * would darken the glass at the window edge. Keep the fractional transform when
 * snapping the offscreen buffer, including while a button is being compressed.
 */
internal data class GlassFootprint(val crop: IntRect, val origin: Offset, val magnification: Offset)

internal fun glassFootprint(
    page: Rect,
    visible: Rect,
    pageSize: IntSize,
    control: IntSize,
    radius: Float,
): GlassFootprint? {
    if (!page.isFinite || !visible.isFinite || page.isEmpty || visible.isEmpty ||
        pageSize.width <= 0 || pageSize.height <= 0 || control.width <= 0 || control.height <= 0
    ) return null
    val available = page.intersect(visible)
    val destination = Rect(Offset.Zero, control.toSize())
    if (available.intersect(destination).isEmpty) return null
    val capture = available.intersect(destination.inflate(AppBarBlurKernel.margin(radius).toFloat()))
    val crop = IntRect(
        capture.left.roundToInt(), capture.top.roundToInt(),
        capture.right.roundToInt(), capture.bottom.roundToInt(),
    )
    if (crop.width <= 0 || crop.height <= 0) return null
    return GlassFootprint(
        crop,
        page.topLeft - Offset(crop.left.toFloat(), crop.top.toFloat()),
        Offset(page.width / pageSize.width, page.height / pageSize.height),
    )
}

internal fun Modifier.textureBlur(
    backdrop: LayerBackdrop,
    shape: Shape,
    blurRadius: Float,
    colors: BlurColors = BlurColors(),
    base: Color = Color.Unspecified,
    finish: ((Float, Float) -> RenderEffect?)? = null,
): Modifier {
    val coat = graphicsLayer {
        compositingStrategy = CompositingStrategy.Offscreen
        val outline = finish?.invoke(size.width, size.height)
        // Exactly one coverage mask. The optional edge shader includes its own.
        this.shape = if (outline != null) RectangleShape else shape
        renderEffect = outline
        clip = true
    }
    return coat.then(GlassLayer(backdrop, blurRadius, colors, base))
}

private data class GlassLayer(
    val page: LayerBackdrop,
    val radiusDp: Float,
    val palette: BlurColors,
    val fallback: Color,
) : ModifierNodeElement<GlassNode>() {
    override fun create() = GlassNode(this)
    override fun update(node: GlassNode) { node.glass = this }
    override fun InspectorInfo.inspectableProperties() { name = "couiGlassLayer" }
}

private class GlassNode(var glass: GlassLayer) : LayerNode() {
    private val filtering = CouiOpen17BlurKernels()
    private var changes: DelegatableNode.RegistrationHandle? = null

    override fun onAttach() {
        changes = registerOnLayoutRectChanged(0, 0) { invalidateDraw() }
    }

    override fun onDetach() {
        changes?.unregister()
        changes = null
        super.onDetach()
    }

    override fun ContentDrawScope.draw() {
        if (glass.fallback != Color.Unspecified) drawRect(glass.fallback)
        if (!size.isEmpty() && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
            val px = glass.radiusDp * density
            val target = requireLayoutCoordinates()
            val bounds = size.toIntSize()
            val page = glass.page
            val region = page.footprint(target, bounds, px)
            if (region != null) {
                drawRegion(page, region, px)
            } else {
                // Until the new header is ready, keep applying both tints and
                // the animated radius to the live page directly below it.
                page.underlay?.let { under ->
                    under.footprint(target, bounds, px)?.let { drawRegion(under, it, px) }
                }
            }
        }
        drawContent()
    }

    private fun ContentDrawScope.drawRegion(source: LayerBackdrop, region: GlassFootprint, radius: Float) {
        val image = recording()
        val bounds = region.crop
        filtering.configure(bounds.size, radius, false, glass.palette)
        image.renderEffect = filtering.blur
        image.clip = true
        image.record(bounds.size) {
            translate(region.origin.x, region.origin.y) {
                scale(region.magnification.x, region.magnification.y, Offset.Zero) {
                    drawLayer(source.layer)
                }
            }
        }
        translate(bounds.left.toFloat(), bounds.top.toFloat()) { drawLayer(image) }
    }
}
