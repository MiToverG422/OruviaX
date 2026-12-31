package com.mi.couiopen17

import kotlin.math.roundToInt

/** Toolbar presets 0, 1 and 2, plus the bottom-bar glass used by ONextBox search. */
enum class CouiOpen17ToolbarMaterial { Default, Immersive, Blurred, BottomBar }

internal enum class ChromeSurface { ToolbarButton, FloatingBar, SearchCapsule }

internal const val BottomBarBlurPx = 25f

internal val ChromeSurface.capsule: Boolean
    get() = this == ChromeSurface.FloatingBar || this == ChromeSurface.SearchCapsule
internal enum class ChromeBlend { ColorDodge, Luminosity, SrcOver, Overlay }

internal data class ChromeGlass(
    val radiusPx: Float,
    val first: Int,
    val firstMode: ChromeBlend,
    val second: Int,
    val secondMode: ChromeBlend,
)

internal fun chromeGlass(
    surface: ChromeSurface,
    dark: Boolean,
    toolbar: CouiOpen17ToolbarMaterial = CouiOpen17ToolbarMaterial.Default,
    searchRadiusPx: Float? = null,
): ChromeGlass {
    if (toolbar == CouiOpen17ToolbarMaterial.BottomBar ||
        surface == ChromeSurface.FloatingBar
    ) {
        val radius = if (surface == ChromeSurface.SearchCapsule && searchRadiusPx != null) {
            searchRadiusPx.coerceIn(0f, BottomBarBlurPx)
        } else BottomBarBlurPx
        return if (dark) {
            ChromeGlass(radius, 0x80666666.toInt(), ChromeBlend.Overlay, 0xB3262626.toInt(), ChromeBlend.Luminosity)
        } else {
            ChromeGlass(radius, 0xB3666666.toInt(), ChromeBlend.ColorDodge, 0x99F5F5F5.toInt(), ChromeBlend.Luminosity)
        }
    }
    if (toolbar == CouiOpen17ToolbarMaterial.Immersive) {
        return ChromeGlass(25f, 0x1A6E6E6E, ChromeBlend.ColorDodge, 0x24F1F1F1, ChromeBlend.Luminosity)
    }
    val radius = if (toolbar == CouiOpen17ToolbarMaterial.Blurred) 20f else 0f
    return if (dark) {
        ChromeGlass(radius, 0xCC262626.toInt(), ChromeBlend.SrcOver, 0xB37F7F7F.toInt(), ChromeBlend.Overlay)
    } else {
        ChromeGlass(radius, 0x66333333, ChromeBlend.ColorDodge, 0x99F5F5F5.toInt(), ChromeBlend.Luminosity)
    }
}

internal data class ChromeStroke(
    val widthDp: Float, val alpha: Float, val fadeIn: Float, val fadeOut: Float, val fadeScale: Float = 1f,
)

/** COUIMaterialStrokeEffect. The drawable and compositor branches have different style IDs. */
internal fun chromeStroke(
    floating: Boolean, dark: Boolean, drawable: Boolean, immersive: Boolean,
): ChromeStroke = when {
    floating && drawable -> ChromeStroke(2f, if (dark) .15f else .8f, if (dark) .01f else .1f, 0f) // CAPSULE_12
    floating -> ChromeStroke(2.5f, if (dark) .8f else .25f, if (dark) .03f else .1f, 1f) // CAPSULE_3
    immersive && drawable -> ChromeStroke(2.5f, .28f, .01f, 0f) // CIRCLE_5
    immersive -> ChromeStroke(2f, .5f, .01f, 1f, 1.15f) // CIRCLE_3
    drawable -> ChromeStroke(1.8f, if (dark) .15f else .8f, if (dark) .01f else .1f, 0f) // CIRCLE_4
    else -> ChromeStroke(1.9f, if (dark) .6f else .2f, if (dark) .1f else .15f, 1f) // CIRCLE_1
}

// Search keeps CAPSULE_1 / in-window CAPSULE_8 regardless of its glass preset.
internal fun ChromeSurface.stroke(dark: Boolean, drawable: Boolean, immersive: Boolean): ChromeStroke =
    when {
        this != ChromeSurface.SearchCapsule -> chromeStroke(this == ChromeSurface.FloatingBar, dark, drawable, immersive)
        drawable -> ChromeStroke(1.8f, if (dark) .15f else .8f, if (dark) .01f else .1f, 0f)
        else -> ChromeStroke(2.2f, if (dark) .6f else .2f, if (dark) .01f else .1f, 1f, if (dark) 1f else 1.15f)
    }

