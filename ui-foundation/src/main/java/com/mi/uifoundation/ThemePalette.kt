package com.mi.uifoundation

import com.mi.uifoundation.color2026.dynamiccolor.ColorSpec.SpecVersion
import com.mi.uifoundation.color2026.dynamiccolor.ColorSpecs
import com.mi.uifoundation.color2026.dynamiccolor.DynamicScheme
import com.mi.uifoundation.color2026.dynamiccolor.Variant
import com.mi.uifoundation.color2026.hct.Hct
import com.mi.uifoundation.color2026.scheme.SchemeCmf
import java.util.Optional

/** The first nine indices are also used by existing COUI preferences. */
enum class ThemePalette(private val variant: Variant, val supports2025: Boolean = false) {
    TonalSpot(Variant.TONAL_SPOT, true),
    Neutral(Variant.NEUTRAL, true),
    Vibrant(Variant.VIBRANT, true),
    Expressive(Variant.EXPRESSIVE, true),
    Rainbow(Variant.RAINBOW),
    FruitSalad(Variant.FRUIT_SALAD),
    Monochrome(Variant.MONOCHROME),
    Fidelity(Variant.FIDELITY),
    Content(Variant.CONTENT),
    CMF(Variant.CMF);

    companion object {
        val classic = entries.filter { it != CMF }
        private val phone2025 = entries.filter { it.supports2025 }

        fun choices(year: Int): List<ThemePalette> = when (year) {
            2021 -> classic
            2025 -> phone2025
            else -> entries
        }
    }

    fun scheme(argb: Int, dark: Boolean, year: Int): DynamicScheme {
        val source = Hct.fromInt(argb)
        val platform = DynamicScheme.Platform.PHONE
        val version = when (year) {
            2021 -> SpecVersion.SPEC_2021
            2025 -> SpecVersion.SPEC_2025
            else -> SpecVersion.SPEC_2026
        }
        val cmf = if (version == SpecVersion.SPEC_2026) SchemeCmf(source, dark, 0.0) else null
        if (cmf != null && this == CMF) return cmf

        // The bundled 2026 engine only defines role tones for CMF. Supplying the palette
        // variant as the scheme variant would silently select 2025 or 2021 instead.
        val family = if (this in choices(year)) variant else Variant.TONAL_SPOT
        return with(ColorSpecs.get(version)) {
            DynamicScheme(
                source, cmf?.variant ?: family, dark, 0.0, platform, version,
                getPrimaryPalette(family, source, dark, platform, 0.0),
                getSecondaryPalette(family, source, dark, platform, 0.0),
                getTertiaryPalette(family, source, dark, platform, 0.0),
                getNeutralPalette(family, source, dark, platform, 0.0),
                getNeutralVariantPalette(family, source, dark, platform, 0.0),
                if (cmf != null) Optional.of(cmf.errorPalette)
                else getErrorPalette(family, source, dark, platform, 0.0),
            )
        }
    }
}
