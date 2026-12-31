package com.mi.couiopen17

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.RenderEffect as ComposeEffect

/** C17 Fast Kawase on an opaque window crop. The quarter branch goes straight
 * to the working grid. The two coarser grids first reduce the capture 4:1. */
internal class BuiltinWindowFilter(radiusPx: Int, material: WindowMaterial) {
    val kernel = WindowKawase(radiusPx)
    private val reduction = if (kernel.reduction > 1) RuntimeShader(Reduce) else null
    private val blur = RuntimeShader(Kawase)
    private val mix = RuntimeShader(ComposeMaterial).apply {
        setFloatUniform("blendColor", material.blendChannels())
        setFloatUniform("mixColor", material.mixChannels())
        setIntUniform("mode", material.mode)
    }.effect()
    private var previous = IntSize.Zero
    var reductionEffect: ComposeEffect? = null
        private set
    var textureEffect: ComposeEffect? = null
        private set

    private fun RuntimeShader.effect() = RenderEffect.createRuntimeShaderEffect(this, "image")

    fun configure(size: IntSize) {
        if (previous == size) return
        reductionEffect = reduction?.run {
            setFloatUniform("limit", size.width * 4f - .5f, size.height * 4f - .5f)
            effect().asComposeRenderEffect()
        }
        blur.setFloatUniform("limit", size.width - .5f, size.height - .5f)
        var chain: RenderEffect? = null
        for (pass in 1 until kernel.passes) {
            // Android freezes the shader uniforms when the effect is created.
            blur.setFloatUniform("delta", kernel.offset(pass))
            val step = blur.effect()
            chain = if (chain == null) step else RenderEffect.createChainEffect(step, chain)
        }
        textureEffect = (if (chain == null) mix else RenderEffect.createChainEffect(mix, chain)).asComposeRenderEffect()
        previous = size
    }

    private companion object {
        const val Source = """
            uniform shader image;
            uniform float2 limit;
            half3 pixel(float2 p) {
                return image.eval(clamp(p, float2(0.5), limit)).rgb;
            }
        """
        const val Reduce = Source + """
            half4 main(float2 p) {
                half3 c = pixel(p + float2(1,1)) + pixel(p + float2(1,-1))
                        + pixel(p + float2(-1,1)) + pixel(p - float2(1,1));
                return half4(c * 0.25, 1);
            }
        """
        const val Kawase = Source + """
            uniform float delta;
            // Sample on texel centers even on drivers with nearest child shaders.
            half3 linearPixel(float2 p) {
                float2 base = floor(p - 0.5) + 0.5;
                float2 f = p - base;
                return mix(mix(pixel(base), pixel(base + float2(1,0)), f.x),
                           mix(pixel(base + float2(0,1)), pixel(base + float2(1,1)), f.x), f.y);
            }
            half4 main(float2 p) {
                float2 d = float2(delta, delta);
                float2 e = float2(delta, -delta);
                half3 c = pixel(p) + linearPixel(p + d) + linearPixel(p - d)
                         + linearPixel(p + e) + linearPixel(p - e);
                return half4(c * 0.2, 1);
            }
        """
        // ColorOS 17.0.2 MaterialFilter: GlowMix or Mix, then Overlay or Color Dodge.
        // These are two independent strengths. Applying another tint would flatten the result.
        const val ComposeMaterial = """
            uniform shader image;
            uniform float4 blendColor;
            uniform float4 mixColor;
            uniform int mode;
            float3 glowMix(float3 d) {
                float3 weights = float3(0.30, 0.59, 0.11);
                float s = dot(mixColor.rgb, weights);
                float3 c = d + (s - dot(d, weights));
                float lo = min(c.r, min(c.g, c.b));
                float hi = max(c.r, max(c.g, c.b));
                if (lo < 0.0) c = s + (c - s) * (s / (s - lo));
                else if (hi > 1.0) c = s + (c - s) * ((1.0 - s) / (hi - s));
                return c;
            }
            half4 main(float2 p) {
                float4 d = image.eval(p);
                float3 t = mix(d.rgb, mode == 4 ? glowMix(d.rgb) : mixColor.rgb, mixColor.a);
                float3 b = blendColor.rgb;
                float3 overlay = mix(2.0 * b * t, 1.0 - 2.0 * (1.0 - b) * (1.0 - t), step(float3(0.5), t));
                float3 o = mode == 3 ? t / (1.0 - b) : overlay;
                return half4(mix(t, o, blendColor.a), d.a);
            }
        """
    }
}
