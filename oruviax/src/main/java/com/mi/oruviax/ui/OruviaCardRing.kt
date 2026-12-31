package com.mi.oruviax.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.mi.oruviax.LocalLaunchIconVisible
import com.mi.oruviax.ui.coui.OruviaSignal
import com.mi.oruviax.ui.intro.IntroInk
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs

internal val OruviaCardSurface = Color(0xff272729)
internal val OruviaRingSize = 76.dp

// The original 7 × 7 preview matrix, clockwise from its red light. The pixels stay fixed.
private val ring = arrayOf(
    Offset(2f, -2f), Offset(3f, -1f), Offset(3f, 0f), Offset(3f, 1f),
    Offset(2f, 2f), Offset(1f, 3f), Offset(0f, 3f), Offset(-1f, 3f),
    Offset(-2f, 2f), Offset(-3f, 1f), Offset(-3f, 0f), Offset(-3f, -1f),
    Offset(-2f, -2f), Offset(-1f, -3f), Offset(0f, -3f), Offset(1f, -3f),
)

@Composable
internal fun OruviaCardRing(modifier: Modifier, active: Boolean = true) {
    val phase = remember { mutableFloatStateOf(0f) }
    var visible by remember { mutableStateOf(false) }
    val resumed = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value == Lifecycle.State.RESUMED
    val scale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    val playing = active && visible && resumed && LocalWindowInfo.current.isWindowFocused &&
        !LocalLaunchIconVisible.current && scale > 0f && ValueAnimator.areAnimatorsEnabled()
    LaunchedEffect(playing, scale) {
        if (!playing) return@LaunchedEffect
        var previous = withInfiniteAnimationFrameNanos { it }
        while (isActive) {
            delay(24)
            val now = withInfiniteAnimationFrameNanos { it }
            phase.floatValue = (phase.floatValue + (now - previous) / (3_200_000_000f * scale)) % 1f
            previous = now
        }
    }
    // Only this small layer observes the clock. Scrolling the card off screen stops the loop.
    Canvas(modifier.onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }.graphicsLayer {}) {
        val pitch = size.minDimension / 7f
        val head = phase.floatValue * ring.size
        for (i in ring.indices) {
            val lag = (head - i + ring.size) % ring.size
            val distance = minOf(lag, ring.size - lag)
            val overlap = (1f - distance).coerceAtLeast(0f)
            val red = overlap * overlap * (3f - 2f * overlap)
            val echo = (1f - abs(lag - 1f) / 4f).coerceAtLeast(0f)
            val point = center + ring[i] * pitch
            val radius = pitch * (.36f + .16f * red)
            drawCircle(Color(IntroInk), radius, point, alpha = .86f + .14f * echo)
            if (red > 0f) drawCircle(OruviaSignal, radius, point, alpha = red)
        }
    }
}
