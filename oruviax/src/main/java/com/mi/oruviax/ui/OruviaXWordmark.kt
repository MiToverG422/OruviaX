package com.mi.oruviax.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.mi.oruviax.LocalLaunchIconVisible
import com.mi.oruviax.R
import kotlinx.coroutines.delay
import kotlin.math.roundToLong

/** Each path in the wordmark corresponds to one column of letterAlpha, in O, r, u, v, i, a, X order. */
@Composable
internal fun OruviaXWordmark(
    color: Color,
    modifier: Modifier = Modifier,
    frame: () -> Int = { -1 },
) {
    val logo = ImageVector.vectorResource(R.drawable.oruviax_classic_wordmark)
    val glyphs = remember(logo) {
        Array(logo.root.size) { index ->
            val glyph = logo.root[index] as VectorPath
            glyph.pathData.toPath().apply { fillType = glyph.pathFillType }
        }
    }
    val accent = colorResource(R.color.oruviax_wordmark_x).copy(alpha = color.alpha)
    val name = AnnotatedString(stringResource(R.string.app_name))
    Canvas(modifier.semantics { text = name }) {
        // Keep the design aspect ratio even in constrained windows and during card morphs.
        val factor = minOf(size.width / logo.viewportWidth, size.height / logo.viewportHeight)
        val opacity = letterAlpha.getOrNull(frame())
        withTransform({
            translate((size.width - logo.viewportWidth * factor) / 2f,
                (size.height - logo.viewportHeight * factor) / 2f)
            scale(factor, factor, Offset.Zero)
        }) {
            for (i in glyphs.indices) {
                val ink = if (i == glyphs.lastIndex) accent else color
                drawPath(glyphs[i], ink, alpha = if (opacity == null) 1f else opacity[i] / 255f)
            }
        }
    }
}

/** The clock runs only on the resumed page. Only the Canvas observes its discrete frame index. */
@Composable
internal fun rememberClassicLogoFrame(active: Boolean, available: Boolean): () -> Int {
    if (!active) return { -1 }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val resumed = lifecycle.currentStateAsState().value == Lifecycle.State.RESUMED
    // C14 samples availability on entry and on resume. An offer arriving while
    // already on screen only reveals the button until the next entry.
    val playOnEntry = remember(lifecycle, resumed) { resumed && available }
    if (!playOnEntry || !available || LocalLaunchIconVisible.current) return { -1 }
    val frame = remember { mutableIntStateOf(-1) }
    LaunchedEffect(frame) {
        repeat(3) { round ->
            val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
            if (scale == 0f) {
                frame.intValue = -1
                return@LaunchedEffect
            }
            if (round > 0) delay((2500L * scale).roundToLong())
            frame.intValue = 0
            // Frame zero is immediate. Reach frame 34 after 34 intervals of 33 ms.
            animate(0f, letterAlpha.lastIndex.toFloat(), animationSpec = tween(
                durationMillis = letterAlpha.lastIndex * 33, easing = LinearEasing,
            )) { value, _ -> frame.intValue = value.toInt() }
        }
    }
    return remember(frame) { { frame.intValue } }
}

// Original per-letter samples from design/ota-14-wordmark/letter-alpha.json.
private val letterAlpha = arrayOf(
    intArrayOf(255, 255, 255, 255, 255, 255, 255),
    intArrayOf(248, 255, 255, 255, 255, 255, 255),
    intArrayOf(216, 255, 255, 255, 255, 255, 255),
    intArrayOf(174, 252, 255, 255, 255, 255, 255),
    intArrayOf(147, 242, 255, 255, 255, 255, 255),
    intArrayOf(131, 227, 254, 255, 255, 255, 255),
    intArrayOf(120, 208, 246, 255, 255, 255, 255),
    intArrayOf(112, 188, 233, 254, 255, 255, 255),
    intArrayOf(107, 168, 217, 247, 255, 255, 255),
    intArrayOf(104, 148, 198, 235, 255, 255, 255),
    intArrayOf(103, 130, 177, 218, 249, 255, 255),
    intArrayOf(102, 116, 157, 199, 238, 255, 255),
    intArrayOf(109, 106, 138, 178, 221, 251, 255),
    intArrayOf(142, 102, 122, 158, 202, 241, 255),
    intArrayOf(185, 106, 110, 139, 181, 226, 252),
    intArrayOf(211, 115, 103, 122, 160, 208, 243),
    intArrayOf(227, 130, 103, 110, 140, 188, 228),
    intArrayOf(238, 148, 110, 103, 123, 168, 210),
    intArrayOf(245, 168, 123, 103, 110, 148, 190),
    intArrayOf(250, 188, 140, 110, 103, 130, 169),
    intArrayOf(253, 208, 160, 123, 103, 115, 149),
    intArrayOf(255, 226, 181, 139, 110, 106, 131),
    intArrayOf(255, 241, 202, 159, 122, 102, 116),
    intArrayOf(255, 251, 221, 180, 138, 106, 106),
    intArrayOf(255, 255, 238, 201, 157, 116, 102),
    intArrayOf(255, 255, 249, 220, 177, 131, 106),
    intArrayOf(255, 255, 255, 236, 198, 149, 115),
    intArrayOf(255, 255, 255, 248, 217, 170, 130),
    intArrayOf(255, 255, 255, 254, 233, 191, 148),
    intArrayOf(255, 255, 255, 255, 246, 211, 168),
    intArrayOf(255, 255, 255, 255, 254, 229, 189),
    intArrayOf(255, 255, 255, 255, 255, 243, 209),
    intArrayOf(255, 255, 255, 255, 255, 252, 227),
    intArrayOf(255, 255, 255, 255, 255, 255, 242),
    intArrayOf(255, 255, 255, 255, 255, 255, 251),
)
