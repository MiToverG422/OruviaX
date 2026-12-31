package com.mi.couiopen17

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private val checkMotion = CubicBezierEasing(.3f, 0f, .1f, 1f)
private val checkRelease = CubicBezierEasing(.3f, 0f, .633f, 1f)

internal fun nextCheck(state: ToggleableState) = state != ToggleableState.On

/** Partial selection, like COUICheckBox.toggle(), advances to selected. Pass
 * null to let a surrounding preference row own the single accessibility action. */
@Composable
fun CouiOpen17Checkbox(
    state: ToggleableState,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val checked = state == ToggleableState.On
    val partial = state == ToggleableState.Indeterminate
    val selected = state != ToggleableState.Off
    val plate by animateFloatAsState(if (selected) 1f else 0f,
        tween(150, delayMillis = if (selected) 0 else 150, easing = checkMotion), label = "checkboxPlate")
    val check by animateFloatAsState(if (checked) 1f else 0f, tween(300, easing = checkMotion), label = "checkboxTick")
    var last by remember { mutableStateOf(state) }
    val dash = remember { Animatable(if (partial) 1f else 0f) }
    val bounce = remember { Animatable(1f) }
    LaunchedEffect(state) {
        if (state == last) return@LaunchedEffect
        val wasChecked = last == ToggleableState.On
        last = state
        kotlinx.coroutines.coroutineScope {
            launch {
                val crossing = wasChecked || checked
                dash.animateTo(if (partial) 1f else 0f, tween(if (crossing) 200 else 300,
                    delayMillis = if (wasChecked && partial) 100 else 0, easing = checkMotion))
            }
            bounce.animateTo(1.08f, tween(150, easing = checkMotion))
            bounce.animateTo(1f, tween(150, easing = checkRelease))
        }
    }
    val colors = CouiOpen17Theme.colorScheme
    val dark = LocalCouiOpen17Dark.current
    val edge = if (enabled) colors.onSurfaceVariantActions else if (dark) Color(0x26FFFFFF) else Color(0x14000000)
    val primary = if (enabled) colors.primary else colors.disabledPrimary
    val fg = if (enabled) Color.White else if (dark) Color(0x29FFFFFF) else Color(0x8AFFFFFF)
    val action = if (onCheckedChange == null) Modifier else Modifier.size(40.dp).clip(CircleShape).triStateToggleable(
        state = state, enabled = enabled, role = Role.Checkbox,
        onClick = { onCheckedChange(nextCheck(state)) },
    ).padding(8.dp)
    val tick = remember { Path().apply {
        moveTo(7.293f, 11.921f)
        lineTo(10.853f, 15.485f)
        lineTo(17.657f, 8.618f)
    } }
    val measure = remember { PathMeasure().apply { setPath(tick, false) } }
    val segment = remember { Path() }
    Canvas(modifier.then(action).size(24.dp)) {
        val unit = size.minDimension / 24f
        scale(bounce.value, pivot = center) {
            scale(unit, pivot = Offset.Zero) {
                val mark = dash.value
                drawRoundRect(edge, Offset(3.8f, 3.8f), Size(16.4f, 16.4f), CornerRadius(3.2f),
                    alpha = 1f - plate, style = Stroke(if (bounce.isRunning) 1.6f else 1.3f))
                drawRoundRect(primary, Offset(3f, 3f + .666f * mark), Size(18f, 18f),
                    CornerRadius(4f), alpha = plate)
                if (mark > 0f) drawRect(fg, Offset(7f, 11.866f), Size(10f * mark, 1.6f))
                if (check > 0f) {
                    segment.rewind()
                    measure.getSegment(0f, check * measure.length, segment)
                    drawPath(segment, fg, style = Stroke(1.3f, join = StrokeJoin.Round))
                }
            }
        }
    }
}
