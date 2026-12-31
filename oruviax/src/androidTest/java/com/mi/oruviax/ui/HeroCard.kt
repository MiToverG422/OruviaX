package com.mi.oruviax.ui

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mi.oruviax.BuildConfig
import com.mi.oruviax.R
import com.mi.oruviax.test.R as TestR
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** ONextBox HomeHeroCard proportions with a live preview of the gallery controls. */
@Composable
internal fun HeroCard(style: UiStyle, state: GalleryState, compact: Boolean = false) {
    val palette = LocalPalette.current
    val tone = palette.primary.let { if (it.luminance() > .35f) lerp(it, Color.Black, .38f) else it }
    val source = remember { MutableInteractionSource() }
    // The Expressive section header already includes its top inset.
    val gap = if (style == UiStyle.MD3E || compact) 0.dp else 10.dp
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = gap)) {
        val normalHeight = maxWidth * (430f / 1128f)
        // On COUI, give the taller rows room above the floating bar by taking
        // space from the decorative orbit. The label keeps its actual font scale.
        val height = if (style == UiStyle.COUI) {
            (normalHeight / LocalDensity.current.fontScale.coerceIn(1f, 1.3f)).coerceAtLeast(112.dp)
        } else normalHeight
        style.kit.HeroSurface(
            modifier = Modifier.fillMaxWidth().height(height).testTag("hero")
                .heroHold(source) { state.dialog = Panel.Details },
            color = tone, source = source,
        ) {
            HeroContent(style, state, splitVersion = style == UiStyle.COUI && maxWidth < 330.dp)
        }
    }
}

@Composable
private fun HeroContent(style: UiStyle, state: GalleryState, splitVersion: Boolean) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
        Orbit(Modifier.fillMaxHeight().fillMaxWidth(.44f).align(Alignment.CenterEnd), state)
        Column(Modifier.fillMaxWidth(.65f).padding(start = 22.dp)) {
            val coui = style == UiStyle.COUI
            val name = if (coui) stringResource(R.string.coui_label) else style.name
            val version = BuildConfig.VERSION_NAME
            val separator = if (splitVersion || BuildConfig.VERSION_CHANNEL == "CI") "\n" else "  ·  "
            OruviaXWordmark(Color.White, if (coui) Modifier.size(136.dp, 38.dp) else Modifier.size(98.dp, 24.dp))
            Spacer(Modifier.height(if (coui) 10.dp else 3.dp))
            style.kit.HeroSubtitle("$name$separator$version", maxLines = 2)
        }
    }
}

@Composable
private fun Orbit(modifier: Modifier, state: GalleryState) {
    var phase by rememberSaveable { mutableFloatStateOf(.45f) }
    if (state.animate && state.speed > 0f) {
        LaunchedEffect(state) {
            var last = withInfiniteAnimationFrameNanos { it }
            while (true) {
                val now = withInfiniteAnimationFrameNanos { it }
                val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
                if (scale == 0f) break
                val seconds = (now - last).coerceAtMost(60_000_000) / 1e9f
                phase = (phase + seconds * state.speed * 1.9f / scale) % (2f * PI.toFloat())
                last = now
            }
        }
    }
    Canvas(modifier) {
        val u = size.minDimension
        val c = center - Offset(6.dp.toPx(), 0f)
        if (state.stars) {
            val marks = listOf(.09f to .24f, .24f to .85f, .8f to .73f, .92f to .18f,
                .57f to .12f, .01f to .63f, .73f to .94f, .9f to .44f)
            marks.forEachIndexed { i, (x, y) ->
                drawCircle(Color.White.copy(alpha = .55f), (1 + i % 3 * .5f).dp.toPx(),
                    Offset(x * size.width, y * size.height))
            }
        }
        drawCircle(Color.White.copy(alpha = .09f), u * .31f, c)
        drawCircle(Color.White.copy(alpha = .16f), u * .16f, c)
        drawCircle(Color.White, u * .078f, c)
        val a = u * .444f
        val b = u * .19f
        for (sign in listOf(-1, 1)) {
            rotate(42f * sign, c) {
                drawOval(Color.White.copy(alpha = .84f), c - Offset(a,b), Size(a * 2,b * 2),
                    style = Stroke(2.dp.toPx()))
                val angle = if (sign == -1) phase else 2.75f - phase
                val p = c + Offset(a * cos(angle), b * sin(angle))
                drawCircle(if (sign == -1) Color(0xffffc278) else Color.White, u * .045f, p)
            }
        }
    }
}

// ONextBox's 800 ms hold for COUI and MD3E.
@Composable
private fun Modifier.heroHold(source: MutableInteractionSource, onLongPress: () -> Unit): Modifier {
    val haptics = LocalHapticFeedback.current
    val currentAction by rememberUpdatedState(onLongPress)
    val label = galleryString(TestR.string.details)
    return semantics(mergeDescendants = true) {
        onLongClick(label) { currentAction(); true }
    }.observeHeroPress(source) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        currentAction()
    }
}
