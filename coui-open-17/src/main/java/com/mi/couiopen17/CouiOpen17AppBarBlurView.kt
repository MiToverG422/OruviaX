// Adapted from MiToverG422/ONextBox (ee2d691), ui/common/ColorOsAppBarBlurView.kt
package com.mi.couiopen17

import android.annotation.SuppressLint
import android.content.Context

/** App-bar gradient blur with compositor background blur and theme tint. */
@SuppressLint("NewApi")
internal class CouiOpen17AppBarBlurView(
    context: Context,
    session: CouiOpen17RenderSession,
    darkTheme: Boolean,
    baseColor: Int,
) : ChromeNativeView(context, session) {
    private var darkTheme = darkTheme
    private var baseColor = baseColor

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        background = CouiOpen17AppBarGradientDrawable(baseColor, darkTheme)
    }

    fun updateAppearance(darkTheme: Boolean, baseColor: Int, blurFactor: Float) {
        materialAlpha = blurFactor.coerceIn(0f, 1f)
        if (this.darkTheme != darkTheme || this.baseColor != baseColor) {
            this.darkTheme = darkTheme
            this.baseColor = baseColor
            background = CouiOpen17AppBarGradientDrawable(baseColor, darkTheme)
        }
    }

    override fun install(material: ChromeNativeMaterial) {
        material.gradient()
    }
}
