package com.mi.oruviax.diagnostics

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mi.oruviax.R
import com.mi.oruviax.ui.UiKit

/** Match the refresh button on device detail pages, including the active theme's loading indicator. */
@Composable
internal fun DiagnosticToolbarRefresh(kit: UiKit, busy: Boolean, modifier: Modifier = Modifier, refresh: () -> Unit) {
    val loading = stringResource(R.string.diagnostics_loading)
    kit.RefreshTool(busy, stringResource(R.string.dev_refresh),
        modifier.semantics { if (busy) stateDescription = loading }) {
        if (!busy) refresh()
    }
}

/** Card actions keep a full touch target without a second circular surface. */
@Composable
internal fun DiagnosticRefresh(kit: UiKit, busy: Boolean, modifier: Modifier = Modifier, refresh: () -> Unit) {
    val label = stringResource(R.string.dev_refresh)
    val loading = stringResource(R.string.diagnostics_loading)
    val interaction = remember { MutableInteractionSource() }
    val down by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (down) .92f else 1f, spring(.84f, 650f), label = "refreshPress")
    val opacity by animateFloatAsState(if (busy || down) .46f else 1f, tween(165), label = "refreshState")
    Box(modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        .semantics { if (busy) stateDescription = loading }
        .clickable(interactionSource = interaction, indication = null, enabled = !busy,
            role = Role.Button, onClick = refresh), contentAlignment = Alignment.Center) {
        BasicText(label, Modifier.padding(horizontal = 6.dp).graphicsLayer {
            alpha = opacity
            scaleX = scale
            scaleY = scale
        }, style = kit.bodyLarge.copy(color = kit.palette.primary, fontWeight = FontWeight.Medium),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
