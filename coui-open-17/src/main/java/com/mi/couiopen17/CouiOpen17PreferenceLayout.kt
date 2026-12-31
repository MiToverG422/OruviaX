package com.mi.couiopen17

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

// COUICardListSelectedItemLayout expands each exposed end independently. Padding
// belongs inside the row's hit area and outside its 48 dp minimum.
internal enum class PreferenceEdges(val top: Boolean, val bottom: Boolean) {
    Middle(false, false), First(true, false), Last(false, true), Only(true, true);

    companion object {
        fun at(index: Int, lastIndex: Int) = when {
            lastIndex == 0 -> Only
            index == 0 -> First
            index == lastIndex -> Last
            else -> Middle
        }
    }
}

internal val LocalPreferenceEdges = compositionLocalOf { PreferenceEdges.Middle }

internal data class IconPlacement(val minHeight: Int, val top: Int? = null)

/** COUICustomListSelectedLinearLayout: center short rows, align long rows to the first two lines.
 * The parent has already applied PreferenceContent's 10 dp above and below the text. */
internal class PreferenceIconLines {
    private var title: TextLayoutResult? = null
    private var summary: TextLayoutResult? = null
    val titleMeasured: (TextLayoutResult) -> Unit = { title = it }
    val summaryMeasured: (TextLayoutResult) -> Unit = { summary = it }

    fun placement(density: Density, height: Int, hasSummary: Boolean): IconPlacement = with(density) {
        val label = title ?: return IconPlacement(height)
        val detail = summary.takeIf { hasSummary }
        val lines = label.lineCount + (detail?.lineCount ?: 0)
        val padding = 10.dp.roundToPx()
        if (lines <= 2) {
            val margin = when (height.toDp().value.roundToInt()) {
                24 -> if (lines == 1) 12 else 20
                32 -> if (lines == 1) 10 else 16
                36 -> if (lines == 1) 12 else 14
                50 -> 8
                else -> 14
            }
            return IconPlacement(height + 2 * (margin.dp.roundToPx() - padding))
        }
        val bottom = if (label.lineCount >= 2) {
            label.nativeLineBottom(1, CouiOpen17Typography.headline1.lineHeight.value)
        } else {
            // The 2 dp offset belongs only to the icon's reference point.
            label.size.height + 2.dp.roundToPx() +
                requireNotNull(detail).nativeLineBottom(0, CouiOpen17Typography.preferenceBody.lineHeight.value)
        }
        val top = maxOf((bottom - height) / 2, 8.dp.roundToPx() - padding)
        IconPlacement(top + height + 14.dp.roundToPx() - padding, top)
    }

    private fun TextLayoutResult.nativeLineBottom(index: Int, multiplier: Float): Int {
        val bottom = getLineBottom(index)
        if (index == lineCount - 1) return bottom.roundToInt()
        // TextView includes following line spacing in getLineBottom, Compose places it above the next line.
        val advance = if (index == 0) bottom else bottom - getLineTop(index)
        return bottom.roundToInt() + (advance * (multiplier - 1f)).roundToInt()
    }
}

@Composable
internal fun Modifier.preferenceEdges(): Modifier {
    val edges = LocalPreferenceEdges.current
    if (edges == PreferenceEdges.Middle) return this
    // COUICardListSelectedItemLayout reads each end with getDimensionPixelOffset.
    val end = with(LocalDensity.current) { 2.dp.toPx().toInt().toDp() }
    return padding(top = if (edges.top) end else 0.dp, bottom = if (edges.bottom) end else 0.dp)
}

/** Standard right assignment, with the label taking priority on overflow.
 * COUICustomLinearLayoutForPreference reserves up to 80 dp for the value.
 * The gap to the arrow and the arrow itself are outside that budget.
 */
internal fun assignmentWidthPx(
    available: Int, label: Int, natural: Int, minimum: Int, decoration: Int,
): Int {
    val preferred = minOf(natural, minimum + decoration)
    return (available - label).coerceAtLeast(preferred).coerceAtMost(minOf(natural, available))
}

// COUIChangeTextUtil.getSuitableFontSize, level G5. Start with the resolved
// resource size, including Android's non-linear scaling. Keep the app density.
internal fun g5Pixels(sizePx: Float, scale: Float): Float =
    (sizePx / scale).roundToInt() * scale.coerceAtMost(1.6f)

@Composable
internal fun couiOpen17G5(size: TextUnit): TextUnit = with(LocalDensity.current) {
    g5Pixels(size.toPx(), fontScale).toSp()
}
