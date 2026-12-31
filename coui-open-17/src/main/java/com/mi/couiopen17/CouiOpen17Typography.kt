package com.mi.couiopen17

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** C17 Settings .301, coui_spacing_multiplier_* v35. Preference rows apply these
 * ratios to the active Android font metrics in preferenceTextStyles(). */
internal object CouiOpen17Typography {
    private fun type(sp: Int, spacing: Float, weight: FontWeight? = null) = TextStyle(
        fontSize = sp.sp,
        lineHeight = spacing.em,
        fontWeight = weight,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Top, LineHeightStyle.Trim.None),
    )

    val preferenceCategory = type(12, 1.143f)
    val preferenceBody = type(13, 1.1739f)
    val body2 = type(14, 1.2245f)
    val subtitle = type(14, 1.2245f, FontWeight.Bold)
    val headline1 = type(16, 1.158f)
    val body1 get() = headline1
    val main = type(17, 1.158f)
    val title3 = type(20, 1.1831f)
    // OruviaX keeps the compact large title requested for the three main pages.
    val title1 = type(32, 1.2322f)
}
