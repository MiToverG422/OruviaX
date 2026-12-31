// Adapted from MiToverG422/ONextBox (ee2d691), ui/layout/AppBottomChrome.kt.
package com.mi.oruviax.ui.coui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.mi.couiopen17.CouiOpen17BottomBar
import com.mi.couiopen17.CouiOpen17BottomBarHost as BarHost
import com.mi.couiopen17.CouiOpen17BottomBarItem
import com.mi.couiopen17.couiOpen17BottomBarScroll
import com.mi.oruviax.ui.BarMode
import com.mi.oruviax.ui.LocalAppAppearanceTransition
import com.mi.oruviax.ui.LocalAppearance
import com.mi.oruviax.ui.NavigationItem
import com.mi.oruviax.ui.UiStyle
import com.mi.oruviax.ui.appearanceChangeBottomBar

private val LocalLiquidBackdrop = compositionLocalOf<LayerBackdrop?> { null }

@Composable
internal fun CouiOpen17BottomBarHost(enabled: Boolean = true, content: @Composable () -> Unit) {
    val settings = LocalAppearance.current
    val active = enabled && settings.barVisible && settings.style.isCoui
    val liquid = if (active && settings.style == UiStyle.COUI && settings.barMode == BarMode.LiquidGlass)
        rememberLayerBackdrop() else null
    BarHost(autoCollapse = if (active) settings.collapse else null) {
        CompositionLocalProvider(LocalLiquidBackdrop provides liquid, content = content)
    }
}

// Only page content goes into the backdrop. Sampling the bar itself would repeat its lens.
@Composable
internal fun Modifier.couiOpen17BottomBarContent(): Modifier {
    val backdrop = LocalLiquidBackdrop.current
    val scrollable = couiOpen17BottomBarScroll()
    return if (backdrop == null) scrollable else scrollable.layerBackdrop(backdrop)
}

@Composable
internal fun CouiOpen17TabBar(items: List<NavigationItem>, current: Int, select: (Int) -> Unit) {
    val settings = LocalAppearance.current
    if (!settings.barMode.visible) return
    val liquid = LocalLiquidBackdrop.current
    CouiOpen17BottomBar(
        items = items.map { CouiOpen17BottomBarItem(it.label, ImageVector.vectorResource(it.icon)) },
        selectedIndex = current,
        onItemSelected = select,
        modifier = Modifier.appearanceChangeBottomBar(),
        floating = settings.barMode.collapsible,
        hideLabels = settings.hideLabels,
        animateStartup = LocalAppAppearanceTransition.current?.isChanging != true,
        customFloatingBar = if (settings.barMode == BarMode.LiquidGlass) {
            { bar -> if (liquid != null) LiquidGlassBottomNavigationBar(bar, liquid) }
        } else null,
    )
}
