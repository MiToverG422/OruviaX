// Native gradient, glass and shadow parameters adapted from MiToverG422/ONextBox (ee2d691).
package com.mi.couiopen17

import android.annotation.SuppressLint
import android.graphics.BlendModeColorFilter
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.view.View
import android.view.ViewGroup
import kotlin.math.min

/** Shared by the window probe and bound native materials. Never resolve on the built-in path. */
internal class ChromeApi {
    private val v = View::class.java
    private val f = java.lang.Float.TYPE
    private val i = java.lang.Integer.TYPE
    private val b = java.lang.Boolean.TYPE
    private val util = Class.forName("com.oplus.view.material.OplusMaterialUtil")
    private val edge = Class.forName("com.oplus.view.material.OplusMaterialEdgeParams")
    private val corner = Class.forName("com.oplus.view.material.OplusMaterialCornerParams")
    private val shadow = Class.forName("com.oplus.view.material.OplusMaterialShadowParams")
    val background = Class.forName("com.oplus.view.OplusViewBackgroundRenderEffect")
        .getMethod("setBackgroundRenderEffect", RenderEffect::class.java, v)
    val createEdge = edge.getConstructor(i, f, f, f)
    val createCorner = corner.getConstructor(f, f)
    val createShadow = shadow.getConstructor(i, f, f, f)
    val setCorner = util.getMethod("setCornerParams", v, corner)
    val setEdge = util.getMethod("setEdgeParams", v, edge)
    val setShadow = util.getMethod("setShadowParams", v, shadow)

    // Button probes use the shared material methods above. Resolve chrome-only
    // methods during CHROME so a missing gradient is not reported as a button error.
    private val wrapper by lazy { Class.forName("com.oplus.view.OplusView") }
    val createGradient by lazy {
        Class.forName("com.oplus.graphics.OplusRenderEffect")
            .getMethod("createGradientBlurEffect", f, f, b, f, i, i, i)
    }
    val causticColor by lazy { util.getMethod("setOutlineCausticShadowColor", v, i) }
    val readCausticColor by lazy { util.getMethod("getOutlineCausticShadowColor", v) }
    val causticLayout by lazy { util.getMethod("setOutlineCausticShadowLayout", v, i, i, i, i) }
    val causticParams by lazy { util.getMethod("setOutlineCausticShadowParams", v, f, f, f, f, f, f) }
    val setShadowClip by lazy { wrapper.getMethod("setShadowClippingEnabled", v, b) }
    val readShadowClip by lazy { wrapper.getMethod("isShadowClippingEnabled", v) }
    val expand by lazy { wrapper.getMethod("setClipExpandSize", v, i, i, i, i) }
    val wrap by lazy { wrapper.getConstructor(v) }
    val light by lazy { wrapper.getMethod("setOverrideLightSourceGeometry", f, f, f, f, f) }
}

internal val chromeApi by lazy { ChromeApi() }

// Some RenderNode setters return "changed". Reapplying an unchanged floating-bar color
// on a theme switch must not invalidate the whole session. Check the actual state instead.
internal inline fun <T> setChromeProperty(name: String, value: T, read: () -> T, write: (T) -> Unit) {
    if (read() == value) return
    write(value)
    check(read() == value) { "OPlus ignored $name" }
}

/**
 * A toolbar and a bar can share several ancestors. Restore the original Android clip flags
 * only when the last owner leaves, and retain the larger expansion while a button needs it.
 */
private class ChromeClip(private val group: ViewGroup) {
    private val children = group.clipChildren
    private val padding = group.clipToPadding
    private val owners = mutableMapOf<View, Boolean>()

    fun set(owner: View, allSides: Boolean?) {
        if (allSides == null) owners.remove(owner) else owners[owner] = allSides
        if (owners.isEmpty()) clips.remove(group)
        group.clipChildren = children && owners.keys.none { it.parent === group }
        group.clipToPadding = padding && owners.isEmpty()
        val side = if (true in owners.values) 120 else 0
        val top = if (owners.isEmpty()) 0 else 120
        chromeApi.expand.invokeOplus(null, group, side, top, side, side)
    }

    companion object {
        private val clips = mutableMapOf<ViewGroup, ChromeClip>()
        fun of(group: ViewGroup) = clips.getOrPut(group) { ChromeClip(group) }
    }
}

