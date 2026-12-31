package com.mi.oruviax.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mi.couiopen17.CouiOpen17Theme
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.pow

// BigFolderTouchController.snapToPageWithFloat uses qi.j for an automatic
// return. This runs in the workspace, independently of the panel blur tail.
internal val previewHomeSpec = tween<Float>(550, easing = CubicBezierEasing(.3f, 0f, .1f, 1f))
private val indicatorEase = CubicBezierEasing(.33f, 0f, .67f, 1f)

// FlexibleFolderIcon swaps the name and COUIPageIndicator2 in the same
// caption slot. Neither the dots nor their fade change the plate geometry.
@Composable
internal fun DeskFolderCaption(desk: DeskEditor, item: DeskItem, hidden: Boolean, label: @Composable () -> Unit) {
    val pager = desk.previewPagers[item.id]
    if (pager == null || pager.pageCount <= 1) {
        if (!hidden) label()
        return
    }
    val returning = desk.previewReturn?.takeIf { it.item == item }
    val allowed = desk.folder == null && !desk.editing && desk.drag == null
    val turning = allowed && (pager.isScrollInProgress || returning != null)
    var showing by remember(pager) { mutableStateOf(false) }
    LaunchedEffect(allowed, turning) {
        if (showing && allowed && !turning) delay(500)
        showing = turning
    }
    val show = tween<Float>(350, 67, indicatorEase)
    val hide = tween<Float>(300, easing = indicatorEase)
    val visible = showing && allowed
    val dots = animateFloatAsState(if (visible) 1f else 0f, if (visible) show else hide, label = "Page dots")
    val name = animateFloatAsState(if (visible) 0f else 1f, if (visible) hide else show, label = "Folder title")
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (!hidden) Box(Modifier.graphicsLayer { alpha = name.value }) { label() }
        val color = if (CouiOpen17Theme.isDark) Color.White else Color.Black
        Canvas(Modifier.matchParentSize().testTag("folderIndicator-${item.id}")) {
            val opacity = dots.value
            if (opacity <= 0f || !allowed) return@Canvas
            val count = pager.pageCount
            val offset = returning?.position?.value ?: (pager.currentPage + pager.currentPageOffsetFraction)
            val slots = minOf(6, count)
            val window = (offset - 1).coerceIn(0f, (count - slots).toFloat())
            val stride = minOf(11.dp.toPx(), size.width / slots)
            val direction = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f
            for (index in window.toInt()..minOf(count - 1, window.toInt() + slots)) {
                val slot = index - window
                val edge = minOf(if (window > 0) slot else 2f,
                    if (window + slots < count) slots - 1 - slot else 2f)
                val diameter = when {
                    edge < 0 -> 2.5f * (1 + edge)
                    edge < 1 -> 2.5f + 2f * edge
                    else -> 4.5f + .5f * edge
                }.coerceIn(0f, 5f)
                val selected = (1f - abs(offset - index)).coerceIn(0f, 1f)
                drawCircle(color, diameter.dp.toPx() / 2,
                    Offset(center.x + (slot - (slots - 1) * .5f) * stride * direction,
                        if (hidden) 8.dp.toPx() else center.y),
                    alpha = opacity * (76f + 141f * selected) / 255f)
            }
        }
    }
}

internal class DeskPreviewReturn(val item: DeskItem, val page: Int, val capacity: Int) {
    val position = Animatable(page.toFloat())
    suspend fun slideHome() = position.animateTo(0f, previewHomeSpec)
}

@Composable
private fun ReturningPages(returning: DeskPreviewReturn, content: @Composable (Int) -> Unit) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val left by remember(returning) { derivedStateOf { returning.position.value.toInt() } }
    for (page in left..minOf(left + 1, returning.page)) key(page) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            val distance = page - returning.position.value
            translationX = distance * size.width * if (rtl) -1f else 1f
            alpha = (1f - abs(distance)).coerceIn(0f, 1f)
        }.testTag("folderReturn-$page")) { content(page) }
    }
}

