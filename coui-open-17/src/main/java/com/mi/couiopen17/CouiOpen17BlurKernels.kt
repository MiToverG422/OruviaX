package com.mi.couiopen17

import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import kotlin.math.floor

internal data class BlurColors(val blendColors: List<BlendColorEntry> = emptyList())
internal data class BlendColorEntry(val color: Color, val mode: BlurBlendMode)

internal enum class BlurBlendMode(val mode: BlendMode) {
    SrcOver(BlendMode.SRC_OVER),
    Overlay(BlendMode.OVERLAY),
    ColorDodge(BlendMode.COLOR_DODGE),
    Luminosity(BlendMode.LUMINOSITY),
}

/**
 * The glass and the header are two different operations. Glass uses the Android
 * View filter recipe. HWUI manages any internal
 * resizing. In particular the input to both colour filters stays at display size.
 */
internal class CouiOpen17BlurKernels {
    val factor: Int get() = 1
    var blur: androidx.compose.ui.graphics.RenderEffect? = null
        private set

    // A translating header only changes the uniforms. Never compile a shader for
    // ordinary buttons or the search capsule.
    private val header by lazy(LazyThreadSafetyMode.NONE) { HeaderGradient() }
    private var lastSize = IntSize.Zero
    private var lastRadius = Float.NaN
    private var lastPalette = BlurColors()
    private var filters = emptyList<BlendModeColorFilter>()
    private var wasProgressive = false

    fun configure(bounds: IntSize, radius: Float, progressive: Boolean, colors: BlurColors) {
        val px = if (radius.isFinite() && radius > 0f) radius else 0f
        if (px == lastRadius && wasProgressive == progressive && lastPalette == colors &&
            (!progressive || lastSize == bounds)
        ) return

        if (lastPalette != colors) {
            filters = colors.blendColors.map { BlendModeColorFilter(it.color.toArgb(), it.mode.mode) }
            lastPalette = colors
        }
        var result: RenderEffect? = when {
            px == 0f -> null
            progressive -> header.create(bounds, AppBarBlurKernel.taps(px))
            else -> RenderEffect.createBlurEffect(px, px, Shader.TileMode.MIRROR)
        }
        // Zero radius still needs both tints. Android has separate overloads for
        // a filter on the original source and one with an explicit input effect.
        for (filter in filters) {
            result = if (result == null) RenderEffect.createColorFilterEffect(filter)
            else RenderEffect.createColorFilterEffect(filter, result)
        }
        blur = result?.asComposeRenderEffect()
        lastRadius = px
        wasProgressive = progressive
        lastSize = bounds
    }
}

internal object AppBarBlurKernel {
    const val RadiusPx = 30f
    private const val Scale = .57735002f

    // The Android radius to sigma conversion is single precision. Rounding
    // after converting back matters at exactly 30 px (31 pixels, 16 pairs).
    private fun sigma(radius: Float) = radius * Scale + .5f

    fun taps(radiusPx: Float): Int {
        if (!radiusPx.isFinite() || radiusPx <= 0f) return 0
        val pixels = ceil((sigma(radiusPx) - .5f) / Scale).toInt()
        return pixels / 2 + pixels % 2
    }

    /** Three standard deviations of real background around each edge of a glass control. */
    fun margin(radius: Float): Int =
        if (radius > 0f && radius.isFinite()) ceil(sigma(radius) * 3f).toInt() else 0

    fun crop(y: Float, height: Int, surfaceHeight: Int): AppBarBlurBounds =
        crop(y, y + height, surfaceHeight)

    fun crop(start: Float, end: Float, limit: Int): AppBarBlurBounds {
        val extent = limit.coerceAtLeast(0)
        val first = floor(start).toInt().coerceIn(0, extent)
        val last = ceil(end).toInt().coerceIn(first, extent)
        return AppBarBlurBounds(first, last - first)
    }
}

/** Calibrated against the visible View area on .301. */
private class HeaderGradient {
    private val program = RuntimeShader(HEADER_PASS)

    fun create(bounds: IntSize, support: Int): RenderEffect? {
        if (bounds.width <= 0 || bounds.height <= 0 || support < 2) return null
        program.setFloatUniform("extent", bounds.width.toFloat(), bounds.height.toFloat())
        program.setFloatUniform("support", support.coerceAtMost(16).toFloat())
        val down = pass(0f, 2f)
        val across = pass(2f, 0f)
        return RenderEffect.createChainEffect(across, down)
    }

    private fun pass(x: Float, y: Float): RenderEffect {
        program.setFloatUniform("stride", x, y)
        return RenderEffect.createRuntimeShaderEffect(program, "backdrop")
    }
}

// In each row n = floor(support * (1 - t^3)), sigma = n/3. Integrating the
// symmetric differences from the centre keeps uniform colours constant even
// with the finite support. The weights form a Gaussian sequence whose successive
// ratios are q, q^3, q^5, ... so only one exponential is needed per pixel.
private const val HEADER_PASS = """
    uniform shader backdrop;
    uniform float2 extent;
    uniform float2 stride;
    uniform float support;

    float4 readPixel(float2 xy) {
        float2 uv = max(float2(0.5), min(xy, extent - 0.5));
        return float4(backdrop.eval(uv));
    }

    half4 main(float2 xy) {
        float4 here = readPixel(xy);
        float t = xy.y / extent.y;
        float n = floor((1.0 - t*t*t) * support);
        if (n < 2.0) return half4(here);

        float q = exp(-4.5 / (n*n));
        float adjacent = q*q;
        float mass = 1.1968268412 * q / n;
        float4 filtered = here;
        for (int k = 1; k <= 16; k++) {
            if (float(k) <= n) {
                float2 offset = stride * float(k);
                float4 residual = (readPixel(xy + offset) - here) + (readPixel(xy - offset) - here);
                filtered += residual * mass;
                q *= adjacent;
                mass *= q;
            }
        }
        // Stable, sub-code-value dither. Keep transparent pixels premultiplied
        // and leave coverage untouched, including at the last blurred row.
        float phase = fract(dot(xy, float2(0.754877666, 0.569840296)));
        float3 rgb = filtered.rgb + (phase - 0.5) * 0.005;
        return half4(clamp(rgb, float3(0.0), float3(filtered.a)), filtered.a);
    }
"""
