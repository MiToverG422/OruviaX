// Adapted from MiToverG422/ONextBox (ee2d691), ui/common/ColorOsToolbarGlass.kt
package com.mi.couiopen17

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView

internal fun chromeBarColor(dark: Boolean) = if (dark) Color(0xFF1E1E1E) else Color(0xFFFAFAFA)

internal fun chromePanelColor(
    surface: ChromeSurface, dark: Boolean, toolbar: CouiOpen17ToolbarMaterial,
) = if (surface == ChromeSurface.ToolbarButton && toolbar == CouiOpen17ToolbarMaterial.Immersive) {
    Color(0x4DBABABA)
} else chromeBarColor(dark)

/** Transition for foreground content only. Keep the window-sampling glass and light outside. */
val LocalCouiOpen17ChromeForeground = compositionLocalOf<Modifier> { Modifier }

/** Visibility of the host's external shadow and caustic during a page transition. */
val LocalCouiOpen17ChromeShadowProgress = compositionLocalOf<(() -> Float)?> { null }

internal fun ChromeBlend.blendMode() = when (this) {
    ChromeBlend.ColorDodge -> BlurBlendMode.ColorDodge
    ChromeBlend.Luminosity -> BlurBlendMode.Luminosity
    ChromeBlend.Overlay -> BlurBlendMode.Overlay
    ChromeBlend.SrcOver -> BlurBlendMode.SrcOver
}

private fun ChromeGlass.tints() = BlurColors(listOf(
    BlendColorEntry(Color(first), firstMode.blendMode()),
    BlendColorEntry(Color(second), secondMode.blendMode()),
))

/** Only the material changes renderer. Motion, spotlight, content and hit boxes stay mounted. */
@Composable
internal fun ChromeGlassSurface(
    surface: ChromeSurface,
    dark: Boolean,
    modifier: Modifier,
    toolbar: CouiOpen17ToolbarMaterial = CouiOpen17ToolbarMaterial.Default,
    searchSlot: SearchMaterialLink.Slot? = null,
    shadowProgress: Float = 1f,
    searchRadiusPx: Float? = null,
) {
    val session = LocalCouiOpen17Render.current
    val effects = LocalCouiOpen17Effects.current
    val density = LocalDensity.current.density
    val panel = chromePanelColor(surface, dark, toolbar)
    val outline = effects.outline
    val caustic = effects.caustic
    // The search field also controls its own lift as it pins. Keep that
    // fraction and the host fade independent of the glass sampler and stroke.
    val visibility = LocalCouiOpen17ChromeShadowProgress.current?.invoke()?.coerceIn(0f, 1f) ?: 1f
    val lift = shadowProgress * visibility
    val source = if (surface == ChromeSurface.SearchCapsule) LocalButtonBackdrop.current else LocalBottomBarBackdrop.current
    if (session.native) {
        // On .301 HWUI suppresses the outside caustic while an ancestor is
        // translucent, then shows it at full strength on the first opaque frame.
        // Keep the live window glass. Draw just its light using the same kernel
        // over the page during the fade, with only one light owner per frame.
        val light = if (visibility < 1f && caustic && source != null) rememberChromeCaustic() else null
        val frame = ChromeShadowFrame(lift, visibility, lightDrawnInContent = light != null)
        val material = if (source != null && light != null) {
            val solid = if (!effects.backgroundBlur && surface != ChromeSurface.FloatingBar) CouiOpen17Theme.surface else null
            modifier.chromeCaustic(source, light, surface, dark, solid, shadowProgress)
        } else modifier
        key(session, session.generation, surface, outline, effects.backgroundBlur, searchSlot) {
            AndroidView(
                factory = {
                    ChromeNativeGlassView(it, session, surface, dark, outline, toolbar, caustic,
                        effects.backgroundBlur, searchSlot, frame, searchRadiusPx)
                },
                update = { it.updateAppearance(dark, toolbar, caustic, frame, searchRadiusPx) },
                modifier = material,
            )
        }
        return
    }

    // The search host supplies the sibling behind the editor: the composited
    // header when pinned, or a separate page background for an inline field.
    val backdrop = source.takeIf { effects.backgroundBlur }
    val floating = surface == ChromeSurface.FloatingBar
    val immersive = toolbar == CouiOpen17ToolbarMaterial.Immersive
    // The material recipe is a property of the host, independent of its blur switch.
    val frame = if (outline && LocalView.current.isHardwareAccelerated) {
        remember(surface, dark, density, immersive) {
            try {
                ChromeFrameworkEdge(surface.capsule, density, surface.stroke(dark, false, immersive))
            } catch (error: IllegalArgumentException) {
                android.util.Log.w("CouiOpen17Chrome", "Using the Drawable edge fallback", error)
                null
            }
        }
    } else null
    val shader = if (caustic && source != null) rememberChromeCaustic() else null
    val hasLight = shader != null
    val outer = if (source != null && shader != null) {
        // Without the gradient layer, the scaffold paints an opaque toolbar above the page.
        val solid = if (!floating && backdrop == null) CouiOpen17Theme.surface else null
        Modifier.chromeCaustic(source, shader, surface, dark, solid, lift)
    } else Modifier
    Box(modifier.then(outer)) {
        if (backdrop != null) {
            val glass = remember(surface, dark, toolbar, searchRadiusPx) {
                chromeGlass(surface, dark, toolbar, searchRadiusPx)
            }
            // Put the first-frame fallback inside the same layer. Applying a second,
            // unfiltered shape underneath would leave its rim at partially covered pixels.
            Box(Modifier.matchParentSize().textureBlur(
                backdrop = backdrop,
                shape = CircleShape,
                blurRadius = glass.radiusPx / density,
                colors = remember(surface, dark, toolbar) { glass.tints() },
                base = panel,
                finish = frame?.let { it::effect },
            ))
        } else if (frame != null) {
            Box(Modifier.matchParentSize().graphicsLayer {
                renderEffect = frame.effect(size.width, size.height)
            }.background(panel))
        }
        // The AndroidView still casts the ordinary shadow. Never draw a second rim.
        val drawableEdge = outline && frame == null
        val hasMaterial = backdrop != null || frame != null
        key(surface, immersive, drawableEdge, hasMaterial, density, hasLight) {
            AndroidView(
                factory = {
                    ChromeBuiltinMaterialView(
                        it, surface, dark, panel.toArgb(), drawableEdge,
                        immersive = immersive,
                        materialProvided = hasMaterial, density = density, caustic = hasLight,
                    )
                },
                update = { it.updateAppearance(dark, panel.toArgb(), lift, visibility) },
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}
