package com.mi.oruviax.ui.intro

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mi.couiopen17.CouiOpen17Theme
import com.mi.oruviax.ui.Appearance
import com.mi.oruviax.ui.LocalAppearance
import com.mi.oruviax.ui.LocalPalette
import com.mi.oruviax.ui.UiStyle
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.roundToInt

private data class IntroSkin(val appearance: Appearance, val dark: Boolean) {
    val key get() = appearance.style to dark
}

/** Keep the previous, opaque page under the incoming page so light themes never flash through black.
 * Changes within a skin (switches, swatches, gestures) are handled in place by the controls. */
@Composable
internal fun IntroTheme(
    appearance: Appearance,
    progress: () -> Float,
    buttonColors: (Int, Int) -> Unit,
    content: @Composable (Appearance, Boolean) -> Unit,
) {
    val target = IntroSkin(appearance, appearance.previewDark())
    AnimatedContent(
        target, Modifier.fillMaxSize(),
        contentKey = { it.key },
        transitionSpec = {
            (fadeIn(tween(340, easing = IntroEasing)) togetherWith
                ExitTransition.KeepUntilTransitionsFinished).using(null)
        },
        label = "setupSkin",
    ) { skin ->
        val current = skin.key == target.key
        val a = skin.appearance
        val kit = a.style.kit
        CompositionLocalProvider(LocalAppearance provides a) {
            kit.Theme(skin.dark, a.accent) {
                val surface = if (a.style.isCoui) CouiOpen17Theme.surface else MaterialTheme.colorScheme.surfaceContainer
                val palette = kit.palette
                if (current) {
                    val fill = remember(a.style, palette.primary) {
                        if (a.style == UiStyle.MD3E) whiteLabelFill(palette.primary) else palette.primary
                    }
                    val ink = if (a.style == UiStyle.COUI) palette.onPrimary else Color.White
                    SideEffect { buttonColors(fill.toArgb(), ink.toArgb()) }
                }
                CompositionLocalProvider(LocalPalette provides palette) {
                    Box(Modifier.fillMaxSize()
                        .then(if (current) Modifier else Modifier.clearAndSetSemantics {})
                        .drawBehind { drawRect(surface, alpha = IntroTiming.ease(.12f, .53f, progress())) }) {
                        content(a, current)
                    }
                }
            }
        }
    }
}

// A dark Material scheme often supplies a pastel primary with dark onPrimary text.
// Keep the white wizard label legible without replacing the selected hue.
private fun whiteLabelFill(primary: Color): Color {
    if (primary.luminance() <= .18f) return primary
    var low = 0f
    var high = 1f
    repeat(8) {
        val mix = (low + high) / 2f
        if (lerp(primary, Color.Black, mix).luminance() > .18f) low = mix else high = mix
    }
    return lerp(primary, Color.Black, high)
}

@Composable
internal fun IntroProgress(progress: () -> Float, modifier: Modifier) {
    val count = IntroStep.Permissions.ordinal
    val palette = LocalPalette.current
    val dotted = LocalAppearance.current.style == UiStyle.ORUVIA
    val position = rememberUpdatedState(progress)
    // The 350 ms page easing reaches its final fraction too quickly for a visible join.
    // Give the dots their own clock once the page lands. On Back the gesture takes over.
    val join = if (dotted) remember { Animatable(if (progress() >= count) 1f else 0f) } else null
    if (join != null) LaunchedEffect(join) {
        snapshotFlow {
            val p = position.value()
            when {
                p >= count -> 1
                p <= count - 1 -> -1
                else -> 0
            }
        }.collectLatest { edge ->
            if (edge > 0) join.animateTo(1f, tween(620, easing = LinearEasing))
            if (edge < 0) join.snapTo(0f)
        }
    }
    Canvas(modifier.testTag("introProgress").semantics {
        progressBarRangeInfo = ProgressBarRangeInfo((progress() / count).coerceIn(0f, 1f), 0f..1f)
    }) {
        val p = progress().coerceIn(0f, count.toFloat())
        val reveal = IntroTiming.ease(.35f, .93f, p)
        if (reveal <= 0f) return@Canvas
        val rtl = layoutDirection == LayoutDirection.Rtl
        val ink = palette.foreground
        val head = size.width * (p / count)
        val half = 1.dp.toPx()
        if (join == null) {
            val top = center.y - half
            drawRect(ink, Offset(0f, top), Size(size.width, 2f * half), alpha = .18f * reveal)
            drawRoundRect(ink, Offset(if (rtl) size.width - head else 0f, top),
                Size(head, 2f * half), CornerRadius(half), alpha = reveal)
            return@Canvas
        }
        val phase = minOf(join.value, (p - count + 1f).coerceIn(0f, 1f))
        if (phase >= 1f) {
            drawLine(ink, Offset(0f, center.y), Offset(size.width, center.y), 2f * half)
            return@Canvas
        }
        val group = size.width / count
        val dots = (group / 5.dp.toPx()).roundToInt().coerceIn(3, 14)
        val pitch = group / (dots + 1)
        val radius = minOf(1.45.dp.toPx(), pitch * .36f)
        fun point(x: Float) = Offset(if (rtl) size.width - x else x, center.y)
        for (i in 0 until count) for (j in 0 until dots) {
            val x = group * i + pitch * (j + 1)
            val lit = ((head - x) / pitch + .5f).coerceIn(0f, 1f)
            val tip = (1f - abs(head - x - pitch) / (pitch * 1.6f)).coerceIn(0f, 1f) *
                (1f - IntroTiming.ease(0f, .34f, phase))
            // Stretch each pixel into a capsule, meeting the adjacent one at its midpoint.
            val start = .58f * x / size.width
            val t = IntroTiming.ease(start, start + .42f, phase)
            val r = radius * (.75f + lit * .25f) * (1f - t) + half * t
            val alpha = reveal * (.19f + .81f * lit)
            if (t == 0f) drawCircle(ink, r, point(x), alpha) else {
                val left = pitch * if (j == 0) 1f else .5f
                val right = pitch * if (j == dots - 1) 1f else .5f
                drawLine(ink, point(x - left * t), point(x + right * t), 2f * r, StrokeCap.Round, alpha = alpha)
            }
            if (tip > 0f) drawCircle(palette.primary, radius * (1f + .68f * tip), point(x), tip * reveal)
        }
    }
}
