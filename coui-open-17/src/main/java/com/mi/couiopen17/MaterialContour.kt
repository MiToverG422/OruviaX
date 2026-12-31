package com.mi.couiopen17

import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** The window compositor's smoothing weight is distinct from the application's edge geometry. */
internal enum class MaterialContour(val weight: Float, val blurPx: Int) {
    Menu(2.5f, 160), ReducedMenu(1.1f, 160), Panel(3f, 200);

    // RoundFrameLayout uses a plain round rect in low-animation mode. OruviaX
    // keeps the optional rim and touch light there. NEW_G2 interprets values
    // below 2 as a transition to a full capsule, not as a smaller corner.
    val edgeWeight: Float get() = if (this == ReducedMenu) 2f else weight

    internal val quarter = quarterFor(weight)

    private fun quarterFor(powerWeight: Float) = List(33) { index ->
        val angle = Math.PI * index / 64
        val x = cos(angle)
        val y = sin(angle)
        val power = powerWeight.toDouble()
        val length = (x.pow(power) + y.pow(power)).pow(1.0 / power)
        Offset((x / length).toFloat(), (y / length).toFloat())
    }

    fun addTo(path: Path, rect: RectF, radius: Float, curveWeight: Float = weight) {
        if (this == ReducedMenu) {
            path.addRoundRect(rect, radius, radius, Path.Direction.CW)
            return
        }
        val left = rect.left + radius
        val right = rect.right - radius
        val top = rect.top + radius
        val bottom = rect.bottom - radius
        // Only a moving mixed-line menu needs an intermediate exponent. Static
        // panels and settled menu items keep using the cached quadrant.
        val curve = if (curveWeight == weight) quarter else quarterFor(curveWeight)
        path.moveTo(right, rect.top)
        for ((x, y) in curve) path.lineTo(right + radius * y, top - radius * x)
        for ((x, y) in curve) path.lineTo(right + radius * x, bottom + radius * y)
        for ((x, y) in curve) path.lineTo(left - radius * y, bottom + radius * x)
        for ((x, y) in curve) path.lineTo(left - radius * x, top - radius * y)
        path.close()
    }
}
