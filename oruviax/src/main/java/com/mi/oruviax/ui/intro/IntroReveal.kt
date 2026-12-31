package com.mi.oruviax.ui.intro

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import com.mi.oruviax.ui.Slot

internal val IntroEasing = CubicBezierEasing(.3f, 0f, .1f, 1f)

/** Keep the header under the user's fingertip while the optional rows unfold below it. */
@Composable
internal fun IntroReveal(visible: Boolean, content: Slot) {
    AnimatedVisibility(
        visible,
        enter = expandVertically(tween(330, easing = IntroEasing), expandFrom = Alignment.Top) +
            fadeIn(tween(205, delayMillis = 50)),
        exit = shrinkVertically(tween(260, easing = IntroEasing), shrinkTowards = Alignment.Top) +
            fadeOut(tween(140)),
    ) { content() }
}
