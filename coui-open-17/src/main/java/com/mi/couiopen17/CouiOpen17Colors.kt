package com.mi.couiopen17

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.mi.uifoundation.ThemePalette

/** Optional host neutrals. Accent presets, system colors and Monet still supply the active controls. */
@Immutable
data class CouiOpen17Surfaces(
    val surface: Color,
    val card: Color,
    val onSurface: Color,
)

/** A control and its content always change state together. */
@Immutable
internal data class ControlInk(
    val track: Color,
    val content: Color,
    val inactiveTrack: Color,
    val inactiveContent: Color,
)

@Immutable
internal data class CouiOpen17Colors(
    val surface: Color,
    val surfaceContainer: Color,
    val background: Color,
    val onSurface: Color,
    val onBackground: Color,
    val onSurfaceSecondary: Color,
    val onBackgroundVariant: Color,
    val onSurfaceVariantSummary: Color,
    val onSurfaceVariantActions: Color,
    val onTertiaryContainer: Color,
    val dividerLine: Color,
    val windowDimming: Color,
    val active: ControlInk,
    val inactive: ControlInk,
    val disabledOnSecondaryVariant: Color,
    val disabledPrimarySlider: Color,
) {
    val onSurfaceContainer get() = onSurface
    val primary get() = active.track
    val onPrimary get() = active.content
    val disabledPrimary get() = active.inactiveTrack
    val disabledOnPrimary get() = active.inactiveContent
    val secondary get() = inactive.track
    val onSecondary get() = inactive.content
    val disabledSecondary get() = inactive.inactiveTrack
    val disabledOnSecondary get() = inactive.inactiveContent
}

internal fun CouiOpen17Colors.withSurfaces(neutrals: CouiOpen17Surfaces): CouiOpen17Colors {
    val (page, card, ink) = neutrals
    fun muted(alpha: Float) = ink.copy(alpha = alpha)
    // A bright accent can work as a switch fill but disappear in a small tab label.
    // Adjust only the text tint, once when the scheme changes.
    val contrastBases = listOf(page.luminance(), card.luminance())
    val accentText = (0..20).firstNotNullOfOrNull { step ->
        val tint = muted(step / 20f).compositeOver(primary)
        val tone = tint.luminance()
        tint.takeIf {
            contrastBases.all { base -> (maxOf(tone, base) + .05f) / (minOf(tone, base) + .05f) >= 4.5f }
        }
    } ?: ink
    return copy(
        surface = page,
        surfaceContainer = card,
        // Scaffolds, transition underlays and embedded Compose content share one canvas.
        background = page,
        onSurface = ink,
        onBackground = ink,
        onSurfaceSecondary = muted(.68f),
        onBackgroundVariant = muted(.68f),
        onSurfaceVariantSummary = muted(.62f),
        onSurfaceVariantActions = muted(.42f),
        onTertiaryContainer = accentText,
        dividerLine = muted(.12f),
        active = active.copy(content = if (primary.luminance() > .18f) Color.Black else Color.White),
        inactive = inactive.copy(
            track = muted(.18f).compositeOver(card),
            inactiveTrack = muted(.09f).compositeOver(card),
            inactiveContent = muted(.34f),
        ),
        disabledOnSecondaryVariant = muted(.34f),
        disabledPrimarySlider = muted(.1f).compositeOver(card),
    )
}

// C17 Settings .301 coui_color_label_* are translucent, including on elevated cards.
// Keep them as foreground paints instead of flattening against the page.
internal fun couiOpen17DefaultColors(dark: Boolean, accent: CouiOpen17Accent): CouiOpen17Colors {
    fun pair(day: Long, night: Long) = Color(if (dark) night else day)
    val label = pair(0xE6000000, 0xE6FFFFFF)
    val hint = pair(0x8A000000, 0x8AFFFFFF)
    val tertiary = pair(0x42000000, 0x4DFFFFFF)
    val ink = accent.primary
    return CouiOpen17Colors(
        surface = pair(0xFFF0F1F2, 0xFF000000),
        surfaceContainer = pair(0xFFFFFFFF, 0x1AFFFFFF),
        background = pair(0xFFFFFFFF, 0xFF1E1E1E),
        onBackground = label,
        onSurface = label,
        onSurfaceSecondary = hint,
        onBackgroundVariant = hint,
        onSurfaceVariantSummary = pair(0x66000000, 0x66FFFFFF),
        onSurfaceVariantActions = tertiary,
        onTertiaryContainer = accent.text,
        dividerLine = pair(0x1F000000, 0x33FFFFFF),
        windowDimming = pair(0x33000000, 0x99000000),
        active = ControlInk(
            track = ink,
            content = if (ink.luminance() > .30f) Color.Black else Color.White,
            inactiveTrack = ink.copy(alpha = .30f),
            inactiveContent = pair(0xFFFFFFFF, 0xFF404040),
        ),
        inactive = ControlInk(
            track = pair(0xFFE5E5E5, 0xFF757575),
            content = Color.White,
            inactiveTrack = pair(0xFFF2F2F2, 0x4D757575),
            inactiveContent = tertiary,
        ),
        disabledOnSecondaryVariant = tertiary,
        disabledPrimarySlider = pair(0xFFEBEBEB, 0xFF262626),
    )
}

/** Persisted indices are shared with the appearance page. Unsupported 2025 families
 * keep their 2021 palette. CMF and all nine alternate families are available in 2026. */
internal fun couiOpen17SeedColors(seed: Color, dark: Boolean, paletteIndex: Int, spec: Int): CouiOpen17Colors {
    val palette = if (spec == 2) ThemePalette.entries.getOrNull(paletteIndex) ?: ThemePalette.CMF
        else ThemePalette.classic.getOrNull(paletteIndex) ?: ThemePalette.TonalSpot
    val year = when {
        spec == 2 -> 2026
        spec == 1 && palette.supports2025 -> 2025
        else -> 2021
    }
    val scheme = palette.scheme(seed.toArgb(), dark, year)
    val canvas = Color(scheme.surface)
    val label = Color(scheme.onSurface)
    val tint = Color(scheme.primary)
    val outline = Color(scheme.outlineVariant)
    val variant = Color(scheme.onSurfaceVariant)

    // User-selected palettes keep disabled tracks opaque, even over an animated background.
    fun Color.at(alpha: Float, base: Color = canvas) = copy(alpha = alpha).compositeOver(base)
    fun state(track: Color, content: Color, opacity: Float, disabledInk: Color): ControlInk {
        val backdrop = track.at(opacity)
        return ControlInk(track, content, backdrop, disabledInk.at(.38f, backdrop))
    }
    val foreground = Color(scheme.onPrimary)
    val active = state(tint, foreground, .38f, foreground)
    return CouiOpen17Colors(
        surface = canvas,
        surfaceContainer = Color(scheme.surfaceContainer),
        background = Color(scheme.background),
        onSurface = label,
        onBackground = Color(scheme.onBackground),
        onSurfaceSecondary = label.at(.8f),
        onBackgroundVariant = tint,
        onSurfaceVariantSummary = variant,
        onSurfaceVariantActions = variant,
        onTertiaryContainer = Color(scheme.onTertiaryContainer),
        dividerLine = outline,
        windowDimming = Color.Black.copy(alpha = if (dark) .6f else .2f),
        active = active,
        inactive = state(outline, Color(scheme.outline), .5f, label),
        disabledOnSecondaryVariant = label.at(.38f, Color(scheme.surfaceContainerHigh).at(.6f)),
        disabledPrimarySlider = active.inactiveTrack,
    )
}
