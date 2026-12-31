package com.mi.oruviax.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.luminance
import com.mi.couiopen17.CouiOpen17Theme
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

internal val deskIsDark: Boolean
    @Composable get() = if (LocalAppearance.current.style == UiStyle.MD3E)
        MaterialTheme.colorScheme.surface.luminance() < .5f else CouiOpen17Theme.isDark

internal val LocalDeskStyle = compositionLocalOf { DeskStyle() }
internal val LocalDeskSystemStyle = compositionLocalOf<DeskStyle?> { null }

// C17 base_text_view_font_size is specified in pixels at 3× density.
private val fontSizes = intArrayOf(33, 36, 39, 42, 48)
private const val fontReferenceDensity = 3f
private const val defaultFontIndex = 1

internal enum class DeskContour { Smooth, Oval, Round }

/** User choices are separate from saved cells. Changing columns never rewrites a folder. */
@Immutable
@Serializable
internal data class DeskStyle(
    val columns: Int = 4,
    val iconSize: Int = 80,
    val corner: Int = 0,
    val fontIndex: Int = defaultFontIndex,
    val hideLabels: Boolean = false,
    val folderBlur: Boolean = true,
    val folderLight: Boolean = true,
    val iconGlow: Boolean = true,
) {
    // Launcher uses separate arrays for 4×6, 5×7/5×9 and the general 3×5/4×7 profiles.
    val minIcon get() = when {
        columns == 5 -> 44
        columns == 4 && !hideLabels -> 40
        else -> 48
    }
    val defaultIcon get() = if (columns == 5) 50 else 56
    val maxIcon get() = if (columns == 5) 56 else 60
    // UXDesign maps progress 0 / 80 / 100 to UX sizes 4000 / 5600 / 6000.
    val iconDp: Float get() {
        val progress = iconSize.coerceIn(0, 100)
        val size = if (progress <= 80) minIcon + progress * (defaultIcon - minIcon) / 80
            else defaultIcon + (progress - 80) * (maxIcon - defaultIcon) / 20
        return size.toFloat()
    }
    val radiusDp get() = radiusFor(1, 1)

    fun normalised() = copy(
        columns = columns.takeIf { it in 3..5 } ?: 4, iconSize = iconSize.coerceIn(0, 100),
        corner = corner.coerceIn(0, 2), fontIndex = fontIndex.coerceIn(fontSizes.indices),
    )

    // Launcher IconUtils applies the same format to apps and folders.
    // Only 1×1 keeps the UX oval. A round middle icon is a capsule, but
    // 2×2 always uses the G2 profile with a radius based on one icon.
    fun contourFor(w: Int, h: Int) = when {
        w > 1 && h > 1 -> DeskContour.Smooth
        corner == 2 -> DeskContour.Round
        corner == 1 && w == 1 && h == 1 -> DeskContour.Oval
        else -> DeskContour.Smooth
    }

    fun radiusFor(w: Int, h: Int): Float = iconDp * when {
        w > 1 && h > 1 || corner == 2 -> .5f
        corner == 1 -> if (w == 1 && h == 1) .445f else .5f
        else -> 20f / 56f
    }

    private val fontBase get() = fontSizes[defaultFontIndex]
    private val fontStop get() = fontIndex.coerceIn(fontSizes.indices)
    private val fontStep get() = fontSizes[fontStop]
    private val fontInsetPx get() = if (columns == 5) 3 else 0

    // Label the design stops before the device-specific pixel rounding.
    val nameDp: Int get() = ((fontBase - fontInsetPx) * fontStep / (fontBase * fontReferenceDensity)).roundToInt()

    fun namePx(density: Float): Int {
        // OplusDisplayOption and IconParam round the base, subtract the five-column
        // correction in physical pixels, then truncate the scaled text size.
        val base = (fontBase / fontReferenceDensity * density).roundToInt() - fontInsetPx
        // At mdpi a five-column grid has only 9 base pixels. Keep adjacent
        // stops at least one pixel apart when truncation would merge them.
        val scaled = base * fontStep / fontBase
        return if (fontStop > defaultFontIndex) maxOf(scaled, base + fontStop - defaultFontIndex)
            else scaled.coerceAtLeast(1)
    }
}

internal fun deskMarginDp(columns: Int, hidden: Boolean = false) = when (columns) {
    3 -> 30
    5 -> if (hidden) 15 else 10
    else -> 16
}

/** Narrow freeform windows may need fewer columns. Never change the saved preference. */
internal fun deskColumns(widthDp: Float, wanted: Int, hidden: Boolean = false): Int {
    for (count in wanted.coerceIn(3, 5) downTo 3) {
        if (widthDp >= deskMarginDp(count, hidden) * 2 + count * 60) return count
    }
    return 2
}

/** SizeSpacingConfig uses the two-cell background insets, not the single icon margins. */
internal fun deskGeometry(
    columns: Int, width: Int, density: Float, style: DeskStyle, labelHeight: Int,
    labelGap: Int, rtl: Boolean, compactChinese: Boolean = false,
): DeskMetrics {
    // During freeform resize the available width can briefly be smaller than the margins.
    val cell = (width / columns).coerceAtLeast(1).toFloat()
    val side = (style.iconDp * density).toInt().toFloat()
        .coerceAtMost((cell - 4f * density).coerceAtLeast(1f))
    val text = if (style.hideLabels) 0 else labelHeight
    val gap = if (style.hideLabels) 0 else labelGap
    val minInset = (6f * density).roundToInt()
    // The scrolling page uses the phone profiles 3×5, 4×6 and 5×7. Its height
    // is not capped by the launcher's dock or by a fixed number of screen rows.
    val extra = when {
        columns == 3 -> 10
        style.hideLabels && columns >= 4 -> 0
        else -> 8
    }
    val padding = if (columns != 5) 7 else if (compactChinese) 6 else 4
    val pitch = maxOf(cell + (extra * density).roundToInt(),
        side + text + gap + 2 * (padding * density).roundToInt())
    val factor = if (columns == 5 && !style.hideLabels) .6f else .5f
    val top = ((pitch - side - text - gap) * factor).toInt().coerceAtLeast(0)
    val bottom = maxOf(text.toFloat(), pitch - top - side)
    val inset = (cell - (pitch * 2 - top - bottom) / 2f).roundToInt().coerceAtLeast(minInset)
        .coerceAtMost(((cell - side) / 2f).toInt().coerceAtLeast(0))
    return DeskMetrics(columns, androidx.compose.ui.geometry.Size(cell, pitch), side, top.toFloat(),
        rtl, w2 = (2 * cell - inset * 2).roundToInt().toFloat(), labelReach = (gap + 2 * text).toFloat())
}
