package com.mi.couiopen17

import androidx.compose.ui.unit.IntOffset

internal data class HistoryLayout(
    val positions: List<IntOffset>,
    val toggle: IntOffset?,
    val height: Int,
)

/** COUIChipGroup reserves the final slot of row two only when more chips would follow. */
internal fun historyLayout(widths: List<Int>, width: Int, size: Int, gap: Int, expanded: Boolean): HistoryLayout {
    val positions = ArrayList<IntOffset>(widths.size)
    val step = size + gap
    var x = 0
    var y = 0
    var overflow = false
    for ((index, w) in widths.withIndex()) {
        // Check the last row before advancing it or the arrow itself jumps to row three.
        if (x > 0 && x + w > width && (expanded || y == 0)) {
            x = 0
            y += step
        }
        val reserve = if (index == widths.lastIndex) 0 else step
        if (y >= step && (y > step || x + w + reserve > width)) {
            overflow = true
            if (!expanded) break
        }
        positions.add(IntOffset(x, y))
        x += w + gap
    }
    if (overflow && x > 0 && x + size > width) {
        x = 0
        y += step
    }
    return HistoryLayout(positions, if (overflow) IntOffset(x, y) else null, y + size)
}

internal fun historyLabel(term: String): String {
    if (term.length <= 13) return term
    val end = if (term[12].isHighSurrogate() && term[13].isLowSurrogate()) 12 else 13
    return term.take(end) + "..."
}