@SuppressLint("NewApi")
internal class ChromeNativeMaterial(
    private val host: View,
    private val probe: Boolean = false,
) {
    private val api = chromeApi
    private val density = host.resources.displayMetrics.density
    private val rollback = mutableListOf<() -> Unit>()
    private var cornerType = 0
    private var cornerRadius = Float.NaN
    private var currentGlass: ChromeGlass? = null
    private var currentStroke: ChromeStroke? = null
    private var currentShadow: ChromeShadow? = null
    private lateinit var lightSource: Any
    private var causticPrepared = false

    private fun background(effect: RenderEffect) {
        if (rollback.isEmpty()) rollback.add { api.background.invokeOplus(null, null, host) }
        api.background.invokeOplus(null, effect, host)
    }

    fun gradient() {
        // AppBarBlurOverlayBehavior fades the View; the kernel itself stays at 30 -> 0 px.
        val effect = api.createGradient.invoke(null, AppBarBlurKernel.RadiusPx, 0f, true, 3f, 0, 0, 0) as RenderEffect
        background(effect)
    }

    fun glass(
        surface: ChromeSurface,
        dark: Boolean,
        outline: Boolean,
        toolbar: CouiOpen17ToolbarMaterial = CouiOpen17ToolbarMaterial.Default,
        caustic: Boolean = true,
        blur: Boolean = true,
        shadowFrame: ChromeShadowFrame = ChromeShadowFrame(),
        searchRadiusPx: Float? = null,
    ) {
        val first = rollback.isEmpty()
        // A solid host has its own opaque drawable and never installs a background effect.
        val recipe = if (blur) chromeGlass(surface, dark, toolbar, searchRadiusPx = searchRadiusPx) else null
        if (recipe != null && recipe != currentGlass) {
            glassBackground(recipe)
            currentGlass = recipe
        }
        val floating = surface == ChromeSurface.FloatingBar
        if (first) {
            cornerType = if (surface.capsule) 1 else 2
            rollback.add { api.setCorner.invokeOplus(null, host, null) }
            updateCorner()
            if (outline) {
                rollback.add { api.setEdge.invokeOplus(null, host, null) }
                rollback.add { api.setShadow.invokeOplus(null, host, null) }
            }
            installShadowHost(floating, blur)
        }
        if (outline) {
            updateStroke(surface.stroke(dark, false, toolbar == CouiOpen17ToolbarMaterial.Immersive))
        }
        // Outer light geometry / caustics do not belong to the local outline toggle.
        val shadow = chromeShadow(floating, dark, density, caustic, search = surface == ChromeSurface.SearchCapsule)
        updateShadow(shadow.atProgress(shadowFrame))
    }

    private fun glassBackground(recipe: ChromeGlass) {
        val radius = recipe.radiusPx
        val filter = BlendModeColorFilter(recipe.first, recipe.firstMode.blendMode().mode)
        val base = if (radius > 0f) {
            val blur = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.MIRROR)
            RenderEffect.createColorFilterEffect(filter, blur)
        } else RenderEffect.createColorFilterEffect(filter)
        background(RenderEffect.createColorFilterEffect(
            BlendModeColorFilter(recipe.second, recipe.secondMode.blendMode().mode), base,
        ))
    }

    private fun updateStroke(stroke: ChromeStroke) {
        // Setters return false for unchanged RenderNode fields. A policy change can
        // update just the outer shadow while preserving either or both stroke layers.
        val old = currentStroke
        if (old == null || old.widthDp != stroke.widthDp || old.alpha != stroke.alpha) {
            api.setEdge.invokeOplus(null, host,
                api.createEdge.newInstance(cornerType, stroke.widthDp * density, stroke.alpha, 0f))
        }
        if (old == null || old.fadeScale != stroke.fadeScale || old.fadeIn != stroke.fadeIn ||
            old.fadeOut != stroke.fadeOut) {
            api.setShadow.invokeOplus(null, host,
                api.createShadow.newInstance(cornerType, stroke.fadeScale, stroke.fadeIn, stroke.fadeOut))
        }
        currentStroke = stroke
    }

    fun updateCorner() {
        if (cornerType == 0) return
        val radius = min(host.width, host.height) / 2f
        if (cornerRadius == radius) return
        api.setCorner.invokeOplus(null, host, api.createCorner.newInstance(radius, cornerType.toFloat()))
        cornerRadius = radius
    }

    private fun shadowClip(enabled: Boolean) = setChromeProperty(
        "shadow clipping", enabled,
        read = { api.readShadowClip.invoke(null, host) as Boolean },
        write = { api.setShadowClip.invokeOplus(null, host, it) },
    )

    private fun causticColor(color: Int) = setChromeProperty(
        "caustic color", color,
        read = { api.readCausticColor.invoke(null, host) as Int },
        write = { api.causticColor.invokeOplus(null, host, it) },
    )

    private fun installShadowHost(floating: Boolean, blur: Boolean) {
        val previousClip = api.readShadowClip.invoke(null, host) as Boolean
        val previousColor = api.readCausticColor.invoke(null, host) as Int
        val previousElevation = host.elevation
        val previousAmbient = host.outlineAmbientShadowColor
        val previousSpot = host.outlineSpotShadowColor
        rollback.add { shadowClip(previousClip) }
        shadowClip(!floating || blur)
        var parent = host.parent
        // Only the probe's dedicated FrameLayout may be changed during capability checks.
        while (parent is ViewGroup) {
            val clip = ChromeClip.of(parent)
            rollback.add { clip.set(host, null) }
            clip.set(host, !floating)
            if (probe || parent.id == android.R.id.content) break
            parent = parent.parent
        }

        lightSource = api.wrap.newInstance(host)
        // ViewExtImpl rejects ShadowUtils' negative blur sentinel on .301. Reset
        // this private host to the same zero-radius light as the popup on release.
        rollback.add { api.light.invokeOplus(lightSource, -1f, 0f, 0f, 0f, 0f) }
        rollback.add { host.outlineSpotShadowColor = previousSpot }
        rollback.add { host.outlineAmbientShadowColor = previousAmbient }
        rollback.add { host.elevation = previousElevation }
        rollback.add { causticColor(previousColor) }
    }

    private fun updateShadow(shadow: ChromeShadow) {
        val old = currentShadow
        if (old == shadow) return
        if (old == null || old.lightY != shadow.lightY || old.lightZ != shadow.lightZ ||
            old.lightRadius != shadow.lightRadius) {
            api.light.invokeOplus(lightSource, -1f, shadow.lightY, shadow.lightZ, shadow.lightRadius, 0f)
        }
        val color = Color.argb(shadow.blackAlpha, 0, 0, 0)
        host.outlineAmbientShadowColor = color
        host.outlineSpotShadowColor = color
        host.elevation = shadow.elevationPx
        check(host.elevation == shadow.elevationPx && host.outlineAmbientShadowColor == color &&
            host.outlineSpotShadowColor == color) { "OPlus ignored chrome shadow" }
        // Fixed per host. On policy changes, switch color and preserve the prepared
        // layout / kernel. Reset all three when releasing the host.
        if (!causticPrepared && shadow.whiteAlpha != 0) {
            rollback.add { api.causticLayout.invokeOplus(null, host, 0, 0, 0, 0) }
            api.causticLayout.invokeOplus(null, host, 0, 0, 0, shadow.bottomOffsetPx)
            rollback.add { api.causticParams.invokeOplus(null, host, 0f, 0f, 0f, 0f, 0f, 0f) }
            with(ChromeCausticSpec) {
                api.causticParams.invokeOplus(null, host, shadow.sdfPx, ShapeExponent, PowerWeight,
                    VerticalExponent, LuminanceThreshold, LuminanceIntensity)
            }
            causticPrepared = true
        }
        causticColor(shadow.causticColor)
        currentShadow = shadow
    }

    fun bindSearch(slot: SearchMaterialLink.Slot) {
        rollback.add { slot.detach(host) }
        slot.attach(host)
    }

    fun clear() {
        // A failed reset must never stop subsequent cleanup, including the background effect.
        var failure: Throwable? = null
        for (undo in rollback.asReversed()) {
            runCatching { undo() }.onFailure { if (failure == null) failure = it }
        }
        rollback.clear()
        cornerType = 0
        cornerRadius = Float.NaN
        currentGlass = null
        currentStroke = null
        currentShadow = null
        causticPrepared = false
        failure?.let { throw it }
    }
}

/** Exercise each native surface on a dedicated probe without touching a visible control. */
internal fun verifyCouiOpen17Chrome(view: View, dark: Boolean): Boolean {
    if (!validRenderWindow(view) || view.width <= 0 || view.height <= 0) return false
    fun verify(install: ChromeNativeMaterial.() -> Unit) {
        val material = ChromeNativeMaterial(view, probe = true)
        try {
            material.install()
        } finally {
            material.clear()
        }
    }
    verify { gradient() }
    // Default and BottomBar are already covered by the two surfaces below.
    for (preset in listOf(CouiOpen17ToolbarMaterial.Immersive, CouiOpen17ToolbarMaterial.Blurred)) {
        verify { glass(ChromeSurface.ToolbarButton, dark, outline = true, toolbar = preset) }
    }
    for (surface in listOf(ChromeSurface.ToolbarButton, ChromeSurface.FloatingBar)) {
        verify { glass(surface, dark, outline = false, caustic = false, blur = false) }
        verify {
            glass(surface, dark, outline = true)
            glass(surface, dark, outline = true, caustic = false)
            glass(surface, !dark, outline = true, caustic = false)
            glass(surface, !dark, outline = true)
        }
    }
    return true
}
