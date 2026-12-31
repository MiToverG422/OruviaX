package com.mi.uifoundation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned

/** Only the user's elastic pull, separate from press, reveal and page transforms. */
interface SnowSurfaceMotion {
    val active: Boolean
    val velocityX: Float // px/s
    val velocityY: Float // px/s
    val stretchRateX: Float // scale change per second about the centre
    val stretchRateY: Float
}

/** Identity and optional live spring readings of one material, stable across layout passes. */
class SnowSurface internal constructor(val capsule: Boolean, val motion: SnowSurfaceMotion?)

val LocalSnowSurface = staticCompositionLocalOf<((SnowSurface, LayoutCoordinates?) -> Unit)?> { null }

/** Attach after the outer insets and reveal layout, directly on the visible material. */
@Composable
fun Modifier.snowSurface(
    capsule: Boolean, active: Boolean = true, motion: SnowSurfaceMotion? = null,
): Modifier {
    val report = LocalSnowSurface.current ?: return this
    if (!active || LocalPreviewTextPlaceholders.current) return this
    val surface = remember(report, capsule, motion) { SnowSurface(capsule, motion) }
    DisposableEffect(surface) { onDispose { report(surface, null) } }
    return onGloballyPositioned { report(surface, it) }
}
