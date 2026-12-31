// Floating-bar route, startup and collapse integration from ONextBox (ee2d691).
package com.mi.couiopen17

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mi.uifoundation.LocalBottomBarContentOpacity
import com.mi.uifoundation.LocalBottomBarRouteManaged
import com.mi.uifoundation.LocalPreviewTextPlaceholders
import com.mi.uifoundation.snowSurface

@Immutable
data class CouiOpen17BottomBarItem(val label: String, val icon: ImageVector)

private val LocalBarCollapse = compositionLocalOf<BottomBarCollapseState?> { null }

@Composable
fun CouiOpen17BottomBarHost(autoCollapse: CouiOpen17BottomBarAutoCollapse?, content: @Composable () -> Unit) {
    val scoped = autoCollapse?.let { rememberBottomBarCollapseState(it) }
    CompositionLocalProvider(LocalBarCollapse provides scoped, content = content)
}

@Composable
fun couiOpen17BottomBarHidden(): Boolean = LocalBarCollapse.current?.hiddenBelowScreen == true

/** Only an interactive, isolated preview may drive the real bar without a page scroll. */
@Composable
fun rememberCouiOpen17PreviewBarControl(): ((Boolean) -> Unit)? {
    val state = LocalBarCollapse.current ?: return null
    if (!LocalCouiPreview.current || LocalReadOnlyBar.current ||
        state.mode == CouiOpen17BottomBarAutoCollapse.Off) return null
    return remember(state) {
        { collapse: Boolean -> if (collapse) state.collapse() else state.expand() }
    }
}

@Composable
fun Modifier.couiOpen17BottomBarScroll(): Modifier {
    val state = LocalBarCollapse.current ?: return this
    if (state.mode == CouiOpen17BottomBarAutoCollapse.Off) return this
    return nestedScroll(state.nestedScrollConnection)
}

@Composable
fun CouiOpen17BottomBar(
    items: List<CouiOpen17BottomBarItem>,
    selectedIndex: Int,
    onItemSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    floating: Boolean = true,
    hideLabels: Boolean = false,
    animateStartup: Boolean = true,
    customFloatingBar: (@Composable (CouiOpen17FloatingBarScope) -> Unit)? = null,
) {
    if (items.isEmpty()) return
    val preview = LocalCouiPreview.current || LocalPreviewTextPlaceholders.current
    val readOnly = LocalReadOnlyBar.current || LocalPreviewTextPlaceholders.current
    val reveal = rememberBottomBarStartupProgress(ready = true, animate = animateStartup && !preview)
    val collapse = LocalBarCollapse.current
    val haptic = rememberHapticClick()
    val commit: (Int) -> Unit = { index ->
        if (index in items.indices && !readOnly && collapse?.interactionReady != false && reveal() >= 1f) {
            haptic()
            onItemSelected(index)
        }
    }
    // The route owner keeps the material mounted through predictive back and cancellation.
    AnimatedVisibility(
        modifier = if (preview) modifier else modifier.chromeFocus(LocalBottomBarBackdrop.current, LocalCouiOpen17ChromeFocus.current),
        visible = LocalBottomBarRouteManaged.current || !couiOpen17BottomBarHidden(),
        enter = slideInVertically { height -> height },
        exit = slideOutVertically { height -> height },
    ) {
        if (!floating) {
            val hideDown = collapse?.takeIf { it.mode == CouiOpen17BottomBarAutoCollapse.Bottom }
            DockedBar(
                items, selectedIndex, hideLabels, preview, commit,
                Modifier.bottomBarCollapseGestures(hideDown, reveal)
                    .graphicsLayer { alpha = reveal() }
                    .snowSurface(capsule = false),
            )
        } else {
            val safe = if (preview) Modifier else Modifier.navigationBarsPadding()
            if (customFloatingBar == null) {
                CouiOpen17BottomNavigationBar(
                    items, selectedIndex, commit, safe, hideLabels = hideLabels,
                    collapseState = collapse, startupRevealProgress = reveal,
                )
            } else {
                customFloatingBar(CouiOpen17FloatingBarScope(
                    items, selectedIndex, commit, hideLabels, safe, collapse, reveal,
                    LocalBottomBarContentOpacity.current,
                ))
            }
        }
    }
}

/** Screen orientation decides the outer margin. Only w600 changes the item itself. */
internal enum class StandardTabLayout(val inset: Dp, val labelSize: Dp) {
    Compact(12.dp, 10.dp),
    Landscape(44.dp, 10.dp),
    Wide(44.dp, 14.dp);

    companion object {
        fun resolve(width: Dp, landscape: Boolean, smallScreen: Boolean, adaptive: Boolean): StandardTabLayout {
            if (!adaptive) return Compact
            if (width >= 600.dp) return Wide
            return if (landscape && !smallScreen) Landscape else Compact
        }
    }
}

