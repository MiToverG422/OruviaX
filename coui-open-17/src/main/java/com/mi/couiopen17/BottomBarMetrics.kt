// Adapted from MiToverG422/ONextBox (ee2d691), ui/layout/BottomBarMetrics.kt
package com.mi.couiopen17

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val BottomBarHostHeight = 88.dp
internal val BottomBarHeight = 56.dp
internal val BottomBarScreenPadding = 16.dp
internal val BottomBarHorizontalPadding = 12.dp
internal val BottomBarItemWidth = 70.dp
internal val BottomBarItemSpacing = 8.dp
internal val BottomBarItemHeight = 48.dp
internal val BottomBarIconSize = 24.dp
val BottomBarRouteHiddenOffset = (BottomBarHostHeight + BottomBarHeight) / 2 + 8.dp

// The compact inset belongs to OruviaX's custom bars only.
// C17's 8 dp item background padding extends the press mask outside the item.
internal fun compactFloatingBottomBarWidth(hostWidth: Dp, itemCount: Int): Dp {
    if (itemCount <= 0) return 0.dp
    val desired = BottomBarHorizontalPadding * 2 + BottomBarItemWidth * itemCount +
        BottomBarItemSpacing * (itemCount - 1)
    return (minOf(desired, (hostWidth - BottomBarScreenPadding * 2).coerceAtLeast(0.dp)) -
        8.dp * 2).coerceAtLeast(0.dp)
}

internal data class FloatingBarMetrics(
    val width: Int,
    val itemWidth: Int,
    val padding: Int,
    val gap: Int,
) {
    fun center(index: Int) = padding + index * (itemWidth + gap) + itemWidth / 2f

    fun itemAt(xFromStart: Float, count: Int): Int? {
        val x = xFromStart - padding
        if (x < 0f || itemWidth == 0) return null
        val stride = itemWidth + gap
        val index = (x / stride).toInt()
        return index.takeIf { it in 0 until count && x - it * stride < itemWidth }
    }
}

/** BaseBottomFloatingMenuView measures each resource in px before summing and dividing. */
internal fun Density.measureFloatingBar(hostWidth: Int, count: Int): FloatingBarMetrics {
    val padding = BottomBarHorizontalPadding.roundToPx()
    val gap = BottomBarItemSpacing.roundToPx()
    if (count <= 0) return FloatingBarMetrics(0, 0, padding, gap)
    val fixed = padding * 2 + gap * (count - 1)
    val available = (hostWidth - BottomBarScreenPadding.roundToPx() * 2).coerceAtLeast(0)
    val width = minOf(available, fixed + BottomBarItemWidth.roundToPx() * count)
    return FloatingBarMetrics(width, (width - fixed).coerceAtLeast(0) / count, padding, gap)
}
