package com.mi.couiopen17

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** Toolbar and editor use the same solid key. Only the outline responds to focus. */
@Composable
internal fun FlatToolSurface(
    modifier: Modifier, press: () -> Float,
    edit: (() -> Float)? = null, cancel: Boolean = false,
) {
    val card = CouiOpen17Theme.card
    val ink = CouiOpen17Theme.onSurface
    val accent = CouiOpen17Theme.primary
    val tag = when {
        cancel -> "oruviaFlatCancel"
        edit != null -> "oruviaFlatSearch"
        else -> "oruviaFlatTool"
    }
    Canvas(modifier.testTag(tag)) {
        val pressure = press().coerceIn(0f, 1f)
        val focused = edit?.invoke()?.coerceIn(0f, 1f) ?: 0f
        val radius = minOf(14.dp.toPx(), size.minDimension * .5f)
        drawRoundRect(lerp(card, ink, pressure * .10f), cornerRadius = CornerRadius(radius))
        val stroke = (.7f + .6f * focused).dp.toPx().coerceAtLeast(1f)
        if (size.minDimension > stroke) {
            val inset = stroke * .5f
            val border = lerp(ink.copy(alpha = .10f), accent, focused)
            drawRoundRect(border, Offset(inset, inset), Size(size.width - stroke, size.height - stroke),
                CornerRadius(radius - inset), style = Stroke(stroke))
        }
    }
}

/** Dot masks stay upright in RTL, except for the directional back arrow. */
enum class FlatToolSymbol(internal vararg val rows: String) {
    Back(
        "....#....",
        "...#.....",
        "..#......",
        ".#.......",
        "+########",
        ".#.......",
        "..#......",
        "...#.....",
        "....#....",
    ),
    Brush(
        "........###",
        ".......#..#",
        "......#...#",
        ".....#...#.",
        "....#...#..",
        "...#.#.#...",
        "..###.#....",
        ".#...#.....",
        ".#...#.....",
        ".#..#......",
        "+###.......",
    ),
    Search(
        "..###....",
        ".#...#...",
        "#.....#..",
        "#.....#..",
        "#.....#..",
        ".#...#...",
        "..###.#..",
        ".......#.",
        "........+",
    ),
    Clear(
        "#.....#",
        ".#...#.",
        "..#.#..",
        "...+...",
        "..#.#..",
        ".#...#.",
        "#.....#",
    ),
    Refresh(
        "..####..#",
        ".#....#.#",
        "#......##",
        "#....###+",
        "#........",
        "#.......#",
        "#.......#",
        ".#.....#.",
        "..#####..",
    ),
    More("...", "#+#", "..."),
}

@Composable
fun FlatToolIcon(symbol: FlatToolSymbol, label: String?, modifier: Modifier = Modifier) {
    val ink = CouiOpen17Theme.onSurface
    val accent = CouiOpen17Theme.primary
    val description = if (label == null) Modifier else Modifier.semantics { contentDescription = label }
    Canvas(modifier.size(22.dp).then(description)) {
        val step = size.minDimension / symbol.rows.size
        val middle = symbol.rows.size / 2
        val mirror = symbol == FlatToolSymbol.Back && layoutDirection == LayoutDirection.Rtl
        for ((line, row) in symbol.rows.withIndex()) {
            for (column in row.indices) {
                if (row[column] == '.') continue
                val highlight = row[column] == '+'
                val x = if (mirror) middle - column else column - middle
                val radius = when {
                    symbol == FlatToolSymbol.More -> .30f
                    highlight -> .53f
                    else -> .44f
                }
                drawCircle(if (highlight) accent else ink, radius * step,
                    center + Offset(x * step, (line - middle) * step))
            }
        }
    }
}

/** A single lit point travels over fixed positions as long as a refresh is in progress. */
@Composable
internal fun FlatRefreshIndicator() {
    val phase by rememberInfiniteTransition(label = "refresh").animateFloat(
        0f, 16f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "refresh light",
    )
    val ink = CouiOpen17Theme.onSurface
    val accent = CouiOpen17Theme.primary
    Canvas(Modifier.size(22.dp).progressSemantics()) {
        val step = size.minDimension / 7f
        for (i in 0..15) {
            val lag = (phase + 16f - i) % 16f
            val lit = (1f - minOf(lag / 4f, 16f - lag)).coerceIn(0f, 1f)
            drawCircle(lerp(ink.copy(alpha = .36f), accent, lit), step * (.34f + lit * .14f),
                center + ring[i] * step)
        }
    }
}

private val ring = arrayOf(
    Offset(0f, -3f), Offset(1f, -3f), Offset(2f, -2f), Offset(3f, -1f),
    Offset(3f, 0f), Offset(3f, 1f), Offset(2f, 2f), Offset(1f, 3f),
    Offset(0f, 3f), Offset(-1f, 3f), Offset(-2f, 2f), Offset(-3f, 1f),
    Offset(-3f, 0f), Offset(-3f, -1f), Offset(-2f, -2f), Offset(-1f, -3f),
)
