package com.mi.couiopen17

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.registerOnLayoutRectChanged
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize

/** Axis-aligned translation and scale used by tab swipes and predictive back. */
internal data class AppBarSampleArea(
    val pixels: IntSize,
    val sourceOrigin: Offset,
    val sourceScale: Offset,
    val outputOrigin: Offset,
    val outputScale: Offset,
)

/** Intersect in root pixels before filtering. An offscreen neighbour must not bleed back in. */
internal fun appBarSampleArea(
    source: Rect,
    sourceSize: IntSize,
    target: Rect,
    targetSize: IntSize,
    viewport: IntSize,
): AppBarSampleArea? {
    if (!source.isFinite || !target.isFinite || source.isEmpty || target.isEmpty ||
        sourceSize.width <= 0 || sourceSize.height <= 0 || targetSize.width <= 0 || targetSize.height <= 0 ||
        viewport.width <= 0 || viewport.height <= 0
    ) return null
    val common = source.intersect(target)
    if (common.isEmpty) return null
    val x = AppBarBlurKernel.crop(common.left, common.right, viewport.width)
    val y = AppBarBlurKernel.crop(common.top, common.bottom, viewport.height)
    if (x.height == 0 || y.height == 0) return null
    val origin = Offset(x.top.toFloat(), y.top.toFloat())
    val inverse = Offset(targetSize.width / target.width, targetSize.height / target.height)
    return AppBarSampleArea(
        pixels = IntSize(x.height, y.height),
        sourceOrigin = source.topLeft - origin,
        sourceScale = Offset(source.width / sourceSize.width, source.height / sourceSize.height),
        outputOrigin = Offset((origin.x - target.left) * inverse.x, (origin.y - target.top) * inverse.y),
        outputScale = inverse,
    )
}

internal fun Modifier.appBarSample(backdrop: LayerBackdrop, alpha: Float, capturePage: Boolean): Modifier =
    then(AppBarSample(backdrop, alpha, capturePage))

private data class AppBarSample(val backdrop: LayerBackdrop, val alpha: Float, val capturePage: Boolean) :
    ModifierNodeElement<AppBarSampleNode>() {
    override fun create() = AppBarSampleNode(this)
    override fun update(node: AppBarSampleNode) { node.request = this }
    override fun InspectorInfo.inspectableProperties() {
        name = "couiAppBarSample"
        properties["alpha"] = alpha
    }
}

private fun LayoutCoordinates.frameInRoot() = Rect(
    localToRoot(Offset.Zero),
    localToRoot(Offset(size.width.toFloat(), size.height.toFloat())),
)

private class AppBarSampleNode(var request: AppBarSample) : Modifier.Node(), DrawModifierNode {
    private var texture: GraphicsLayer? = null
    private val kernels = CouiOpen17BlurKernels()
    private var listener: DelegatableNode.RegistrationHandle? = null

    override fun onAttach() {
        // A translated page can move relative to the window without remeasuring its header.
        listener = registerOnLayoutRectChanged(0, 0) { invalidateDraw() }
    }

    override fun ContentDrawScope.draw() {
        val backdrop = request.backdrop
        val from = backdrop.source
        if (from != null && from.isAttached && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
            val to = requireLayoutCoordinates()
            val area = appBarSampleArea(
                from.frameInRoot(), backdrop.recordedSize, to.frameInRoot(), to.size,
                to.findRootCoordinates().size,
            )
            if (area != null) drawFiltered(backdrop.layer, area)
        }
        // The following tint always uses the full moving View, including its hidden portion.
        drawContent()
    }

    private fun ContentDrawScope.drawFiltered(source: GraphicsLayer, area: AppBarSampleArea) {
        val layer = texture ?: requireGraphicsContext().createGraphicsLayer().also { texture = it }
        if (layer.size != area.pixels) {
            kernels.configure(area.pixels, AppBarBlurKernel.RadiusPx, true, BlurColors())
            layer.renderEffect = kernels.blur
        }
        layer.alpha = (request.alpha * 255f).toInt() / 255f
        layer.record(area.pixels) { drawPage(source, area) }
        clipRect {
            translate(area.outputOrigin.x, area.outputOrigin.y) {
                scale(area.outputScale.x, area.outputScale.y, Offset.Zero) {
                    // The capsule needs the composited background. During the
                    // fade, keep the sharp page under the translucent filter
                    // in the recording, just as it is on the native window.
                    if (request.capturePage) drawPage(source, area)
                    drawLayer(layer)
                }
            }
        }
    }

    private fun DrawScope.drawPage(source: GraphicsLayer, area: AppBarSampleArea) {
        translate(area.sourceOrigin.x, area.sourceOrigin.y) {
            scale(area.sourceScale.x, area.sourceScale.y, Offset.Zero) { drawLayer(source) }
        }
    }

    override fun onDetach() {
        listener?.unregister()
        listener = null
        texture?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        texture = null
    }
}