/** The search lift can vary independently of the visibility of the entire workspace. */
internal data class ChromeShadowFrame(
    val lift: Float = 1f,
    val visibility: Float = 1f,
    val lightDrawnInContent: Boolean = false,
)

internal data class ChromeShadow(
    val elevationPx: Float,
    val blackAlpha: Int,
    val lightY: Float,
    val lightRadius: Float,
    val bottomOffsetPx: Int,
    val sdfPx: Float,
    val whiteAlpha: Int,
    val lightZ: Float = 0f,
) {
    // COUIMaterialEffect.clearCausticShadow sends zero, including all RGB bits.
    val causticColor: Int get() = if (whiteAlpha == 0) 0 else (whiteAlpha shl 24) or 0xFFFFFF

    // ShadowUtils scales elevation, while COUISearchBar truncates the caustic alpha.
    // Neither the opacity of the glass nor the stroke is part of this transition.
    // A host disappearing with the workspace must fade the contact shadow
    // too. Z alone leaves a fully dark rim down to the last nonzero elevation.
    fun atProgress(lift: Float): ChromeShadow = atProgress(ChromeShadowFrame(lift))

    fun atProgress(frame: ChromeShadowFrame): ChromeShadow =
        if (frame.lift == 1f && frame.visibility == 1f && !frame.lightDrawnInContent) this else copy(
            elevationPx = elevationPx * frame.lift,
            blackAlpha = (blackAlpha * frame.visibility).toInt(),
            whiteAlpha = if (frame.lightDrawnInContent) 0 else (whiteAlpha * frame.lift).toInt(),
        )
}

/** COUICausticShadowEffect defaults shared by the OPlus call and the built-in shader. */
internal object ChromeCausticSpec {
    const val ShapeExponent = .6f
    const val PowerWeight = .6f
    const val VerticalExponent = 18f
    const val LuminanceThreshold = .45f
    const val LuminanceIntensity = .6f
}

internal data class ChromeFallbackShadow(val elevationPx: Float, val spotColor: Int)

/** ShadowUtils.setElevationToViewFromLower only overrides the spot color. */
internal fun chromeFallbackShadow(floating: Boolean, density: Float): ChromeFallbackShadow =
    if (floating) ChromeFallbackShadow((12f * density).toInt().toFloat(), 0x8A000000.toInt())
    else ChromeFallbackShadow(0f, 0)

/**
 * Settings 17.0.2.301 ShadowUtils. Elevations belong to the corresponding OPlus light
 * geometry, especially the 100/350 dp presets. Never use them as stock View elevations.
 * COUISearchBar and the floating bar use getDimensionPixelOffset for caustic
 * layout. The round toolbar buttons use getDimensionPixelSize instead.
 */
internal fun chromeShadow(
    floating: Boolean, dark: Boolean, density: Float, caustic: Boolean = true,
    search: Boolean = false,
): ChromeShadow {
    fun size(dp: Float) = (dp * density).roundToInt().toFloat()
    fun layoutPx(dp: Float) = if (floating || search) (dp * density).toInt() else (dp * density).roundToInt()
    if (!caustic) {
        // Ordinary outer shadows: toolbar 5 (LV3_A), floating bar 2 (LV3_B).
        return if (floating) {
            ChromeShadow(size(350f), if (dark) 120 else 40, -size(160f), size(2000f),
                0, 0f, 0, lightZ = size(10000f))
        } else {
            ChromeShadow(size(100f), if (dark) 68 else 34, -size(if (dark) 240f else 200f), size(2000f),
                0, 0f, 0, lightZ = size(10000f))
        }
    }
    // Caustic upper (6) and down (7) retain a black shadow under the white light.
    return if (floating) {
        ChromeShadow(size(24f), 45, -size(320f), size(1600f),
            layoutPx(4.899994f), layoutPx(10.399994f).toFloat(), 66)
    } else {
        ChromeShadow(size(16f), 30, -size(160f), size(800f),
            layoutPx(4.899994f), layoutPx(9.22998f).toFloat(), if (dark) 51 else 46)
    }
}
