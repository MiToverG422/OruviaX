package com.mi.oruviax.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mi.oruviax.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.pow

internal val ClassicCardHeight = 124.dp
internal val ClassicInset = 20.dp
internal val UpdatePillWidth = 88.dp

/** C14 device_ota_card_bg_new is a horizontal shape gradient, without a night override. */
internal fun classicGradient(tone: DawnTone, accent: Color): Brush {
    val base = when (tone) {
        DawnTone.Grey -> Color(0xFF64758A)
        DawnTone.Red -> Color(0xFFD9443F)
        DawnTone.Dynamic -> when (accent) {
            // Both COUI blue presets use the original C14 stops.
            Color(0xFF0080FF), Color(0xFF1A8CFF), Color.Unspecified ->
                return Brush.horizontalGradient(listOf(Color(0xFF0061E9), Color(0xFF1878FF)))
            else -> accent
        }
    }
    // The C14 stops correspond to #006AFF shaded by 22/255 and tinted by 24/255
    // in sRGB. Apply the same amounts to the other hues. Limit pale Monet accents
    // so the permanent white text remains legible, including under the button.
    val level = base.luminance()
    val gain = if (level > .18f) (.18f / level).pow(1f / 2.2f) else 1f
    fun stop(scale: Float, offset: Float) = Color(
        base.red * gain * scale + offset,
        base.green * gain * scale + offset,
        base.blue * gain * scale + offset,
    )
    return Brush.horizontalGradient(listOf(stop(233f / 255, 0f), stop(231f / 255, 24f / 255)))
}

@Composable
internal fun classicLabelStyle() = TextStyle(
    fontFamily = FontFamily.SansSerif, fontSize = with(LocalDensity.current) { 12.dp.toSp() },
    color = Color.White, platformStyle = PlatformTextStyle(includeFontPadding = true),
)

// The pill is a status label inside the same click target as the card.
@Composable
internal fun BoxScope.ClassicUpdatePill(opacity: Float) {
    BasicText(
        stringResource(R.string.home_view_update),
        Modifier.align(Alignment.BottomEnd).padding(end = ClassicInset, bottom = ClassicInset)
            .width(UpdatePillWidth).testTag("homeOtaUpdate")
            .graphicsLayer { alpha = opacity }
            .background(Color(0x4DFFFFFF), RoundedCornerShape(24.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp).basicMarquee(iterations = 2),
        style = classicLabelStyle().copy(textAlign = TextAlign.Center),
        maxLines = 1, softWrap = false,
    )
}

private val PressCurve = CubicBezierEasing(.3f, 0f, .1f, 1f)
private val ReleaseThreshold = 1f - .1f * PressCurve.transform(.4f)

/** C14 PressFeedbackJumpPreference. Finish the first 40% even on a quick tap/cancel. */
@Composable
internal fun Modifier.classicPress(source: InteractionSource): Modifier {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(source) {
        var rebound: Job? = null
        source.interactions.collect { event ->
            when (event) {
                is PressInteraction.Press -> {
                    rebound?.cancel()
                    launch { scale.animateTo(.9f, tween(200, easing = PressCurve)) }
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    rebound = launch {
                        snapshotFlow { scale.value }.first { it <= ReleaseThreshold }
                        scale.animateTo(1f, tween(340, easing = PressCurve))
                    }
                }
            }
        }
    }
    return graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}