@Composable
private fun DockedBar(
    items: List<CouiOpen17BottomBarItem>,
    selected: Int,
    iconOnly: Boolean,
    preview: Boolean,
    commit: (Int) -> Unit,
    modifier: Modifier,
) {
    val dark = LocalCouiOpen17Dark.current
    val device = LocalConfiguration.current
    val inset = if (preview) 0.dp else {
        val caption by animateDpAsState(
            WindowInsets.captionBar.asPaddingValues().calculateBottomPadding(),
            tween(300), label = "Navigation caption",
        )
        caption + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    }
    BoxWithConstraints(
        modifier.fillMaxWidth().background(chromeBarColor(dark))
            // A tap on the side or bottom insets should stop here, not hit the list below.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        val spec = StandardTabLayout.resolve(
            maxWidth, device.orientation == Configuration.ORIENTATION_LANDSCAPE,
            device.screenLayout and Configuration.SCREENLAYOUT_SIZE_MASK == Configuration.SCREENLAYOUT_SIZE_SMALL,
            adaptive = !preview,
        )
        val divider = with(LocalDensity.current) {
            maxOf(1, .33.dp.roundToPx()).toDp()
        }
        Column(Modifier.fillMaxWidth().then(LocalCouiOpen17ChromeForeground.current).padding(bottom = inset)) {
            HorizontalDivider(thickness = divider)
            Row(Modifier.fillMaxWidth().padding(horizontal = spec.inset).selectableGroup()) {
                items.forEachIndexed { index, item ->
                    DockedItem(
                        item, selected == index, spec, iconOnly, LocalReadOnlyBar.current || LocalPreviewTextPlaceholders.current,
                        Modifier.weight(1f).height(BottomBarHeight),
                    ) { commit(index) }
                }
            }
        }
    }
}

internal fun Density.dockedLabelBottomPx(): Int =
    9.dp.roundToPx() - 2.dp.roundToPx()

/**
 * The icon and label share one hit target. A press changes only the icon until a
 * completed selection, so drag-out, keyboard cancellation and selection stay distinct.
 */
@Composable
private fun DockedItem(
    item: CouiOpen17BottomBarItem,
    selected: Boolean,
    spec: StandardTabLayout,
    iconOnly: Boolean,
    preview: Boolean,
    modifier: Modifier,
    activate: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val down by interaction.collectIsPressedAsState()
    val colors = CouiOpen17Theme.colorScheme
    val label = if (selected) colors.onSurfaceContainer else colors.onSurfaceSecondary
    val tint by animateColorAsState(
        if (down) colors.onSurfaceContainer else label, tween(180, easing = LinearEasing), label = "Tab icon",
    )
    Layout(
        modifier = modifier.selectable(
            selected, interactionSource = interaction, indication = null, role = Role.Tab,
            enabled = !preview, onClick = activate,
        ).padding(horizontal = 2.dp),
        content = {
            Image(item.icon, if (iconOnly && !preview) item.label else null,
                Modifier.size(BottomBarIconSize), colorFilter = ColorFilter.tint(tint))
            if (!iconOnly) {
                if (LocalPreviewTextPlaceholders.current) {
                    Spacer(Modifier.size(20.dp, 4.dp).background(label.copy(alpha = .7f), CircleShape))
                } else {
                    val size = with(LocalDensity.current) { spec.labelSize.roundToPx().toSp() }
                    Text(item.label, fontSize = size, color = label, textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Medium, overflow = TextOverflow.Ellipsis, maxLines = 1)
                }
            }
        },
    ) { children, cell ->
        val width = cell.maxWidth
        val height = cell.maxHeight
        val bounds = cell.copy(minWidth = 0, minHeight = 0)
        val icon = children.first().measure(bounds)
        val inline = spec == StandardTabLayout.Wide && !iconOnly
        val leading = if (inline) icon.width + 8.dp.roundToPx() else 0
        val title = children.getOrNull(1)?.measure(bounds.copy(maxWidth = maxOf(0, width - leading)))
        layout(width, height) {
            when {
                title == null -> icon.placeRelative((width - icon.width) / 2, (height - icon.height) / 2)
                inline -> {
                    val start = maxOf(0, (width - leading - title.width) / 2)
                    icon.placeRelative(start, (height - icon.height) / 2)
                    title.placeRelative(start + leading, (height - title.height) / 2)
                }
                else -> {
                    icon.placeRelative((width - icon.width) / 2, 9.dp.roundToPx())
                    val baselineBox = height - dockedLabelBottomPx()
                    title.placeRelative((width - title.width) / 2, baselineBox - title.height)
                }
            }
        }
    }
}
