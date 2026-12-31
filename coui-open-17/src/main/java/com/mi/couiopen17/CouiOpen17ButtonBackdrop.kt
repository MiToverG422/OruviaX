package com.mi.couiopen17

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier

internal val LocalButtonBackdrop = compositionLocalOf<LayerBackdrop?> { null }

/**
 * Record only the background sibling. The scaffold recording also contains the
 * buttons and must never be read back by a button inside its own display list.
 */
@Composable
fun CouiOpen17ButtonBackdrop(
    modifier: Modifier = Modifier,
    background: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val capture = LocalCouiOpen17Effects.current.backgroundBlur &&
        !LocalCouiOpen17Render.current.native
    val surface = CouiOpen17Theme.surface
    val source = if (capture) rememberLayerBackdrop {
        // A disabled or translucent animated background still has an opaque page below it.
        drawRect(surface)
        drawContent()
    } else null
    Box(modifier) {
        val layer = if (source == null) Modifier else Modifier.layerBackdrop(source, drawRecorded = true)
        Box(Modifier.matchParentSize().then(layer)) { background() }
        CompositionLocalProvider(LocalButtonBackdrop provides source, content = content)
    }
}
