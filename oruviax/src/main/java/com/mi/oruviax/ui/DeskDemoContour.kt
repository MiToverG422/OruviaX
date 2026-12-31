package com.mi.oruviax.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import com.mi.couiopen17.CouiOpen17Theme
import com.mi.couiopen17.rememberCouiOpen17IconContour
import kotlin.math.cbrt

// Sample the actual three launcher contours once. Native G2 paths can start at a
// different corner or run backwards, so align all samples at twelve o'clock.
private const val Points = 128
private const val Side = 256f

private fun sample(path: Path): List<Offset> {
    val measure = PathMeasure().apply { setPath(path, true) }
    val points = List(Points) { measure.getPosition(measure.length * it / Points) / Side }
    val start = points.indices.minBy { (points[it] - Offset(.5f, 0f)).getDistanceSquared() }
    val direction = if (points[(start + 1) % Points].x >= points[start].x) 1 else -1
    return List(Points) { points[(start + it * direction + Points) % Points] }
}

// PathMeasure sees only the circular fallback of an Oplus smooth path.
// Reconstruct the weight-3 corner used by the native shader for interpolation.
// Parametrize a quadrant by its direction, then solve x³ + y³ = r³.
private fun smoothStop(radius: Float) = Path().apply {
    moveTo(Side * .5f, 0f)
    repeat(4) { corner ->
        for (i in 0..32) {
            val a = i / 32f
            val b = 1f - a
            val scale = radius / cbrt(a * a * a + b * b * b)
            val x = radius - a * scale
            val y = radius - b * scale
            when (corner) {
                0 -> lineTo(Side - x, y)
                1 -> lineTo(Side - y, Side - x)
                2 -> lineTo(x, Side - y)
                else -> lineTo(y, x)
            }
        }
    }
    close()
}

/** Share the interpolated silhouette between art, glow and the folder. At rest
 * the ordinary desk renderers draw their exact native paths again. */
@Composable
internal fun rememberDemoContour(position: State<Float>, target: Int): ((Size) -> Path)? {
    val contour = rememberCouiOpen17IconContour()
    val native = CouiOpen17Theme.nativeContours
    val stops = remember(contour, native) {
        lazy {
            val size = Size(Side, Side)
            val frame = Rect(Offset.Zero, size)
            val radius = Side * DeskFactoryStyle.radiusDp / DeskFactoryStyle.iconDp
            listOf(
                sample(if (native) smoothStop(radius) else contour(frame, radius)),
                sample(Path().apply { deskSquircle(size) }),
                sample(Path().apply { addOval(frame) }),
            )
        }
    }
    val moving by remember(position, target) { derivedStateOf { position.value != target.toFloat() } }
    if (!moving) return null
    return remember(stops, position) {
        // All full-size samples share one path. The miniature folder icons share a
        // second one. Only regenerate when the draw phase sees a new fraction.
        val masks = mutableMapOf<Size, Path>()
        var last = Float.NaN
        val mask: (Size) -> Path = { size ->
            val fraction = position.value.coerceIn(0f, 2f)
            if (last != fraction) {
                last = fraction
                masks.clear()
            }
            masks.getOrPut(size) {
                val lower = fraction.toInt().coerceAtMost(1)
                val from = stops.value[lower]
                val to = stops.value[lower + 1]
                Path().apply {
                    repeat(Points) { index ->
                        val point = lerp(from[index], to[index], fraction - lower) * size.minDimension
                        if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
                    }
                    close()
                }
            }
        }
        mask
    }
}
