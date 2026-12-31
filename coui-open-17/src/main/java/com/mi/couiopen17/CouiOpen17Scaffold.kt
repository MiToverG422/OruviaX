// Original ONextBox scroll, material and collapse behavior shared by both host screens.
package com.mi.couiopen17

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

internal val LocalBottomBarBackdrop = compositionLocalOf<LayerBackdrop?> { null }

@Composable
fun CouiOpen17Scaffold(
    title: String,
    back: (() -> Unit)?,
    backLabel: String,
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
    action: @Composable () -> Unit = {},
    bottom: @Composable () -> Unit = {},
    pageScroll: CouiOpen17PageScroll? = null,
    search: (@Composable () -> Unit)? = null,
    searchEditing: Boolean = false,
    searchChromeModifier: Modifier = Modifier,
    content: @Composable (PaddingValues) -> Unit,
) {
    val state = if (back == null && pageScroll != null) pageScroll.bar
        else rememberCouiOpen17BarState(collapsible = back == null)
    val pinnedSearch = if (back == null) search else null
    val editing = pinnedSearch != null && searchEditing
    if (pinnedSearch != null) BindSearchAppBar(state, editing)
    val focus = if (pinnedSearch != null) LocalCouiOpen17ChromeFocus.current else null
    val visibility = LocalCouiOpen17ChromeShadowProgress.current
    val fading by remember(visibility) { derivedStateOf { (visibility?.invoke() ?: 1f) < 1f } }
    val flat = LocalFlatControls.current
    val source = if (flat) null else rememberChromeBackdrop(captureNative = focus != null || fading && LocalCouiOpen17Effects.current.caustic)
    val blurEnabled = !flat && LocalCouiOpen17Effects.current.backgroundBlur
    val revealPx = with(LocalDensity.current) { 30.dp.toPx() }
    val blurAlpha by remember(state, revealPx) {
        derivedStateOf { state.blurAlpha(revealPx) }
    }
    val surface = CouiOpen17Theme.colorScheme.surface
    val toolbar = if (blurEnabled) Color.Transparent else surface
    val ink = if (flat) CouiOpen17Theme.onSurface else if (LocalCouiOpen17Dark.current) Color(0xe6ffffff) else Color(0xe6000000)
    Scaffold(
        modifier = modifier.nestedScroll(state),
        containerColor = surface,
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            // Settings keeps the overlay fully visible while its editor is open.
            // Both search capsules sample the composited header, including partial fades.
            val alpha = if (flat) 0f else if (back != null || editing) 1f else blurAlpha
            // C17 uses the same toolbar material throughout the scroll. The backdrop,
            // including the partial overlay, is the only layer that changes here.
            val overlay = if (alpha > 0f && blurEnabled && source != null) {
                rememberLayerBackdrop(underlay = source) { drawContent() }
            } else null
            BlurredChromeBar(
                backdrop = source,
                modifier = when {
                    pinnedSearch == null -> Modifier
                    flat -> searchChromeModifier
                    else -> searchChromeModifier.chromeFocus(source, focus)
                },
                overlay = overlay,
                effectAlpha = alpha,
                homeBar = if (back == null) state else null,
                pinnedSearch = pinnedSearch != null,
                searchEditing = editing,
            ) {
                CompositionLocalProvider(LocalBottomBarBackdrop provides (overlay ?: source)) {
                    if (pinnedSearch != null) {
                        CompositionLocalProvider(LocalButtonBackdrop provides (overlay ?: source)) {
                            CouiOpen17SearchAppBar(title, toolbar, state, pinnedSearch, action)
                        }
                    } else if (back == null) {
                        CouiOpen17TopAppBar(title = title, color = toolbar,
                            settingsHeading = false,
                            state = state,
                            actions = {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) { action() }
                            })
                    } else {
                        CouiOpen17DetailTopBar(
                            title = title, titleColor = ink, containerColor = toolbar,
                            dividerColor = CouiOpen17Theme.colorScheme.dividerLine, showDivider = false,
                            scrollDistancePx = { (-state.contentOffset).coerceAtLeast(0f) },
                            navigationIcon = {
                                CouiOpen17TopBarButton(onClick = back) {
                                    if (flat) FlatToolIcon(FlatToolSymbol.Back, backLabel)
                                    else Icon(CouiOpen17Icons.Back, backLabel,
                                        Modifier.size(24.dp), tint = ink)
                                }
                            },
                            actions = { action() }
                        )
                    }
                }
            }
        },
        bottomBar = { CompositionLocalProvider(LocalBottomBarBackdrop provides source, content = bottom) },
    ) { padding ->
        // The scaffold and the captured page use the same opaque surface. Draw
        // this recording once so the sample and the visible content stay in step.
        val page = if (source == null) Modifier else Modifier.layerBackdrop(source, drawRecorded = true)
        Box(Modifier.fillMaxSize().then(page).then(contentModifier)) {
            content(padding)
        }
    }
}

