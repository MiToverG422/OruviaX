// Adapted from MiToverG422/ONextBox (ee2d691), ui/common/ColorOs17CardShape.kt
package com.mi.couiopen17

import android.graphics.Path
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection

/** G2 icon and folder contours use weight 3, independent of preference cards.
 * Each consumer keeps its last immutable path for press and glow redraws. */
@Composable
fun rememberCouiOpen17IconContour(): (Rect, Float) -> androidx.compose.ui.graphics.Path {
    val native = LocalCouiOpen17Render.current.native
    return remember(native) {
        var oldBounds = Rect.Zero
        var oldRadius = -1f
        var result = Path().asComposePath()
        val contour: (Rect, Float) -> androidx.compose.ui.graphics.Path = { bounds, requested ->
            val radius = requested.coerceIn(0f, bounds.size.minDimension / 2f)
            if (bounds != oldBounds || radius != oldRadius) {
                result = couiOpen17IconPath(bounds, radius, native).asComposePath()
                oldBounds = bounds
                oldRadius = radius
            }
            result
        }
        contour
    }
}

/** A fresh path for rendering cached icon bitmaps off the UI thread. */
fun couiOpen17IconPath(bounds: Rect, radius: Float, native: Boolean): Path {
    val frame = RectF(bounds.left, bounds.top, bounds.right, bounds.bottom)
    val path = Path()
    if (native && addNativeCardPath(path, frame, FloatArray(8) { radius }, 3f)) return path
    return builtinContour(bounds.width, bounds.height, radius).apply { offset(bounds.left, bounds.top) }
}

internal data class CouiOpen17CardShape(
    private val topRadius: Dp,
    private val bottomRadius: Dp,
    private val preferenceGroup: Boolean,
    private val session: CouiOpen17RenderSession?,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val top = with(density) { topRadius.toPx() }.coerceAtLeast(0f)
        val bottom = with(density) { bottomRadius.toPx() }.coerceAtLeast(0f)
        if (size.width <= 0f || size.height <= 0f || (top == 0f && bottom == 0f)) {
            return Outline.Rectangle(Rect(0f, 0f, size.width, size.height))
        }

        if (session?.native == true) {
            val path = Path()
            val bounds = RectF(0f, 0f, size.width, size.height)
            val radii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
            val weight = if (preferenceGroup) 2.5f else 3f
            if (addNativeCardPath(path, bounds, radii, weight)) return Outline.Generic(path.asComposePath())
            session.fail(RenderCapability.PATH, "card contour unavailable")
        }

        return Outline.Generic(builtinContour(size.width, size.height, top, bottom).asComposePath())
    }
}

private fun builtinContour(w: Float, h: Float, top: Float, bottom: Float = top): Path = Path().apply {
    moveTo(w / 2, 0f)
    cardCorner(w, 0f, -1, 0, 0, 1, w, h, top)
    cardCorner(w, h, 0, -1, -1, 0, h, w, bottom)
    cardCorner(0f, h, 1, 0, 0, -1, w, h, bottom)
    cardCorner(0f, 0f, 0, 1, 1, 0, h, w, top)
    close()
}

// COUI's compatibility contour, expressed in the incoming and outgoing axes of each corner.
private fun Path.cardCorner(
    x: Float, y: Float, ux: Int, uy: Int, vx: Int, vy: Int,
    incoming: Float, outgoing: Float, radius: Float,
) {
    if (radius == 0f) {
        lineTo(x, y)
        return
    }
    val ratio = radius / (minOf(incoming, outgoing) / 2)
    val unit = radius / 100
    val extent = unit * 128.19f * (1 - 0.13877845f * ((ratio - .5f) / .4f).coerceIn(0f, 1f))
    val handle = 83.62f * (1 + .042454004f * ((ratio - .6f) / .3f).coerceIn(0f, 1f))
    fun px(u: Float, v: Float) = x + ux * (unit * u) + vx * (unit * v)
    fun py(u: Float, v: Float) = y + uy * (unit * u) + vy * (unit * v)
    val start = minOf(incoming / 2, extent)
    val end = minOf(outgoing / 2, extent)
    lineTo(x + ux * start, y + uy * start)
    cubicTo(px(handle, 0f), py(handle, 0f), px(67.45f, 4.64f), py(67.45f, 4.64f),
        px(51.16f, 13.36f), py(51.16f, 13.36f))
    cubicTo(px(34.86f, 22.07f), py(34.86f, 22.07f), px(22.07f, 34.86f), py(22.07f, 34.86f),
        px(13.36f, 51.16f), py(13.36f, 51.16f))
    cubicTo(px(4.64f, 67.45f), py(4.64f, 67.45f), px(0f, handle), py(0f, handle),
        x + vx * end, y + vy * end)
}
