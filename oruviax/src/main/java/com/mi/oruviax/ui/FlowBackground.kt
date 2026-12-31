// ONextBox ee2d691, ui/screens/FeatureBackgroundEffect.kt
package com.mi.oruviax.ui

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun FlowBackground(accent: Color, dark: Boolean, animate: Boolean = true) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(lifecycle, animate) {
        if (!animate) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Use the same Compose animation clock as the orbit. Keep the original 30 Hz
            // update budget and sample elapsed time without racing the host's draw pass.
            var previous = withInfiniteAnimationFrameNanos { it }
            while (isActive) {
                delay(24)
                var now = withInfiniteAnimationFrameNanos { it }
                while (now - previous < 32_000_000L) now = withInfiniteAnimationFrameNanos { it }
                time.floatValue += (now - previous) / 1_000_000_000f
                previous = now
            }
        }
    }
    Spacer(Modifier.fillMaxSize().testTag("featureFlowBackground").drawWithCache {
        val w = size.width
        val h = size.height
        val radius = w * .85f
        val alpha = if (dark) .28f else .18f
        // Translate the gradient and circle together. The two shaders stay valid as time advances.
        fun glow(color: Color) = Brush.radialGradient(
            listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)), Offset.Zero, radius
        )
        val primary = glow(accent)
        val violet = glow(Color(0xFF9C78E8))
        onDrawBehind {
            val t = time.floatValue
            repeat(3) { i ->
                val phase = t * .12f + i * 2.1f
                val x = w * (.5f + .36f * sin(phase))
                val y = h * (.42f + .3f * cos(phase * .7f))
                translate(x, y) {
                    drawCircle(if (i == 1) violet else primary, radius, Offset.Zero)
                }
            }
        }
    })
}
