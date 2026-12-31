package com.mi.oruviax.ui

import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mi.couiopen17.LocalCouiOpen17Effects
import kotlin.math.PI

// SelectStateIconRenderer.applySelectedState uses two critically damped springs.
private fun badgeSpring(response: Float, threshold: Float) =
    spring(1f, (2f * PI.toFloat() / response).let { it * it }, threshold)
private val alphaSpring = badgeSpring(.2f, 1f / 255f)
private val sizeSpring = badgeSpring(.3f, .002f)
private val selectionEase = CubicBezierEasing(.33f, 0f, .67f, 1f)

@Composable
internal fun BoxScope.DeskCheck(
    visible: Boolean, selected: Boolean, artwork: (@Composable (Modifier) -> Unit)? = null,
) {
    val alpha = animateFloatAsState(if (visible) 1f else 0f, alphaSpring, label = "Badge alpha")
    val scale = remember { Animatable(if (visible) 1f else 0f) }
    var marked by remember { mutableStateOf(selected) }
    LaunchedEffect(visible, selected) {
        // A tap during entry completes the scale before swapping the glyph. At rest
        // both phases have zero duration. Preserve the glyph during dismissal.
        if (visible && marked != selected && scale.value > 0f && scale.value < 1f) {
            scale.animateTo(1f, tween(33, easing = selectionEase))
            // The second phase holds the checked artwork until deselection ends.
            if (!selected) kotlinx.coroutines.delay(147)
            marked = selected
        } else {
            if (visible) marked = selected
            val end = if (visible) 1f else 0f
            if (scale.value != end) scale.animateTo(end, sizeSpring)
        }
    }
    val showing = visible || alpha.value > 0f
    val effects = LocalCouiOpen17Effects.current
    val glass = showing && !marked && LocalAppearance.current.supportsFeatureBackground && effects.backgroundBlur && artwork != null
    // Record just this icon, excluding its badge. Only empty glass badges need a copy.
    val icon = if (glass) rememberGraphicsLayer() else null
    artwork?.invoke(if (icon == null) Modifier else Modifier.drawWithContent {
        icon.record { this@drawWithContent.drawContent() }
        drawLayer(icon)
    })
    if (!showing) return
    val fill = when {
        marked -> LocalPalette.current.primary
        glass -> Color(0x7affffff)
        else -> Color(0xffd5d5d5)
    }
    val stroke = if (glass && effects.outline) Modifier.border(.6.dp, Color(0x66ffffff), CircleShape) else Modifier
    Box(Modifier.align(Alignment.TopEnd).offset(5.dp, (-5).dp).size(19.dp).graphicsLayer {
        scaleX = scale.value
        scaleY = scaleX
        this.alpha = alpha.value.coerceIn(0f, 1f)
        shape = CircleShape
        clip = true
    }.testTag("deskSelection").then(stroke).background(fill)) {
        if (icon != null) {
            val density = LocalDensity.current
            val filter = remember(density) {
                val radius = with(density) { 3.dp.toPx() }
                val blur = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL)
                val light = RenderEffect.createColorFilterEffect(
                    BlendModeColorFilter(0x1affffff, BlendMode.LUMINOSITY), blur)
                RenderEffect.createColorFilterEffect(
                    BlendModeColorFilter(0x1a646464, BlendMode.COLOR_DODGE), light).asComposeRenderEffect()
            }
            Canvas(Modifier.matchParentSize().graphicsLayer { renderEffect = filter }) {
                val edge = 5.dp.toPx()
                val x = if (layoutDirection == LayoutDirection.Rtl) edge else size.width - edge - icon.size.width
                translate(x, edge) { drawLayer(icon) }
            }
        } else {
            // The fallback assets both have a light mark on a 20-unit viewport.
            val check = remember { Path() }
            val ink = if (marked && LocalAppearance.current.style == UiStyle.MD3E)
                LocalPalette.current.onPrimary else Color(0xfffafafa)
            Canvas(Modifier.matchParentSize()) {
                val u = size.width / 20f
                check.reset()
                check.moveTo(8.57f * u, 12.2f * u)
                check.lineTo(14.52f * u, 6.25f * u)
                check.lineTo(15.44f * u, 7.17f * u)
                check.lineTo(9.03f * u, 13.59f * u)
                check.quadraticTo(8.57f * u, 14.05f * u, 8.1f * u, 13.59f * u)
                check.lineTo(4.89f * u, 10.38f * u)
                check.lineTo(5.82f * u, 9.45f * u)
                check.close()
                drawPath(check, ink)
            }
        }
    }
}
