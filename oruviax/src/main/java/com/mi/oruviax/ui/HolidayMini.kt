package com.mi.oruviax.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke

/** A 24-unit illustration. Parse paths and build brushes once per holiday and theme. */
internal fun mini(build: MiniDrawing.() -> Unit): Ornament = MiniDrawing().apply(build).drawing()

internal class MiniDrawing {
    private val layers = mutableListOf<Ornament>()

    fun drawing(): Ornament = {
        for (i in layers.indices) layers[i].invoke(this)
    }

    private fun fill(color: Long, shade: Long?, top: Float, bottom: Float): Brush =
        if (shade == null) SolidColor(Color(color))
        else Brush.verticalGradient(listOf(Color(color), Color(shade)), top, bottom)

    fun shape(data: String, color: Long, shade: Long? = null) {
        val path = contour(data)
        val bounds = path.getBounds()
        val brush = fill(color, shade, bounds.top, bounds.bottom)
        layers += { drawPath(path, brush) }
    }

    fun line(data: String, color: Long, width: Number) {
        val path = contour(data)
        val ink = Color(color)
        val stroke = Stroke(width.toFloat(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        layers += { drawPath(path, ink, style = stroke) }
    }

    fun box(x: Number, y: Number, w: Number, h: Number, radius: Number, color: Long, shade: Long? = null) {
        val origin = Offset(x.toFloat(), y.toFloat())
        val size = Size(w.toFloat(), h.toFloat())
        val corner = CornerRadius(radius.toFloat())
        val brush = fill(color, shade, origin.y, origin.y + size.height)
        layers += { drawRoundRect(brush, origin, size, corner) }
    }

    fun oval(x: Number, y: Number, w: Number, h: Number, color: Long, shade: Long? = null) {
        val origin = Offset(x.toFloat(), y.toFloat())
        val size = Size(w.toFloat(), h.toFloat())
        val brush = fill(color, shade, origin.y, origin.y + size.height)
        layers += { drawOval(brush, origin, size) }
    }
}
