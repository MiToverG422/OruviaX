package com.mi.couiopen17

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toIntSize

// HWUI 17.0.2.301. The only nonzero layout inset for these two views is bottom.
// The output is just the premultiplied white contribution. Plus adds it once to
// the opaque page, independently of the glass, edge and touch layers above it.
internal const val ChromeCausticShader = """
uniform shader page;
uniform float2 halfBounds;
uniform float band;
uniform float corner;
uniform float oval;
uniform float strength;
uniform float3 curve;
uniform float2 response;

float distanceToCore(float2 p, float2 h) {
    if (oval > 0.5) {
        float2 scaled = p / max(h, float2(0.001));
        float r = length(scaled);
        return r * (r - 1.0) / max(length(scaled / max(h, float2(0.001))), 0.00001);
    }
    float2 edge = abs(p) - h + corner;
    return length(max(edge, float2(0.0))) + min(0.0, max(edge.x, edge.y)) - corner;
}

half4 main(float2 xy) {
    float2 p = xy - halfBounds;
    if (strength <= 0.001 || band <= 0.0 || any(greaterThan(abs(p), halfBounds))) return half4(0.0);
    float d = distanceToCore(p, halfBounds - band);
    if (d >= band) return half4(0.0);
    float coverage = 1.0 - smoothstep(0.0, band, d);
    float height = smoothstep(0.0, 2.0 * halfBounds.y, xy.y);
    float u = coverage * pow(height, curve.z);
    float gain = mix(u, pow(u, curve.x), curve.y);
    float luma = dot(float3(page.eval(xy).rgb), float3(0.2126, 0.7152, 0.0722));
    float attenuation = 1.0 - clamp((luma - response.x) * response.y, 0.0, 1.0);
    return half4(strength * gain * attenuation * attenuation);
}
"""

/** Toolbar and bar supply round-rect outlines, including when width == height. */
internal fun RuntimeShader.causticFilter(
    size: IntSize, shadow: ChromeShadow, oval: Boolean = false,
): RenderEffect {
    val radius = minOf(size.width, size.height) * .5f
    val width = minOf(shadow.sdfPx, radius)
    val halfX = size.width * .5f
    val halfY = (size.height + shadow.bottomOffsetPx) * .5f
    setFloatUniform("halfBounds", halfX, halfY)
    setFloatUniform("band", width)
    setFloatUniform("corner", minOf(radius, halfX - width, halfY - width))
    setFloatUniform("oval", if (oval) 1f else 0f)
    setFloatUniform("strength", shadow.whiteAlpha / 255f)
    with(ChromeCausticSpec) {
        setFloatUniform("curve", ShapeExponent, PowerWeight, VerticalExponent)
        setFloatUniform("response", LuminanceThreshold, LuminanceIntensity)
    }
    return RenderEffect.createRuntimeShaderEffect(this, "page")
}

@Composable
internal fun rememberChromeCaustic(): RuntimeShader? = remember {
    try {
        RuntimeShader(ChromeCausticShader)
    } catch (error: IllegalArgumentException) {
        Log.w("CouiOpen17Chrome", "Caustic unavailable, using the ordinary shadow", error)
        null
    }
}

internal fun Modifier.chromeCaustic(
    source: LayerBackdrop, shader: RuntimeShader, surface: ChromeSurface, dark: Boolean, solid: Color?,
    shadowProgress: Float = 1f,
): Modifier = then(Caustic(source, shader, surface, dark, solid, shadowProgress))

private data class Caustic(
    val source: LayerBackdrop, val shader: RuntimeShader,
    val surface: ChromeSurface, val dark: Boolean, val solid: Color?,
    val shadowProgress: Float,
) : ModifierNodeElement<CausticNode>() {
    override fun create() = CausticNode(this)
    override fun update(node: CausticNode) { node.request = this }
    override fun InspectorInfo.inspectableProperties() { name = "couiOpen17Caustic" }
}

private class CausticNode(var request: Caustic) :
    Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
    private var anchor: LayoutCoordinates? = null
    private var light: GraphicsLayer? = null
    private var bounds = IntSize.Zero
    private var applied: Caustic? = null
    private var appliedDensity = 0f
    private var captureSize = IntSize.Zero

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        anchor = coordinates
        invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        if (request.shadowProgress > 0f && !size.isEmpty() && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
            drawLight()
        }
        drawContent()
    }

    private fun ContentDrawScope.drawLight() {
        val solid = request.solid
        val origin = if (solid == null) request.source.originOf(anchor) ?: return else null
        val layer = light ?: requireGraphicsContext().createGraphicsLayer().also {
            it.blendMode = BlendMode.Plus
            light = it
        }
        val measured = size.toIntSize()
        if (applied != request || bounds != measured || appliedDensity != density) {
            val shadow = chromeShadow(
                request.surface == ChromeSurface.FloatingBar, request.dark, density,
                search = request.surface == ChromeSurface.SearchCapsule,
            ).atProgress(request.shadowProgress)
            // Grow the light footprint only. Never translate the outline or expand it by W.
            captureSize = IntSize(measured.width, measured.height + shadow.bottomOffsetPx)
            layer.renderEffect = request.shader.causticFilter(measured, shadow).asComposeRenderEffect()
            bounds = measured
            applied = request
            appliedDensity = density
        }
        val page = request.source.layer
        layer.record(captureSize) {
            if (solid != null) drawRect(solid)
            else if (origin != null) translate(-origin.x, -origin.y) { drawLayer(page) }
        }
        drawLayer(layer)
    }

    override fun onDetach() {
        light?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        light = null
        applied = null
        anchor = null
    }
}
