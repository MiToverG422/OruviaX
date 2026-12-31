package com.mi.couiopen17

import android.graphics.RuntimeShader
import android.graphics.RenderEffect as AndroidEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntSize
import kotlin.math.sqrt

// OplusBlurRendererImp uses 4 down passes (including full resolution) and
// 3 up passes. Offsets are in texels of the *preceding* level. The per-axis
// second moments of the two kernels are .5 and 1.5, respectively.
internal fun shortcutBlurSigma(radius: Float) =
    radius * sqrt(.5f * (1 + 1 + 4 + 16) + 1.5f * (64 + 16 + 4))

private val levels = intArrayOf(0, 1, 2, 3, 2, 1, 0)

private fun kernel(radius: Float, up: Boolean, opaque: Boolean): RenderEffect {
    val taps = if (up) """
        sum += image.eval(p + dx * 2.0) + image.eval(p - dx * 2.0);
        sum += image.eval(p + dy * 2.0) + image.eval(p - dy * 2.0);
    """ else "sum += image.eval(p) * 4.0;"
    val shader = RuntimeShader("""
        uniform shader image;
        uniform float stepPx;
        half4 main(float2 p) {
            float2 dx = float2(stepPx, 0.0);
            float2 dy = dx.yx;
            half4 sum = image.eval(p - dx - dy) + image.eval(p + dx + dy)
                      + image.eval(p - dx + dy) + image.eval(p + dx - dy);
            $taps
            ${if (opaque) "return half4(sum.rgb / max(sum.a, 0.001), 1.0);" else "return sum * 0.125;"}
        }
    """.trimIndent())
    shader.setFloatUniform("stepPx", radius)
    return AndroidEffect.createRuntimeShaderEffect(shader, "image").asComposeRenderEffect()
}

// These effects have immutable uniforms and never refer to a window, layer
// or bitmap. Compile just once, shared by toolbar, grid and navigation bar.
private fun shortcutKernels(radius: Float, opaque: Boolean) = try {
    val first = kernel(radius, false, opaque)
    val down = kernel(radius * .5f, false, opaque)
    val up = kernel(radius * 2f, true, opaque)
    listOf(first, down, down, down, up, up, up)
} catch (_: IllegalArgumentException) {
    null
}

private val wallpaperKernels by lazy { shortcutKernels(.7f, true) }
private val dragKernels by lazy { shortcutKernels(4f, false) }

/** While a shortcut is held, the entire bar belongs to the defocused page. */
val LocalCouiOpen17ChromeFocus = compositionLocalOf<(() -> Float)?> { null }

@Composable
internal fun Modifier.chromeFocus(source: LayerBackdrop?, progress: (() -> Float)?): Modifier {
    if (progress == null || !LocalCouiOpen17Effects.current.backgroundBlur) return this
    val filter = couiOpen17ShortcutBlur(true, expandBounds = true, opaque = source != null, progress = progress)
    if (source == null) return filter
    // Give native glass the same pixels it normally samples from the window.
    // A transparent recording loses the tint and leaks sharp content through the softened rim.
    val anchor = remember { mutableStateOf<LayoutCoordinates?>(null) }
    return filter.onGloballyPositioned { anchor.value = it }.drawWithContent {
        val origin = source.originOf(anchor.value)
        if (origin != null) clipRect {
            translate(-origin.x, -origin.y) { drawLayer(source.layer) }
        }
        drawContent()
    }
}

/** Capture only the content behind the lifted icon. Cross-fade the filtered
 * recording, never recompose content or take a bitmap on an animation frame. */
@Composable
fun Modifier.couiOpen17ShortcutBlur(
    mounted: Boolean,
    wallpaper: Boolean = false,
    expandBounds: Boolean = false,
    opaque: Boolean = wallpaper,
    progress: () -> Float,
): Modifier {
    if (!mounted || !LocalCouiOpen17Effects.current.backgroundBlur) return this
    val radius = if (wallpaper) .7f else 4f
    val filters = if (wallpaper) wallpaperKernels else dragKernels
    val table = rememberCouiOpen17FocusBlur()
    return drawWithCache {
        val width = size.width.toInt()
        val height = size.height.toInt()
        if (width < 16 || height < 16) return@drawWithCache onDrawWithContent { drawContent() }
        val original = obtainGraphicsLayer()
        val sharp = obtainGraphicsLayer()
        val count = if (filters != null) levels.size else 1
        val layers = List(count) { i ->
            obtainGraphicsLayer().apply { renderEffect = filters?.get(i) ?: table(radius / 4f) }
        }
        // Allow the blur to spread beyond the header and navigation bounds.
        // Keep layout and the sharp pass in the original coordinates.
        val inset = if (expandBounds) (3f * shortcutBlurSigma(radius)).toInt() else 0
        val dimensions = List(count) { i ->
            IntSize((width + inset * 2) shr levels[i], (height + inset * 2) shr levels[i])
        }
        // These display lists only reference other live layers. The size and
        // transforms change with this cache, while original's pixels change on every draw.
        var passesRecorded = false
        var sharpRecorded = false
        onDrawWithContent {
            val exposure = progress().coerceIn(0f, 1f)
            if (exposure <= 0f || !drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                drawContent()
                return@onDrawWithContent
            }
            original.record { this@onDrawWithContent.drawContent() }
            if (exposure < 1f) {
                if (!sharpRecorded) {
                    sharp.record { drawLayer(original) }
                    sharpRecorded = true
                }
                // A fully backed pass already covers the window. Fading it as well would
                // expose the raw page between passes at intermediate progress.
                sharp.alpha = if (opaque) 1f else 1f - exposure
                drawLayer(sharp)
            }
            if (!passesRecorded) {
                for (index in layers.indices) {
                    val source = if (index == 0) original else layers[index - 1]
                    val target = dimensions[index]
                    layers[index].record(target) {
                        if (index == 0) {
                            translate(inset.toFloat(), inset.toFloat()) { drawLayer(source) }
                        } else scale(size.width / source.size.width, size.height / source.size.height, Offset.Zero) {
                            drawLayer(source)
                        }
                    }
                }
                passesRecorded = true
            }
            layers.last().alpha = exposure
            translate(-inset.toFloat(), -inset.toFloat()) { drawLayer(layers.last()) }
        }
    }
}
