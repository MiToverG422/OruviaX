package com.mi.oruviax.ui.coui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.mi.couiopen17.CouiOpen17SliderPainter
import com.mi.couiopen17.LocalCouiOpen17SliderPainter
import com.mi.oruviax.ui.Slot
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun OruviaSliders(content: Slot) {
    CompositionLocalProvider(LocalCouiOpen17SliderPainter provides DotSlider, content = content)
}

/** COUI drives travel, detents, haptics and touch ownership. Only the face changes. */
private object DotSlider : CouiOpen17SliderPainter {
    override fun DrawScope.paint(
        start: Float, end: Float, thumb: Float, sections: Int, growth: Float, enabled: Boolean, dark: Boolean,
    ) {
        val colors = oruviaSurfaces(dark)
        val ink = colors.onSurface
        val strength = if (enabled) 1f else .36f
        val press = growth.coerceIn(-.08f, 1.08f)
        val rail = (10f + 2.5f * press).dp.toPx()
        val grip = minOf((10.5f + 2.9f * press).dp.toPx(), size.minDimension / 2f)
        val y = center.y
        val width = abs(end - start)
        val accent = if (enabled) OruviaSignal else ink
        drawLine(ink, Offset(start, y), Offset(end, y), strokeWidth = rail * 2,
            cap = StrokeCap.Round, alpha = if (dark) .085f else .065f)

        // Align the dot grid to the actual stops. Dense ranges use a fixed visual pitch,
        // avoiding a separate mark for every possible value on a short slider.
        val stops = if (sections > 0 && width / sections >= 16.dp.toPx()) sections else 0
        val groups = stops.coerceAtLeast(1)
        val perGroup = (width / groups / 4.5.dp.toPx()).roundToInt().coerceAtLeast(1)
        val columns = groups * perGroup
        val spacing = (4f + .75f * press).dp.toPx()
        val litRadius = (1.55f + .22f * press).dp.toPx()
        val quietRadius = (1.12f + .18f * press).dp.toPx()
        val markerRadius = 4.25.dp.toPx()
        val markerRing = Stroke(1.45.dp.toPx())
        for (column in 0..columns) {
            val x = start + (end - start) * (column.toFloat() / columns)
            val marker = stops > 0 && column % perGroup == 0
            if (abs(x - thumb) < grip + (if (marker) markerRadius else litRadius)) continue
            val lit = if (start < end) x < thumb else x > thumb
            val tint = if (lit) accent else ink
            if (marker) {
                val alpha = strength * if (lit) 1f else .55f
                drawCircle(tint, markerRadius, Offset(x, y), alpha, style = markerRing)
                drawCircle(tint, 1.45.dp.toPx(), Offset(x, y), alpha)
            } else {
                val local = column % perGroup
                if (stops > 0 && (local == 1 || local == perGroup - 1)) continue
                val alpha = strength * if (lit) 1f else .28f
                val radius = if (lit) litRadius else quietRadius
                for (row in -1..1) drawCircle(tint, radius, Offset(x, y + row * spacing), alpha)
            }
        }

        drawCircle(accent, grip, Offset(thumb, y), strength)
        val pitch = grip * .37f
        val gripInk = if (enabled) oruviaSurfaces(false).card else colors.card
        for (row in -1..1) for (side in 0..1) {
            drawCircle(gripInk, grip * .122f,
                Offset(thumb + (side - .5f) * pitch, y + row * pitch), strength)
        }
    }
}