internal val LocalCouiPreview = compositionLocalOf { false }
internal val LocalReadOnlyBar = compositionLocalOf { false }

/** Previews must not join the real page's scroll animations or sample its window. */
@Composable
fun CouiOpen17PreviewHost(
    modifier: Modifier = Modifier,
    interactiveBar: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    CompositionLocalProvider(
        // The settings miniature has its own density. Round text sizes in its coordinate space.
        LocalPreferenceTextStyles provides LocalPreferenceTextStyles.current?.let { rememberPreferenceTextStyles() },
        LocalCouiPreview provides true,
        LocalReadOnlyBar provides !interactiveBar,
        LocalCouiOpen17Render provides BuiltinPreviewSession,
        LocalBottomBarBackdrop provides null,
    ) {
        CouiOpen17BackdropRoot {
            CouiOpen17ScrollEntranceHost(
                state = remember { CouiOpen17ScrollEntranceState { false } },
                enabled = false,
                modifier = modifier,
                content = content,
            )
        }
    }
}

/** Reuse the expanded heading in a preview without attaching it to the page scroll state. */
@Composable
fun CouiOpen17PreviewHeading(title: String, actions: @Composable () -> Unit) {
    CouiOpen17TopAppBar(
        title = title,
        color = Color.Transparent,
        settingsHeading = true,
        state = rememberCouiOpen17BarState(collapsible = false),
        actions = actions,
    )
}

/** The main pager and its fixed navigation are siblings. Record only the pager, never the bar itself. */
@Composable
fun CouiOpen17NavigationLayer(enabled: Boolean, fading: Boolean = false, content: @Composable (Modifier) -> Unit) {
    val source = if (enabled) rememberChromeBackdrop(captureNative =
        LocalCouiOpen17ChromeFocus.current != null || fading && LocalCouiOpen17Effects.current.caustic) else null
    CompositionLocalProvider(LocalBottomBarBackdrop provides source) {
        content(if (source == null) Modifier else Modifier.layerBackdrop(source))
    }
}

@Composable
fun CouiOpen17PreviewBackdrop(
    enabled: Boolean,
    content: @Composable (Modifier) -> Unit,
    bottomBar: @Composable BoxScope.() -> Unit,
) {
    OverlayLayers(enabled, false, content, bottomBar)
}

@Composable
internal fun OverlayLayers(
    enabled: Boolean,
    captureNative: Boolean,
    content: @Composable (Modifier) -> Unit,
    bottomBar: @Composable BoxScope.() -> Unit,
) {
    val backdrop = if (enabled) rememberChromeBackdrop(captureNative = captureNative) else null
    Box(Modifier.fillMaxSize()) {
        // Keep the source and its consumer siblings. A toolbar inside the recorded page
        // must never replay its own RenderNode through the bottom bar's backdrop.
        CompositionLocalProvider(LocalBottomBarBackdrop provides null) {
            content(if (backdrop == null) Modifier else Modifier.layerBackdrop(backdrop))
        }
        CompositionLocalProvider(LocalBottomBarBackdrop provides backdrop) { bottomBar() }
    }
}

@Composable
fun CouiOpen17ScrollViewport(scroll: androidx.compose.foundation.ScrollState, content: @Composable () -> Unit) {
    CouiOpen17ScrollEntranceHost(rememberCouiOpen17ScrollEntrance(scroll), Modifier.fillMaxSize()) {
        content()
    }
}
