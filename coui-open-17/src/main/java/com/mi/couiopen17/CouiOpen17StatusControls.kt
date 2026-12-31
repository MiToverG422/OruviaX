package com.mi.couiopen17

import android.os.SystemClock
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

// COUILoadingView uses uptime on draw. Its 480 ms animator schedules repaints,
// but does not determine the angle. Simultaneous instances share the same phase.
internal fun loadingPhase(uptime: Long) = (uptime % 1000L) * .36f
internal fun loadingSweep(angle: Float) = (2f - abs(180f - angle) / 180f) * 60f

@Composable
fun CouiOpen17LoadingIndicator(modifier: Modifier = Modifier, large: Boolean = false) {
    val colors = CouiOpen17Theme.colorScheme
    var phase by remember { mutableFloatStateOf(loadingPhase(SystemClock.uptimeMillis())) }
    LaunchedEffect(Unit) {
        while (true) withFrameNanos { phase = loadingPhase(SystemClock.uptimeMillis()) }
    }
    Canvas(modifier.size(if (large) 26.dp else 18.dp).progressSemantics()) {
        val stroke = (if (large) 3.33.dp else 2.67.dp).roundToPx().toFloat()
        val radius = ((size.minDimension - stroke) / 2).coerceAtLeast(0f)
        val angle = phase
        drawCircle(colors.secondary, radius, style = Stroke(stroke))
        drawArc(colors.primary, angle - 120f, loadingSweep(angle), false,
            center - Offset(radius, radius), Size(radius * 2, radius * 2), style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

@Composable
fun CouiOpen17RefreshButton(
    refreshing: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = CouiOpen17Theme.onSurface
    CouiOpen17TopBarButton(
        onClick = onClick, enabled = !refreshing,
        modifier = modifier.semantics { contentDescription = label },
    ) {
        Crossfade(refreshing, modifier = Modifier.size(24.dp), animationSpec = tween(180), label = "refreshAction") { busy ->
            if (LocalFlatControls.current) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (busy) FlatRefreshIndicator() else FlatToolIcon(FlatToolSymbol.Refresh, null)
            } else if (busy) CouiOpen17LoadingIndicator(Modifier.size(24.dp))
            else Icon(CouiOpen17Icons.Refresh, null, Modifier.size(24.dp), tint)
        }
    }
}

data class CouiOpen17Recommendation(val label: String, val onClick: () -> Unit)

/** The header and footer belong to the same card, including during label wrapping. */
@Composable
fun CouiOpen17RecommendedLinks(
    title: String,
    items: List<CouiOpen17Recommendation>,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val neutral = if (LocalCouiOpen17Dark.current) Color.White else Color.Black
    val background = neutral.copy(alpha = (if (LocalCouiOpen17Dark.current) 26 else 10) / 255f)
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp)
        .clip(CouiOpen17Theme.cardShape(24.dp, preferenceGroup = true)).background(background).padding(top = 16.dp)) {
        // The item's 32 dp inset includes the 16 dp outer gutter.
        Box(Modifier.padding(horizontal = 16.dp).heightIn(min = 20.dp), contentAlignment = Alignment.CenterStart) {
            Text(title, color = neutral.copy(alpha = 138 / 255f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(8.dp))
        items.forEachIndexed { index, item ->
            val source = remember { MutableInteractionSource() }
            Text(item.label, Modifier.fillMaxWidth()
                .preferenceFeedback(source, controlHeld = false)
                .clickable(interactionSource = source, indication = null, onClick = item.onClick)
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .padding(bottom = if (index == items.lastIndex) 8.dp else 0.dp),
                color = neutral.copy(alpha = 230 / 255f), fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}
