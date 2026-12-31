// Adapted from MiToverG422/ONextBox (ee2d691), ui/layout/LiquidGlassBottomNavigationBar.kt.
package com.mi.couiopen17

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp

/**
 * Geometry and motion shared with a custom floating bar. The caller draws its own material,
 * selection and tab content. The host owns startup, scroll collapse and long-press motion.
 */
class CouiOpen17FloatingBarScope internal constructor(
    val items: List<CouiOpen17BottomBarItem>,
    val selectedIndex: Int,
    val onItemSelected: (Int) -> Unit,
    val hideLabels: Boolean,
    private val insets: Modifier,
    private val collapseState: BottomBarCollapseState?,
    private val startupRevealProgress: () -> Float,
    private val contentOpacity: () -> Float,
) {
    val height: Dp get() = BottomBarHeight
    val itemHeight: Dp get() = BottomBarItemHeight
    val iconSize: Dp get() = BottomBarIconSize
    val revealProgress: Float get() = startupRevealProgress().coerceIn(0f, 1f)
    val collapseProgress: Float get() = collapseState?.progress ?: 0f
    val expandedContentAlpha: Float
        get() = contentOpacity().coerceIn(0f, 1f) * (collapseState?.expandedContentAlpha ?: 1f)
    val interactionReady: Boolean by derivedStateOf {
        startupRevealProgress() >= 1f && collapseState?.interactionReady != false
    }

    val revealMaterial: Modifier get() = Modifier.bottomBarStartupMaterialWidth(startupRevealProgress)
    val revealContent: Modifier get() = Modifier.bottomBarStartupContentClip(startupRevealProgress)
    val expandedContent: Modifier
        get() = Modifier.graphicsLayer {
            alpha = expandedContentAlpha
            clip = collapseState != null
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }.then(if (collapseState?.folderCollapsed == true) Modifier.clearAndSetSemantics {} else Modifier)

    @Composable
    fun Layout(modifier: Modifier = Modifier, content: @Composable (expandedWidth: Dp) -> Unit) {
        val latestStartupRevealProgress by rememberUpdatedState(startupRevealProgress)
        BoxWithConstraints(
            modifier = insets
                .fillMaxWidth()
                .height(BottomBarHostHeight)
                .bottomBarStartupReveal(startupRevealProgress),
            contentAlignment = Alignment.Center,
        ) {
            // Flat bars clip the whole capsule. Its contents must stay in that same frame.
            val holdMotion = if (LocalFlatControls.current) null else {
                val density = LocalDensity.current.density
                remember(density) { CouiOpen17DialogButtonMotion(density) }
            }
            if (holdMotion != null) DisposableEffect(holdMotion) {
                onDispose { holdMotion.dispose() }
            }
            val expandedWidth = compactFloatingBottomBarWidth(maxWidth, items.size)
            Box(
                modifier = Modifier
                    .bottomBarCollapseGeometry(collapseState, expandedWidth, BottomBarHeight, maxWidth)
                    .width(expandedWidth)
                    .height(BottomBarHeight)
                    .then(modifier)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            if (latestStartupRevealProgress() >= 1f) return@awaitEachGesture
                            down.consume()
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.forEach { it.consume() }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                    .bottomBarCollapseGestures(collapseState, startupRevealProgress, holdMotion, consumeHoldDrag = true)
                    .then(if (holdMotion == null) Modifier else Modifier.graphicsLayer {
                        translationX = holdMotion.translationX
                        translationY = holdMotion.translationY
                        scaleX = holdMotion.scaleX
                        scaleY = holdMotion.scaleY
                    }),
                contentAlignment = Alignment.CenterStart,
            ) {
                content(expandedWidth)
            }
        }
    }

    @Composable
    fun Surface(
        folderTint: Color,
        background: @Composable BoxScope.() -> Unit,
        content: @Composable BoxScope.() -> Unit,
    ) {
        CollapsibleBottomBarSurface(collapseState, background, Alignment.CenterStart) {
            content()
            BottomBarFolderIcon(collapseState, BottomBarHeight, folderTint, contentOpacity, Modifier.align(Alignment.Center))
        }
    }
}
