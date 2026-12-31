package com.mi.uifoundation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * Clips two aligned copies of [label] at the current progress, including in RTL layouts.
 * Use a transparent [track] when the button already draws its own background.
 */
@Composable
fun ProgressButtonContent(
    progress: (() -> Float)?,
    track: Color,
    minimumHeight: Dp = 48.dp,
    label: @Composable (remaining: Boolean) -> Unit,
) {
    val bounds = Modifier.fillMaxWidth().heightIn(min = minimumHeight)
    if (progress == null) {
        Box(bounds, contentAlignment = Alignment.Center) { label(false) }
        return
    }

    @Composable
    fun Layer(remaining: Boolean) {
        val modifier = if (remaining) bounds.clearAndSetSemantics { } else bounds
        Box(modifier.drawWithContent {
            val filled = size.width * progress()
            val rtl = layoutDirection == LayoutDirection.Rtl
            val split = if (rtl) size.width - filled else filled
            val leftSide = remaining == rtl
            clipRect(left = if (leftSide) 0f else split, right = if (leftSide) split else size.width) {
                if (remaining && track != Color.Transparent) drawRect(track)
                this@drawWithContent.drawContent()
            }
        }, contentAlignment = Alignment.Center) {
            label(remaining)
        }
    }

    Box {
        Layer(remaining = false)
        Layer(remaining = true)
    }
}
