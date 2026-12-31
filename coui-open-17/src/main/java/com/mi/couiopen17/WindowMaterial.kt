package com.mi.couiopen17

import android.view.Display
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import kotlin.math.ceil
import kotlin.math.min

/** Shared by OplusBlurParam and the in-process material filter. ARGB resources from
 * Settings 17.0.2.301, RoundFrameLayout and the regular COUIAlertDialog window. */
internal data class WindowMaterial(val mode: Int, val blend: Int, val mix: Int) {
    private fun channels(argb: Int) = floatArrayOf(
        ((argb ushr 16) and 255) / 255f, ((argb ushr 8) and 255) / 255f,
        (argb and 255) / 255f, (argb ushr 24) / 255f,
    )

    fun blendChannels() = channels(blend)
    fun mixChannels() = channels(mix)
}

internal fun Display?.isHdrActive(): Boolean =
    this != null && runCatching { hdrSdrRatio > 1f }.getOrDefault(false)

// COUIMaterialStateManager treats levels 1/2 as regular. The OS property may be
// unavailable to a third-party app. Unknown devices keep the requested C17 look.
internal fun menuContourForLevel(level: Int?): MaterialContour =
    if (level != null && level >= 0 && level !in 1..2) MaterialContour.ReducedMenu else MaterialContour.Menu

val couiOpen17AnimationLevel: Int? by lazy {
    runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
            .invoke(null, "persist.sys.oplus.anim_level")?.toString()?.trim()?.toIntOrNull()
    }.getOrNull()
}

internal val systemMenuContour: MaterialContour get() = menuContourForLevel(couiOpen17AnimationLevel)

/** RoundFrameLayout chooses the HDR palette once per attachment. */
@Composable
internal fun rememberMenuHdr(): Boolean {
    val view = LocalView.current
    var hdr by remember(view) { mutableStateOf(view.display.isHdrActive()) }
    DisposableEffect(view) {
        val attachment = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                hdr = v.display.isHdrActive()
            }
            override fun onViewDetachedFromWindow(v: View) = Unit
        }
        view.addOnAttachStateChangeListener(attachment)
        if (view.isAttachedToWindow) attachment.onViewAttachedToWindow(view)
        onDispose {
            view.removeOnAttachStateChangeListener(attachment)
        }
    }
    return hdr
}

internal fun windowMaterial(contour: MaterialContour, dark: Boolean, hdr: Boolean): WindowMaterial = when {
    contour == MaterialContour.Panel && dark -> WindowMaterial(2, 0xB2292929.toInt(), 0x8C777777.toInt())
    contour == MaterialContour.Panel -> WindowMaterial(3, 0x509F9F9F, 0xDC909090.toInt())
    hdr && dark -> WindowMaterial(2, 0x990F0F0F.toInt(), 0x50262626)
    hdr -> WindowMaterial(3, 0xC8868686.toInt(), 0xDC7A7A7A.toInt())
    dark -> WindowMaterial(4, 0x99262626.toInt(), 0x99262626.toInt())
    else -> WindowMaterial(4, 0xBFEEEEEE.toInt(), 0x99CDCDCD.toInt())
}

// PYB110 .301 RenderEngine fastKawaseGenerator. Radii and the sample grid are
// physical pixels. The first reduction counts as pass zero, including tiny radii.
internal class WindowKawase(radiusPx: Int) {
    init { require(radiusPx >= 0) }

    val step = when {
        radiusPx <= 80 -> 4
        radiusPx <= 250 -> 8
        else -> 16
    }
    val adjusted = radiusPx - when (step) { 4 -> 0; 8 -> 10; else -> 26 }
    val passes = min(ceil(adjusted / 9f).toInt(), 10)
    val reduction = if (step == 4) 1 else 4
    val captureDivisor = step / reduction

    fun offset(pass: Int): Float {
        require(pass in 0 until passes)
        return pass * (adjusted / 9f) / passes / step
    }

    // Each bilinear tap reaches at most ceil(delta) beyond the previous pass.
    val supportPx = if (passes == 0) 0 else step * (2 + (1 until passes).sumOf { ceil(offset(it)).toInt() })
}
