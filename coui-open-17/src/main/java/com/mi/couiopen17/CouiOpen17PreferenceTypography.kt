package com.mi.couiopen17

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.em
import kotlin.math.roundToInt

@Immutable
internal data class PreferenceTextStyles(
    val title: TextStyle,
    val summary: TextStyle,
    val category: TextStyle,
)

internal val LocalPreferenceTextStyles = staticCompositionLocalOf<PreferenceTextStyles?> { null }

@Composable
internal fun rememberPreferenceTextStyles(): PreferenceTextStyles {
    val density = LocalDensity.current
    val resolver = LocalFontFamilyResolver.current
    val normal = resolver.resolve(FontFamily.SansSerif, FontWeight.Normal).value as Typeface
    val medium = resolver.resolve(FontFamily.SansSerif, FontWeight.Medium).value as Typeface
    return remember(density, normal, medium) {
        preferenceTextStyles(density, normal, medium)
    }
}

// C17 Settings uses independent wrap_content TextViews for title and summary.
// Their outside font padding separates the two baselines. lineSpacingMultiplier
// scales the font's natural baseline advance, not the nominal sp size.
internal fun preferenceTextStyles(density: Density, normal: Typeface, medium: Typeface): PreferenceTextStyles {
    val paint = Paint()
    fun resolve(spec: TextStyle, weight: FontWeight): TextStyle = with(density) {
        val pixels = spec.fontSize.toPx().roundToInt().coerceAtLeast(1).toFloat()
        paint.typeface = if (weight == FontWeight.Medium) medium else normal
        paint.textSize = pixels
        val metrics = paint.fontMetricsInt
        val advance = (metrics.descent - metrics.ascent) * spec.lineHeight.value
        spec.copy(
            fontSize = pixels.toSp(),
            fontWeight = weight,
            fontFamily = FontFamily.SansSerif,
            platformStyle = PlatformTextStyle(includeFontPadding = true),
            // Place extra leading above subsequent lines. Top alignment adds it
            // below the final soft-wrapped line even with Android font padding.
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Bottom, LineHeightStyle.Trim.None),
            lineHeight = (advance / pixels).em,
        )
    }
    return PreferenceTextStyles(
        title = resolve(CouiOpen17Typography.headline1, FontWeight.Medium),
        summary = resolve(CouiOpen17Typography.preferenceBody, FontWeight.Normal),
        category = resolve(CouiOpen17Typography.preferenceCategory, FontWeight.Medium),
    )
}
