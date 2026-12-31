package com.mi.uifoundation

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Each end of a quarter circle is replaced by a tangent ramp. Its curvature starts
 * at zero on the straight edge and reaches 1/r at the join with the central arc.
 * The physical left edge also serves as the moving edge of a page transition.
 */
data class SmoothCornerShape(
    val radius: Dp,
    val leftOnly: Boolean = false,
    val blendToCircle: Boolean = false,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val box = Rect(Offset.Zero, size)
        val limit = size.minDimension / 2
        val reach = with(density) { radius.toPx() } * Shoulder
        if (limit <= 0f || reach <= 0f || !reach.isFinite()) return Outline.Rectangle(box)
        val rounded = blendToCircle && !leftOnly
        if (rounded && reach >= limit) return Outline.Rounded(RoundRect(box, CornerRadius(limit)))

        val side = minOf(reach, limit)
        // A short card has no room for two full shoulders. Ease out their length
        // and sweep while maintaining the same outer box, all the way to a pill.
        val room = if (rounded) ((limit - side) / (side * (Shoulder - 1))).coerceIn(0f, 1f) else 1f
        val ramp = room * room * (3f - 2f * room)
        val r = side / (1f + (Shoulder - 1f) * ramp)
        val angle = ramp * PI / 8
        val sine = sin(angle).toFloat()
        val cosine = cos(angle).toFloat()
        val tangent = tan(angle / 2).toFloat()
        val intercept = r * (1 - tangent)
        val first = intercept + 1.5f * r * tangent / (1 + cosine)
        val x = r * (1 - sine)
        val y = r * (1 - cosine)
        val arcHandle = r * (4.0 / 3 * tan((PI / 2 - 2 * angle) / 4)).toFloat()
        val ax = x - arcHandle * cosine
        val ay = y + arcHandle * sine

        val path = Path()
        fun turn(corner: Offset, incoming: Offset, outgoing: Offset) {
            fun point(u: Float, v: Float) = corner + incoming * u + outgoing * v
            fun segment(a: Offset, b: Offset, end: Offset) =
                path.cubicTo(a.x, a.y, b.x, b.y, end.x, end.y)
            val start = point(side, 0f)
            path.lineTo(start.x, start.y)
            segment(point(first, 0f), point(intercept, 0f), point(x, y))
            segment(point(ax, ay), point(ay, ax), point(y, x))
            segment(point(0f, intercept), point(0f, first), point(0f, side))
        }

        val right = Offset(1f, 0f)
        val down = Offset(0f, 1f)
        path.moveTo(side, 0f)
        if (leftOnly) {
            path.lineTo(box.right, box.top)
            path.lineTo(box.right, box.bottom)
        } else {
            turn(box.topRight, -right, down)
            turn(box.bottomRight, -down, -right)
        }
        turn(box.bottomLeft, right, -down)
        turn(box.topLeft, down, right)
        path.close()
        return Outline.Generic(path)
    }

    // Match the initial reach of the C17 compatibility card contour.
    private companion object { const val Shoulder = 1.2819f }
}
