package com.mi.oruviax.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.mi.oruviax.R

// ONextBox FeatureExpansionMotion. Kits with segmented or native expansion supply their own.
@Composable
internal fun ExpandableBody(expanded: Boolean, content: Slot) {
    AnimatedVisibility(
        visible = expanded,
        enter = expandVertically(tween(280, easing = FastOutSlowInEasing), expandFrom = Alignment.Top),
        exit = shrinkVertically(tween(280, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Top),
    ) {
        // Group opacity creates a transparent offscreen target on intermediate
        // frames. Native backdrop filters must keep sampling the enclosing card.
        val opacity = transition.animateFloat({ tween(180) }, label = "Group opacity") {
            if (it == EnterExitState.Visible) 1f else 0f
        }
        Box(Modifier.graphicsLayer {
            compositingStrategy = CompositingStrategy.ModulateAlpha
            alpha = opacity.value
        }) { content() }
    }
}

@Composable
internal fun Glyph(id: Int, color: Color, modifier: Modifier = Modifier, name: String? = null) {
    Image(painterResource(id), name, modifier, colorFilter = ColorFilter.tint(color))
}

@Composable
internal fun RoundedExpandArrow(expanded: Boolean, tint: Color) {
    val angle = animateFloatAsState(if (expanded) 180f else 0f, label = "expandArrow")
    Glyph(R.drawable.ic_expand_more, tint, Modifier.size(24.dp).rotate(angle.value))
}
