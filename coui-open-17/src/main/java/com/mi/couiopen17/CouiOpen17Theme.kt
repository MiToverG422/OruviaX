package com.mi.couiopen17

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme as darkMaterialColors
import androidx.compose.material3.lightColorScheme as lightMaterialColors
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mi.uifoundation.SmoothCornerShape
import com.mi.uifoundation.ThemePalette
import com.mi.uifoundation.rememberSystemPaletteSeed

data class CouiOpen17Effects(
    val backgroundBlur: Boolean = true,
    val outline: Boolean = true,
    val animationBlur: Boolean = true,
    // These are permissions. A control may independently hide its own edge or press light.
    val caustic: Boolean = outline,
    val spotlight: Boolean = backgroundBlur,
)

internal val LocalCouiOpen17Dark = compositionLocalOf { false }
val LocalCouiOpen17Effects = compositionLocalOf { CouiOpen17Effects() }
/** Opt-in opaque controls. Disabling blur alone must keep the standard COUI design. */
val LocalFlatControls = staticCompositionLocalOf { false }

/** Host-provided choices. The component library never reads application preferences. */
data class CouiOpen17Options(
    val smoother: Boolean = false,
    val accent: CouiOpen17AccentPreset = CouiOpen17AccentPreset.System,
    val overrideColor: Color = Color.Unspecified,
    val monet: Boolean = false,
    val seedColor: Int? = null,
    val paletteIndex: Int = 0,
    val colorSpec: Int = 0,
    val predictiveBack: Boolean = true,
    val surfaces: CouiOpen17Surfaces? = null,
    val switchHaptics: () -> Boolean = { true },
) {
    internal val shapedCards get() = !smoother
}

internal val LocalCouiOpen17Options = staticCompositionLocalOf { CouiOpen17Options() }
private val LocalCouiOpen17Colors = staticCompositionLocalOf {
    couiOpen17DefaultColors(dark = false, accent = CouiOpen17Accent(Color(0xFF0066FF)))
}

object CouiOpen17Theme {
    val paletteNames = ThemePalette.classic.map { it.name }
    val paletteNames2026 = ThemePalette.entries.map { it.name }
    internal val colorScheme: CouiOpen17Colors @Composable get() = LocalCouiOpen17Colors.current
    internal val textStyles = CouiOpen17Typography
    /** Translucent surfaces can have white RGB in either mode. */
    val isDark: Boolean @Composable get() = LocalCouiOpen17Dark.current
    val nativeContours: Boolean @Composable get() = LocalCouiOpen17Render.current.native
    val bodyLarge get() = textStyles.body1
    val bodyMedium get() = textStyles.body2
    val primary: Color @Composable get() = colorScheme.primary
    val accentText: Color @Composable get() = colorScheme.onTertiaryContainer
    val onPrimary: Color @Composable get() = colorScheme.onPrimary
    val background: Color @Composable get() = colorScheme.background
    val surface: Color @Composable get() = colorScheme.surface
    val onSurface: Color @Composable get() = colorScheme.onSurface
    val secondary: Color @Composable get() = colorScheme.onSurfaceVariantSummary
    val onSurfaceSecondary: Color @Composable get() = colorScheme.onSurfaceSecondary
    val card: Color @Composable get() = colorScheme.surfaceContainer
    val corner: Dp
        @Composable get() = when {
            LocalCouiOpen17Options.current.smoother || !LocalCouiOpen17Render.current.native -> 20.dp
            else -> 24.dp
        }
    val cardShape: Shape
        @Composable get() = cardShape(corner, preferenceGroup = true)

    @Composable
    internal fun cardShape(radius: Dp, preferenceGroup: Boolean): Shape {
        val options = LocalCouiOpen17Options.current
        if (!options.shapedCards) {
            return SmoothCornerShape(radius, blendToCircle = true)
        }
        val session = LocalCouiOpen17Render.current
        return CouiOpen17CardShape(radius, radius, preferenceGroup, session.takeIf { it.native })
    }
}

@Composable
fun CouiOpen17Theme(
    dark: Boolean,
    options: CouiOpen17Options = CouiOpen17Options(),
    effects: CouiOpen17Effects = LocalCouiOpen17Effects.current,
    content: @Composable () -> Unit,
) {
    val monet = options.monet && options.overrideColor == Color.Unspecified
    val seed = if (monet) options.seedColor?.let { Color(it) } ?: rememberSystemPaletteSeed() else null
    val tone = when {
        options.overrideColor != Color.Unspecified -> CouiOpen17Accent(options.overrideColor)
        monet -> null
        options.accent == CouiOpen17AccentPreset.System -> rememberSystemCouiOpen17Accent(dark)
        else -> options.accent.accent(dark)
    }
    val colors = remember(dark, tone, seed, options.colorSpec, options.paletteIndex, options.surfaces) {
        val base = if (seed == null) couiOpen17DefaultColors(dark, requireNotNull(tone))
        else couiOpen17SeedColors(seed, dark, options.paletteIndex, options.colorSpec)
        options.surfaces?.let { base.withSurfaces(it) } ?: base
    }
    val material = if (dark) darkMaterialColors() else lightMaterialColors()
    CompositionLocalProvider(
        LocalCouiOpen17Options provides if (monet == options.monet) options else options.copy(monet = monet),
        LocalPreferenceTextStyles provides rememberPreferenceTextStyles(),
        LocalCouiOpen17Dark provides dark,
        LocalCouiOpen17Effects provides effects,
    ) {
        MaterialTheme(
            colorScheme = material.copy(
                primary = colors.primary,
                background = colors.background,
                onBackground = colors.onBackground,
                surface = colors.surface,
                onSurface = colors.onSurface,
                onSurfaceVariant = colors.onSurfaceVariantSummary,
                surfaceContainer = options.surfaces?.card ?: material.surfaceContainer,
                onPrimary = if (options.surfaces != null) colors.onPrimary else material.onPrimary,
            ),
        ) {
            CouiOpen17Theme(colors) {
                CouiOpen17RenderHost(effects, dark, content)
            }
        }
    }
}

/** A dialog can change its scrim without recreating the app theme or overriding the user's seed. */
@Composable
internal fun CouiOpen17Theme(colors: CouiOpen17Colors, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalCouiOpen17Colors provides colors,
        LocalIndication provides rememberCouiOpen17Indication(),
        LocalOverscrollFactory provides CouiOpen17OverscrollFactory,
        content = content,
    )
}