@Composable
internal fun PreviewPages(
    modifier: Modifier, width: Dp, enabled: Boolean, pager: PagerState?,
    dragPage: Int?, returning: DeskPreviewReturn?,
    content: @Composable (Int) -> Unit,
) {
    Box(modifier) {
        when {
            returning != null -> ReturningPages(returning, content)
            pager == null -> content(dragPage ?: 0)
            else -> HorizontalPager(
                state = pager, modifier = Modifier.fillMaxSize(), userScrollEnabled = enabled,
                overscrollEffect = null,
                flingBehavior = PagerDefaults.flingBehavior(
                    state = pager, snapPositionalThreshold = (20.dp / width).coerceIn(.01f, 1f),
                    snapAnimationSpec = tween(150, easing = Easing { 1f - (1f - it).pow(4) }),
                ),
            ) { page ->
                Box(Modifier.fillMaxSize().graphicsLayer {
                    alpha = (1f - abs(pager.currentPage + pager.currentPageOffsetFraction - page))
                        .coerceIn(0f, 1f)
                }) { content(page) }
            }
        }
    }
}

@Composable
internal fun ExpandedFolderPages(
    modifier: Modifier, width: Dp, viewport: Dp, spacing: Dp, enabled: Boolean,
    desk: DeskEditor?, grid: DeskFolderGrid, pager: PagerState, landingPage: Int?,
    headerAlpha: () -> Float, onOutsideTap: () -> Unit, content: @Composable (Int) -> Unit,
) {
    val count = grid.pages
    Box(modifier) {
        if (count == 1) {
            SideEffect { desk?.folderGrid = grid }
            content(0)
            return@Box
        }
        // C17 finishes the pending page turn and disables the pager clip
        // before flying icons across the top or bottom of the page.
        if (landingPage != null) {
            content(landingPage.coerceIn(0, count - 1))
        } else {
            if (desk != null) {
                val page = pager.settledPage.coerceIn(0, count - 1)
                val geometry = grid.copy(page = page, turning = pager.isScrollInProgress)
                SideEffect { desk.folderGrid = geometry }
                val drag = desk.drag?.takeIf { it.destination == null && desk.folder == grid.folderId }
                val direction by remember(drag, grid, page) {
                    derivedStateOf {
                        if (drag == null || !desk.folderBounds.contains(drag.pointer)) 0
                        else geometry.edgeDirection(drag.center)
                    }
                }
                // Cancel the hint on reversal, and never let a half-scrolled page
                // become an insertion target. The logical direction is RTL aware.
                LaunchedEffect(drag, page, direction) {
                    if (direction != 0) {
                        val next = page + direction
                        pager.animateScrollToPage(page, .07f * direction, tween(500))
                        if (desk.drag === drag && drag?.destination == null && next in 0 until count) {
                            pager.animateScrollToPage(next)
                        }
                    } else if (pager.currentPageOffsetFraction != 0f && !pager.isScrollInProgress) {
                        pager.animateScrollToPage(page)
                    }
                }
            }
            val inset = (viewport - width) / 2
            val dismiss by rememberUpdatedState(onOutsideTap)
            // Widening the viewport also widens the pager's touch surface.
            // A tap beyond the panel still closes it. A swipe stays with the pager.
            val outsideTap = Modifier.pointerInput(inset, enabled) {
                if (!enabled) return@pointerInput
                val margin = (inset - 10.dp).toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (down.position.x < margin || down.position.x > size.width - margin) {
                        val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                        if ((up.position - down.position).getDistance() <= viewConfiguration.touchSlop) {
                            up.consume()
                            dismiss()
                        }
                    }
                }
            }
            HorizontalPager(
                // Keep the hit grid and cell stride independent of the
                // viewport. Only the physical screen can crop a turning page.
                state = pager, modifier = Modifier.requiredWidth(viewport).fillMaxHeight().then(outsideTap),
                contentPadding = PaddingValues(horizontal = inset),
                pageSpacing = spacing, overscrollEffect = null,
                userScrollEnabled = enabled,
                flingBehavior = PagerDefaults.flingBehavior(
                    state = pager, snapPositionalThreshold = (20.dp / width).coerceIn(.01f, 1f),
                ),
            ) { page ->
                // Padding may precompose neighbours. Never launch their
                // springs from the visible page's slots during expansion.
                Box(Modifier.fillMaxSize()) {
                    if (page == pager.currentPage || pager.isScrollInProgress) content(page)
                }
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).graphicsLayer { alpha = headerAlpha() },
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val color = if (CouiOpen17Theme.isDark) Color.White else Color.Black
            repeat(count) { index ->
                Spacer(Modifier.size(5.dp).graphicsLayer {
                    val fraction = (1f - abs(pager.currentPage + pager.currentPageOffsetFraction - index))
                        .coerceIn(0f, 1f)
                    alpha = (76f + 141f * fraction) / 255f
                }.background(color, CircleShape))
            }
        }
    }
}
