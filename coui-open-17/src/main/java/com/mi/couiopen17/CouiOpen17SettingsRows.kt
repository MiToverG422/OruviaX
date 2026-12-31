// Adapted from ONextBox ee2d691, SettingsComponents and FeatureSettingsSliders.
package com.mi.couiopen17

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

@Composable
fun CouiOpen17SettingsJumpArrow(enabled: Boolean = true) {
    val direction = LocalLayoutDirection.current
    val tint = CouiOpen17Theme.colorScheme.onSurfaceVariantActions.let {
        when {
            enabled -> it
            LocalCouiOpen17Dark.current -> Color(0x26FFFFFF)
            else -> Color(0x14000000)
        }
    }
    Canvas(
        modifier = Modifier
            .size(width = 12.dp, height = 24.dp)
            .graphicsLayer(scaleX = if (direction == LayoutDirection.Rtl) -1f else 1f),
    ) {
        val scaleX = size.width / 12f
        val scaleY = size.height / 24f
        val path = Path().apply {
            moveTo(5f * scaleX, 6f * scaleY)
            lineTo(10.646f * scaleX, 11.646f * scaleY)
            cubicTo(
                10.842f * scaleX,
                11.842f * scaleY,
                10.842f * scaleX,
                12.158f * scaleY,
                10.646f * scaleX,
                12.354f * scaleY,
            )
            lineTo(5f * scaleX, 18f * scaleY)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(
                width = 1.4.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

@Composable
fun CouiOpen17SettingsSliderRow(
    title: String, displayValue: String, enabled: Boolean, resetLabel: String, reset: () -> Unit,
    isDefault: Boolean = false, slider: CouiOpen17Slot,
) = CouiOpen17ResetRow(
    title = title, value = displayValue, enabled = enabled, resetLabel = resetLabel,
    onReset = reset, isDefault = isDefault, content = slider,
)
