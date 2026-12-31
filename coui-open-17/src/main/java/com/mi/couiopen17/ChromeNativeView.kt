package com.mi.couiopen17

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewOutlineProvider
import androidx.compose.ui.graphics.toArgb
import kotlin.math.min

/** Native Views are disposable surfaces only. Input and animated state live in Compose. */
internal abstract class ChromeNativeView(
    context: Context,
    private val session: CouiOpen17RenderSession,
) : View(context) {
    private var binding: ChromeNativeMaterial? = null

    init {
        // Leave no native tint, elevation or gradient visible before a successful bind.
        alpha = 0f
    }

    protected abstract fun install(material: ChromeNativeMaterial)

    protected var materialAlpha = 1f
        set(value) {
            field = value
            if (binding != null) alpha = value
        }

    final override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        bindWhenMeasured()
    }

    final override fun onDetachedFromWindow() {
        session.release(this)
        super.onDetachedFromWindow()
    }

    final override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        invalidateOutline()
        if (w <= 0 || h <= 0) {
            session.release(this)
            return
        }
        if (binding == null) bindWhenMeasured() else updateNative { updateCorner() }
    }

    private fun bindWhenMeasured() {
        if (!session.native || !isAttachedToWindow || width <= 0 || height <= 0 || binding != null) return
        session.bind(
            this, RenderCapability.CHROME,
            clear = {
                val old = binding
                binding = null
                alpha = 0f
                old?.clear()
            },
            install = {
                if (!validRenderWindow(this)) return@bind false
                val material = ChromeNativeMaterial(this)
                binding = material
                this@ChromeNativeView.install(material)
                alpha = materialAlpha
                true
            },
        )
    }

    protected fun updateNative(update: ChromeNativeMaterial.() -> Unit) {
        if (!session.native) return
        val material = binding ?: return
        try {
            // The host listens for blur policy changes. Check this actual ViewRoot too,
            // without querying WindowManager again on every scroll frame.
            if (!isAttachedToWindow || windowToken == null || !isHardwareAccelerated) {
                session.fail(RenderCapability.WINDOW, "chrome window unavailable")
                return
            }
            material.update()
        } catch (e: Exception) {
            session.fail(RenderCapability.CHROME, e.cause?.javaClass?.simpleName ?: e.message ?: "update failed")
        } catch (e: LinkageError) {
            session.fail(RenderCapability.CHROME, e.javaClass.simpleName)
        }
    }
}

internal class ChromeNativeGlassView(
    context: Context,
    session: CouiOpen17RenderSession,
    private val surface: ChromeSurface,
    private var dark: Boolean,
    private val outline: Boolean,
    private var toolbar: CouiOpen17ToolbarMaterial,
    private var caustic: Boolean = true,
    private val blur: Boolean = true,
    private val searchSlot: SearchMaterialLink.Slot? = null,
    private var shadowFrame: ChromeShadowFrame = ChromeShadowFrame(),
    private var searchRadiusPx: Float? = null,
) : ChromeNativeView(context, session) {
    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isForceDarkAllowed = false
        background = ColorDrawable(panelColor())
        clipToOutline = !surface.capsule || !blur
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, min(view.width, view.height) / 2f)
            }
        }
    }

    private fun panelColor(): Int =
        if (blur) Color.TRANSPARENT else chromePanelColor(surface, dark, toolbar).toArgb()

    override fun install(material: ChromeNativeMaterial) {
        material.glass(surface, dark, outline, toolbar, caustic, blur, shadowFrame, searchRadiusPx)
        if (blur && searchSlot != null) material.bindSearch(searchSlot)
    }

    fun updateAppearance(
        dark: Boolean, toolbar: CouiOpen17ToolbarMaterial, caustic: Boolean = this.caustic,
        shadowFrame: ChromeShadowFrame = this.shadowFrame,
        searchRadiusPx: Float? = this.searchRadiusPx,
    ) {
        val panelChanged = this.dark != dark || this.toolbar != toolbar
        if (!panelChanged && this.caustic == caustic && this.shadowFrame == shadowFrame &&
            this.searchRadiusPx == searchRadiusPx) return
        this.dark = dark
        this.toolbar = toolbar
        this.caustic = caustic
        this.shadowFrame = shadowFrame
        this.searchRadiusPx = searchRadiusPx
        if (!blur && panelChanged) setBackgroundColor(panelColor())
        updateNative { glass(surface, dark, outline, toolbar, caustic, blur, shadowFrame, searchRadiusPx) }
    }
}
