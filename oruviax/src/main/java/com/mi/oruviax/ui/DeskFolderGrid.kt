package com.mi.oruviax.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

/** Root coordinates of the icon grid, excluding the title, margins and pager dots. */
internal data class DeskFolderGrid(
    val folderId: String,
    val area: Rect,
    val columns: Int,
    val rows: Int,
    val rtl: Boolean,
    val pages: Int,
    val page: Int = 0,
    val turning: Boolean = false,
    val iconSide: Float = 0f,
    val iconTop: Float = 0f,
) {
    // During a reorder the previous layout coordinates follow a moving
    // neighbour. Resolve drops against the final slot, even on the UP frame.
    fun iconBounds(rank: Int): Rect? {
        val slot = rank - page * rows * columns
        if (area.isEmpty || turning || iconSide <= 0f || slot !in 0 until rows * columns) return null
        val x = (slot % columns + .5f) * area.width / columns
        val y = area.top + (slot / columns) * area.height / rows + iconTop
        val left = (if (rtl) area.right - x else area.left + x) - iconSide / 2f
        return Rect(left, y, left + iconSide, y + iconSide)
    }

    fun nearestRank(point: Offset, count: Int): Int {
        if (area.isEmpty || count < 1) return -1
        val x = if (rtl) area.right - point.x else point.x - area.left
        val column = (columns * x / area.width).toInt().coerceIn(0, columns - 1)
        val row = (rows * (point.y - area.top) / area.height).toInt().coerceIn(0, rows - 1)
        return ((page * rows + row) * columns + column).coerceAtMost(count - 1)
    }

    fun edgeDirection(point: Offset): Int {
        if (pages <= 1 || area.isEmpty || point.y !in area.top..area.bottom) return 0
        val edge = .45f * area.width / columns
        val x = if (rtl) area.right - point.x else point.x - area.left
        return when {
            x < edge && page > 0 -> -1
            x > area.width - edge && page + 1 < pages -> 1
            else -> 0
        }
    }
}
