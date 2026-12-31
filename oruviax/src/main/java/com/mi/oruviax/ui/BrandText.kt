package com.mi.oruviax.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mi.oruviax.R

private val BrandFont = FontFamily(Font(R.font.opsans_en_regular))

/** Stroked type for the large version digits in the software update artwork. */
@Composable
internal fun BrandText(
    word: String, color: Color, size: TextUnit,
    weight: FontWeight = FontWeight.ExtraBold, lineHeight: TextUnit = 38.sp, strokeWidth: Dp = .6.dp,
) {
    val style = TextStyle(color, size, weight, fontFamily = BrandFont, lineHeight = lineHeight)
    val outline = Stroke(width = with(LocalDensity.current) { strokeWidth.toPx() })
    Box {
        // Only the fill should be announced by accessibility services.
        BasicText(word, Modifier.clearAndSetSemantics { }, style.copy(drawStyle = outline),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicText(word, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
