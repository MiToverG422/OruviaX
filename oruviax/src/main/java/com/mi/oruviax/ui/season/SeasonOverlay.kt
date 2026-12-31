package com.mi.oruviax.ui.season

import android.graphics.Canvas as NativeCanvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import androidx.core.graphics.withSave
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlin.math.abs

@Composable
internal fun SeasonOverlay(
    season: SolarSeason, dark: Boolean, modifier: Modifier = Modifier,
    amount: EffectAmount = EffectAmount.Default,
) {
    if (season == SolarSeason.Winter) return
    val field = remember(season) { SeasonParticles(season) }
    val painter = remember(season, dark) { SeasonPainter(season, dark) }
    val frame = remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    // A popup can take window focus while the underlying activity is still visible.
    LaunchedEffect(field, lifecycle) {
        val motion = coroutineContext[MotionDurationScale]
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { motion?.scaleFactor != 0f }.collectLatest { moving ->
                if (!moving) return@collectLatest
                var previous = withInfiniteAnimationFrameNanos { it }
                while (isActive) {
                    val now = withInfiniteAnimationFrameNanos { it }
                    field.step((now - previous).coerceIn(0L, 66_000_000L) * 1e-9f)
                    previous = now
                    frame.intValue++
                }
            }
        }
    }
    Canvas(modifier.testTag("season${season.name}").graphicsLayer()) {
        frame.intValue // Only invalidate this display list, leaving content and blur sources untouched.
        val left = bars.getLeft(this, layoutDirection).toFloat()
        val right = size.width - bars.getRight(this, layoutDirection)
        val top = bars.getTop(this).toFloat()
        val bottom = size.height - bars.getBottom(this)
        if (right <= left || bottom <= top) return@Canvas
        val unit = density
        field.resize((right - left) / unit, (bottom - top) / unit, amount)
        drawContext.canvas.nativeCanvas.withSave {
            clipRect(left, top, right, bottom)
            translate(left, top)
            scale(unit, unit)
            for (i in 0 until field.count) painter.draw(this, field.particles[i])
        }
    }
}

private class SeasonPainter(season: SolarSeason, dark: Boolean) {
    private val summer = season == SolarSeason.Summer
    private val shape = when (season) {
        SolarSeason.Spring -> Path().apply {
            moveTo(0f, 1f)
            cubicTo(-.81f, .31f, -.98f, -.84f, -.21f, -1f)
            quadTo(-.09f, -.98f, .02f, -.72f)
            quadTo(.12f, -.99f, .24f, -.95f)
            cubicTo(1f, -.63f, .54f, .66f, 0f, 1f)
            close()
        }
        SolarSeason.Autumn -> Path().apply {
            for (sign in intArrayOf(1, -1)) {
                val s = sign.toFloat()
                moveTo(0f, -.98f)
                lineTo(.24f * s, -.54f)
                lineTo(.35f * s, -.62f)
                lineTo(.25f * s, -.13f)
                lineTo(.65f * s, -.46f)
                lineTo(.66f * s, -.25f)
                lineTo(.95f * s, -.3f)
                lineTo(.84f * s, .06f)
                lineTo(.97f * s, .11f)
                lineTo(.47f * s, .52f)
                lineTo(.56f * s, .69f)
                lineTo(.05f * s, .6f)
                lineTo(0f, 1f)
                close()
            }
        }
        else -> Path()
    }
    private val brushes = when (season) {
        SolarSeason.Spring -> arrayOf(
            wash(0xffffd5e3, 0xffee6693), wash(0xffffb5cc, 0xffe25683), wash(0xffffddd2, 0xffff7297))
        SolarSeason.Autumn -> arrayOf(
            wash(0xffffb95d, 0xffd34025), wash(0xffff8c51, 0xffb92f35), wash(0xffffd668, 0xffe27b23))
        else -> arrayOf(glow(0xdfe9ff69), glow(0xdffff069), glow(0xdfaaff9c))
    }
    private val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (summer) {
            if (dark) 0xffffffce.toInt() else 0xff978100.toInt()
        } else if (dark) 0xffffe8c4.toInt() else 0xff9f3b31.toInt()
        strokeWidth = .085f
        strokeCap = Paint.Cap.ROUND
    }

    fun draw(canvas: NativeCanvas, p: SeasonParticles.Particle) = canvas.withSave {
        translate(p.x, p.y)
        val brush = brushes[p.tint]
        val alpha = p.opacity * (87f + p.depth * 90f)
        if (summer) {
            val radius = p.radius * (.72f + .33f * p.pulse)
            scale(radius, radius)
            brush.alpha = (alpha * (.2f + p.pulse)).toInt()
            drawCircle(0f, 0f, 1f, brush)
            accent.alpha = (alpha * (.22f + 1.12f * p.pulse)).toInt()
            drawCircle(0f, 0f, .13f + .035f * p.pulse, accent)
        } else {
            rotate(p.angle)
            scale(p.radius * (.14f + .86f * abs(p.facing)), p.radius)
            brush.alpha = (alpha * (.89f + .11f * p.facing)).toInt()
            drawPath(shape, brush)
            accent.alpha = (alpha * .52f).toInt()
            drawLine(0f, .8f, 0f, -.39f, accent)
        }
    }

    private fun wash(top: Long, base: Long) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(-.6f, -.72f, .4f, .62f, top.toInt(), base.toInt(), Shader.TileMode.CLAMP)
    }

    private fun glow(color: Long) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(0f, 0f, 1f, intArrayOf(color.toInt(), 0x55dcf852, 0x00dcf852),
            floatArrayOf(0f, .36f, 1f), Shader.TileMode.CLAMP)
    }
}
