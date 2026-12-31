package com.mi.couiopen17

// COUIButtonBarLayout forces all button effects off with its window blur.
// Standalone progress buttons instead consume the independent touch flag.
internal fun CouiOpen17Effects.buttonSpotlight(inPanel: Boolean): Boolean =
    spotlight && (!inPanel || backgroundBlur)

// COUIButton applies the framework stroke independently of the background filter.
// The dialog bar always paints over its panel with the separate drawable presets.
internal fun CouiOpen17Effects.usesNativeButtonMaterial(inPanel: Boolean): Boolean =
    !inPanel && (backgroundBlur || outline)

/**
 * DialogShadowEdgeParams + COUIMaterialStrokeEffect. Width is in dp. The native
 * view and the drawable use distinct CONTENT_CAPSULE presets (1/2 versus 4/5).
 */
internal data class DialogStroke(
    val widthDp: Float,
    val alpha: Float,
    val fadeIn: Float,
    val fadeOut: Float = 0f,
    val fadeScale: Float = 1f,
)

internal fun dialogPanelStroke(dark: Boolean): DialogStroke =
    if (dark) DialogStroke(2f, .3f, .03f) else DialogStroke(4f, .6f, .4f)

internal fun dialogButtonStroke(primary: Boolean, dark: Boolean, enabled: Boolean, native: Boolean): DialogStroke {
    if (native) return when {
        primary && dark -> if (enabled) DialogStroke(2.8f, .26f, .08f, 1f, .8f)
            else DialogStroke(2.8f, .18f, .024f, .3f, .8f)
        primary -> if (enabled) DialogStroke(2.8f, .30f, .10f, 1f) else DialogStroke(2.8f, .12f, .03f, .3f)
        enabled -> DialogStroke(2.8f, .50f, if (dark) .05f else .10f, 1f)
        else -> DialogStroke(2.8f, .15f, if (dark) .015f else .03f, .3f)
    }
    return when {
        primary && dark -> if (enabled) DialogStroke(2.5f, .25f, .10f) else DialogStroke(2.5f, .05f, .06f)
        primary -> DialogStroke(2.5f, .30f, if (enabled) .10f else .04f)
        dark -> DialogStroke(3f, if (enabled) .10f else .03f, .01f)
        else -> DialogStroke(3f, if (enabled) .80f else .24f, .05f)
    }
}

// GradientStrokeStyleMapper scales starts AND lengths before making end points.
// Applying a 2 px minimum here would thicken both edges on lower density screens.
internal fun DialogStroke.edgeArray(panel: Boolean, density: Float, w: Float, h: Float): FloatArray {
    val step = widthDp * density / if (panel) 10f else 8f
    val perimeter = 2f * (w + h)
    return floatArrayOf(
        1f, 1f, 1f, 2f * step, widthDp * density, 2f * step, (if (panel) 4f else 5f) * step,
        .7f * alpha, (if (panel) .6f else 1f) * alpha,
        (w - if (panel) 312f else 200f) / perimeter, (w + if (panel) 248f else 200f) / perimeter,
        (w - if (panel) 200f else 250f) / perimeter, (w + if (panel) 200f else 100f) / perimeter,
        0f, 4f, .8f,
    )
}

internal data class DialogButtonBlur(val radiusPx: Float, val base: Int, val overlay: Int)

internal fun dialogButtonBlur(primary: Boolean, dark: Boolean, enabled: Boolean, accent: Int): DialogButtonBlur {
    if (!primary) return DialogButtonBlur(25f, if (dark) 0x33FFFFFF else 0xCCFFFFFF.toInt(), 0x00FFFFFF)
    val alpha = when {
        !enabled -> 77
        dark -> 230
        else -> 229
    }
    return DialogButtonBlur(10f, (accent and 0x00FFFFFF) or (alpha shl 24),
        if (dark || !enabled) 0x19FFFFFF else 0x00FFFFFF)
}

/**
 * COUIAlertDialogBottomButtonSecondary has drawableMaterialEffect=true. Its
 * material sits on the blurred panel, without a second view blur. COUIButton
 * enables an external caustic only at explicit shadow levels 6/7, not default -1.
 */
internal fun dialogButtonFill(primary: Boolean, dark: Boolean, enabled: Boolean, accent: Int,
                             inPanel: Boolean, blur: Boolean): Int {
    val container8 = if (dark) 0x1AFFFFFF else 0x14000000
    return when {
        primary && !enabled -> (accent and 0x00FFFFFF) or 0x4D000000
        primary -> accent
        !enabled -> container8
        inPanel && blur -> if (dark) 0x33FFFFFF else 0xA6FFFFFF.toInt()
        inPanel -> container8
        blur -> if (dark) 0x33FFFFFF else 0xCCFFFFFF.toInt()
        // AndroidX ColorUtils truncates (26 * 255 + 229 * 30) / 255 to 52
        // when compositing couiColorContainer8 over the elevated dark background.
        dark -> 0xFF343434.toInt()
        else -> 0xFFEBEBEB.toInt()
    }
}
