// Adapted from MiToverG422/ONextBox (ee2d691), ui/layout/Blur.kt
package com.mi.couiopen17

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
internal fun rememberChromeBackdrop(
    backgroundLayer: androidx.compose.ui.graphics.layer.GraphicsLayer? = null,
    captureNative: Boolean = false,
): LayerBackdrop? {
    // Native glass normally samples the window directly. A defocused bar instead
    // needs the page in its recording, beneath the glass and light.
    if (!captureNative && LocalCouiOpen17Render.current.native) return null
    val effects = LocalCouiOpen17Effects.current
    // A floating bar can have a caustic over sharp content with no material blur.
    if (!effects.backgroundBlur && !effects.caustic) return null
    val surfaceColor = CouiOpen17Theme.surface
    return rememberLayerBackdrop {
        drawRect(surfaceColor)
        if (backgroundLayer != null) drawLayer(backgroundLayer)
        drawContent()
    }
}

@Composable
internal fun BlurredChromeBar(
    backdrop: LayerBackdrop?,
    modifier: Modifier = Modifier,
    overlay: LayerBackdrop? = null,
    backgroundColor: Color = Color.Transparent,
    effectAlpha: Float = 1f,
    homeBar: OpenBarState?,
    pinnedSearch: Boolean = false,
    searchEditing: Boolean = false,
    content: @Composable () -> Unit,
) {
    val surface = CouiOpen17Theme.surface
    val isDark = LocalCouiOpen17Dark.current
    Box(
        modifier = modifier
            .background(backgroundColor),
    ) {
        if (effectAlpha > 0f && LocalCouiOpen17Effects.current.backgroundBlur) {
            val effectModifier = Modifier
                .matchParentSize()
                .appBarEffectBounds(homeBar, pinnedSearch, searchEditing)
                .testTag("couiAppBarBlur")
            val session = LocalCouiOpen17Render.current
            if (session.native) key(session, session.generation) {
                // On ColorOS, use the same compositor background effect as Settings instead of
                // blurring a captured Compose texture. This is what produces the native sampling
                // across the status bar and the characteristic progressive lower edge.
                AndroidView(
                    factory = { context ->
                        CouiOpen17AppBarBlurView(
                            context = context,
                            session = session,
                            darkTheme = isDark,
                            baseColor = surface.toArgb(),
                        ).apply {
                            updateAppearance(isDark, surface.toArgb(), effectAlpha)
                        }
                    },
                    update = { view ->
                        view.updateAppearance(isDark, surface.toArgb(), effectAlpha)
                    },
                    modifier = effectModifier,
                )
            } else if (backdrop != null) {
                val mask = remember(surface, isDark) {
                    CouiOpen17AppBarGradientDrawable(surface.toArgb(), isDark)
                }
                // HWUI blends the filtered background before the View draws its
                // own background. Group opacity would leave sharp glyphs visible.
                val alpha = effectAlpha.coerceIn(0f, 1f)
                Box(
                    modifier = effectModifier
                        .then(if (overlay == null) Modifier else Modifier.layerBackdrop(overlay, drawRecorded = true))
                        .appBarSample(backdrop, alpha, capturePage = overlay != null && alpha < 1f)
                        .drawWithContent {
                            drawContent()
                            mask.alpha = (alpha * 255f).roundToInt()
                            mask.setBounds(0, 0, size.width.roundToInt(), size.height.roundToInt())
                            drawIntoCanvas { mask.draw(it.nativeCanvas) }
                        },
                )
            }
        }
        content()
    }
}

internal data class AppBarBlurBounds(val top: Int, val height: Int)

/** The gradient is sampled in the full moving AppBar, including its offscreen part. */
internal fun Density.appBarBlurBounds(
    barHeight: Int,
    home: OpenBarState?,
    materialOffset: Int = home?.materialOffsetPx(HomeMaterialTravel.roundToPx()) ?: 0,
    pinnedSearch: Boolean = false,
    searchEditing: Boolean = false,
): AppBarBlurBounds {
    // SettingsBaseActivity applies the effect to the fixed AppBar itself.
    if (home == null) return AppBarBlurBounds(0, barHeight)

    val titleOffset = home.heightOffset.roundToInt()
    // Scrolling leaves the compact title above the search field. Editing
    // moves that last row too, so the sampled gradient must follow both.
    if (pinnedSearch) {
        val offset = titleOffset + home.searchEditOffset(52.dp.roundToPx())
        // On cancel Settings resets the extension at the start of the return
        // spring, before the heading crosses its minimum height again.
        val extended = when {
            searchEditing -> true
            (home.searchMotion?.progress?.value ?: 0f) > 0f -> home.collapsedFraction == 1f
            else -> home.expansionPx > 0 && -titleOffset >= home.expansionPx
        }
        val extra = if (extended) 14.dp.roundToPx() else 0
        return AppBarBlurBounds(offset, barHeight - offset + extra)
    }

    // Recover the inset + fixed toolbar from the measured layout. Settings moves
    // a 116 dp header above that row, independently of OruviaX's title animation.
    val fixed = barHeight - (home.expansionPx + titleOffset)
    val travel = HomeMaterialTravel.roundToPx()
    // HomepageImpl adds the extension when the collapsing text reaches its 52 dp
    // minimum, before the remaining search row finishes moving.
    val extra = if (-materialOffset >= travel - 52.dp.roundToPx()) 14.dp.roundToPx() else 0
    return AppBarBlurBounds(materialOffset, fixed + travel + extra)
}

internal val HomeMaterialTravel = 116.dp

@Composable
private fun Modifier.appBarEffectBounds(
    home: OpenBarState?,
    pinnedSearch: Boolean,
    searchEditing: Boolean,
): Modifier {
    val travel = with(LocalDensity.current) { HomeMaterialTravel.roundToPx() }
    // Stop invalidating measurement once the list has travelled past the header.
    val materialOffset = remember(home, pinnedSearch, travel) {
        derivedStateOf {
            if (home == null || pinnedSearch) 0 else home.materialOffsetPx(travel)
        }
    }
    return layout { measurable, constraints ->
        val baseHeight = if (constraints.hasBoundedHeight) constraints.maxHeight else constraints.minHeight
        val bounds = appBarBlurBounds(baseHeight, home, materialOffset.value, pinnedSearch, searchEditing)
        val placeable = measurable.measure(
            constraints.copy(
                minHeight = bounds.height,
                maxHeight = bounds.height,
            ),
        )
        layout(
            width = constraints.maxWidth,
            height = baseHeight,
        ) {
            placeable.placeRelative(0, bounds.top)
        }
    }
}
