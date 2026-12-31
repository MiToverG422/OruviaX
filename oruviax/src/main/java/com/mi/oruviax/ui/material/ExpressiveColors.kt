package com.mi.oruviax.ui.material

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.mi.oruviax.ui.Accent
import com.mi.oruviax.ui.LocalAppearance
import com.mi.uifoundation.ThemePalette
import com.mi.uifoundation.rememberSystemPaletteSeed

internal const val MaterialDefaultSeed = 0xFF2196F3L

@Composable
internal fun rememberExpressiveColors(dark: Boolean, accent: Accent): ColorScheme {
    val appearance = LocalAppearance.current
    val seed = when {
        accent != Accent.Default -> accent.tone
        !appearance.materialDynamic -> Color(appearance.materialSeed ?: MaterialDefaultSeed)
        // A system primary is already toned for the current mode. Reusing it as a
        // 2026 seed collapses the chroma differences between several families.
        appearance.materialSpec == 2026 -> rememberSystemPaletteSeed()
        else -> {
            val context = LocalContext.current
            remember(context, LocalConfiguration.current, dark) {
                if (dark) dynamicDarkColorScheme(context).primary else dynamicLightColorScheme(context).primary
            }
        }
    }
    val spec = appearance.materialSpec
    val palette = appearance.activeMaterialPalette
    return remember(seed, dark, spec, palette) { expressiveColors(seed, dark, spec, palette) }
}

// The live theme and the color tiles must use the same role mapping.
internal fun expressiveColors(
    seed: Color, dark: Boolean, spec: Int = 2026,
    palette: ThemePalette = if (spec == 2026) ThemePalette.CMF else ThemePalette.TonalSpot,
): ColorScheme {
    val scheme = palette.scheme(seed.toArgb(), dark, spec)
    return lightColorScheme(
        primary = Color(scheme.primary),
        onPrimary = Color(scheme.onPrimary),
        primaryContainer = Color(scheme.primaryContainer),
        onPrimaryContainer = Color(scheme.onPrimaryContainer),
        inversePrimary = Color(scheme.inversePrimary),
        secondary = Color(scheme.secondary),
        onSecondary = Color(scheme.onSecondary),
        secondaryContainer = Color(scheme.secondaryContainer),
        onSecondaryContainer = Color(scheme.onSecondaryContainer),
        tertiary = Color(scheme.tertiary),
        onTertiary = Color(scheme.onTertiary),
        tertiaryContainer = Color(scheme.tertiaryContainer),
        onTertiaryContainer = Color(scheme.onTertiaryContainer),
        background = Color(scheme.background),
        onBackground = Color(scheme.onBackground),
        surface = Color(scheme.surface),
        onSurface = Color(scheme.onSurface),
        surfaceTint = Color(scheme.surfaceTint),
        surfaceVariant = Color(scheme.surfaceVariant),
        onSurfaceVariant = Color(scheme.onSurfaceVariant),
        inverseSurface = Color(scheme.inverseSurface),
        inverseOnSurface = Color(scheme.inverseOnSurface),
        error = Color(scheme.error),
        onError = Color(scheme.onError),
        errorContainer = Color(scheme.errorContainer),
        onErrorContainer = Color(scheme.onErrorContainer),
        outline = Color(scheme.outline),
        outlineVariant = Color(scheme.outlineVariant),
        scrim = Color(scheme.scrim),
        surfaceBright = Color(scheme.surfaceBright),
        surfaceDim = Color(scheme.surfaceDim),
        surfaceContainer = Color(scheme.surfaceContainer),
        surfaceContainerHigh = Color(scheme.surfaceContainerHigh),
        surfaceContainerHighest = Color(scheme.surfaceContainerHighest),
        surfaceContainerLow = Color(scheme.surfaceContainerLow),
        surfaceContainerLowest = Color(scheme.surfaceContainerLowest),
        primaryFixed = Color(scheme.primaryFixed),
        primaryFixedDim = Color(scheme.primaryFixedDim),
        onPrimaryFixed = Color(scheme.onPrimaryFixed),
        onPrimaryFixedVariant = Color(scheme.onPrimaryFixedVariant),
        secondaryFixed = Color(scheme.secondaryFixed),
        secondaryFixedDim = Color(scheme.secondaryFixedDim),
        onSecondaryFixed = Color(scheme.onSecondaryFixed),
        onSecondaryFixedVariant = Color(scheme.onSecondaryFixedVariant),
        tertiaryFixed = Color(scheme.tertiaryFixed),
        tertiaryFixedDim = Color(scheme.tertiaryFixedDim),
        onTertiaryFixed = Color(scheme.onTertiaryFixed),
        onTertiaryFixedVariant = Color(scheme.onTertiaryFixedVariant),
    )
}
