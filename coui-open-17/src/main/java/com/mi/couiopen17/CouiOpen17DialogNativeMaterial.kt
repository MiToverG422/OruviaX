// Button parameters adapted from MiToverG422/ONextBox (ee2d691), ColorOsDialogMaterialView.
package com.mi.couiopen17

import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.view.View
import java.lang.reflect.Method
import kotlin.math.min

/** A setter can mutate the RenderNode before returning false or throwing. */
internal class DialogMaterialCleanup {
    private val actions = mutableListOf<() -> Unit>()

    fun register(undo: () -> Unit) {
        actions.add(undo)
    }

    fun clear(): Boolean {
        var released = true
        for (undo in actions.asReversed()) {
            if (runCatching { undo() }.isFailure) released = false
        }
        actions.clear()
        return released
    }
}

internal fun updateDialogButtonCorner(view: View, radius: Float) {
    val api = chromeApi
    api.setCorner.invokeOplus(null, view, api.createCorner.newInstance(radius, 1f))
}

internal fun installDialogButtonMaterial(
    view: View,
    primary: Boolean,
    dark: Boolean,
    accent: Int,
    density: Float,
    outline: Boolean,
    cleanup: DialogMaterialCleanup,
    enabled: Boolean = true,
    backgroundBlur: Boolean = true,
) {
    val api = chromeApi
    if (backgroundBlur) {
        val recipe = dialogButtonBlur(primary, dark, enabled, accent)
        val radius = recipe.radiusPx
        val blur = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.MIRROR)
        val first = RenderEffect.createColorFilterEffect(BlendModeColorFilter(recipe.base, BlendMode.SRC_OVER), blur)
        val effect = RenderEffect.createColorFilterEffect(
            BlendModeColorFilter(
                recipe.overlay,
                if (primary) BlendMode.OVERLAY else BlendMode.SRC_OVER,
            ), first,
        )
        cleanup.register { api.background.invokeOplus(null, null, view) }
        api.background.invokeOplus(null, effect, view)
    }
    if (!outline) return

    fun setParameter(setter: Method, value: Any) {
        cleanup.register { setter.invokeOplus(null, view, null) }
        setter.invokeOplus(null, view, value)
    }
    val stroke = dialogButtonStroke(primary, dark, enabled, native = true)
    cleanup.register { api.setCorner.invokeOplus(null, view, null) }
    updateDialogButtonCorner(view, min(view.width, view.height) / 2f)
    setParameter(api.setEdge, api.createEdge.newInstance(1, stroke.widthDp * density, stroke.alpha, 0f))
    setParameter(api.setShadow, api.createShadow.newInstance(1, stroke.fadeScale, stroke.fadeIn, stroke.fadeOut))
}

/** Use the same effects as a live button, with a clean RenderNode before each variant. */
internal fun verifyCouiOpen17DialogButtons(view: View, darkTheme: Boolean): Boolean {
    if (!validRenderWindow(view) || view.width <= 0 || view.height <= 0) return false
    return verifyDialogButtonVariants { primary, cleanup ->
        installDialogButtonMaterial(
            view, primary, darkTheme, Color.BLUE, view.resources.displayMetrics.density,
            outline = true, cleanup = cleanup,
        )
    }
}

internal fun verifyDialogButtonVariants(install: (Boolean, DialogMaterialCleanup) -> Unit): Boolean {
    for (primary in listOf(true, false)) {
        val cleanup = DialogMaterialCleanup()
        val released: Boolean
        try {
            install(primary, cleanup)
        } finally {
            released = cleanup.clear()
        }
        if (!released) return false
    }
    return true
}
