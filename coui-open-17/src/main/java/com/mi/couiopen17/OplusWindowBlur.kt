package com.mi.couiopen17

import android.graphics.drawable.Drawable
import android.view.View
import java.lang.reflect.Method

/** Owns exactly one window drawable, including rollback after a partially accepted request. */
internal class OplusWindowBlur(private val view: View) {
    private var manager: Any? = null
    private var corner: Method? = null
    private var drawable: Drawable? = null
    private var previous: Drawable? = null
    val isInstalled: Boolean get() = drawable != null && view.background === drawable && manager != null

    fun install(dark: Boolean, radiusPx: Float, menu: Boolean, hdr: Boolean = view.display.isHdrActive()): Boolean {
        if (manager != null || !validRenderWindow(view)) return false
        val type = Class.forName("com.oplus.view.ViewRootManager")
        val paramsType = Class.forName("com.oplus.graphics.OplusBlurParam")
        val target = type.getConstructor(View::class.java).newInstance(view)
        manager = target
        val background = type.getMethod("getBackgroundBlurDrawable").invoke(target) as? Drawable ?: return false
        val contour = if (menu) systemMenuContour else MaterialContour.Panel
        val params = paramsType.getConstructor().newInstance()
        paramsType.getMethod("setBlurType", Int::class.javaPrimitiveType).invokeOplus(params, 2)
        val material = windowMaterial(contour, dark, hdr)
        val mode = material.mode
        val blendColor = material.blendChannels()
        val mixColor = material.mixChannels()
        paramsType.getMethod("setMaterialParams", Int::class.javaPrimitiveType,
            FloatArray::class.java, FloatArray::class.java).invokeOplus(params, mode, blendColor, mixColor)
        paramsType.getMethod("setSmoothCornerWeight", Float::class.javaPrimitiveType)
            .invokeOplus(params, contour.weight)
        paramsType.getMethod("setSmoothCornerType", Int::class.javaPrimitiveType).invokeOplus(params, 1)
        type.getMethod("setBlurParams", paramsType).invokeOplus(target, params)
        type.getMethod("setBlurRadius", Int::class.javaPrimitiveType).invokeOplus(target, contour.blurPx)
        corner = type.getMethod("setCornerRadius", Float::class.javaPrimitiveType, Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType, Float::class.javaPrimitiveType)
        type.getMethod("setColor", Int::class.javaPrimitiveType).invokeOplus(target, 0)
        previous = view.background
        drawable = background
        view.background = background
        if (!isInstalled) return false
        updateRadius(radiusPx)
        // .301 exposes the setters to applications but hides the serializer and both
        // corner getters. Check the values copied into the actual window drawable.
        // Read once on install, never during a corner animation.
        val description = background.toString()
        val encoded = if (description.contains("blurParams=")) {
            installedWindowBlur(description, contour.blurPx, radiusPx)
        } else {
            // Older builds may only expose the public parameter round trip.
            if (paramsType.getMethod("getSmoothCornerType").invoke(params) != 1 ||
                paramsType.getMethod("getSmoothCornerWeight").invoke(params) != contour.weight
            ) return false
            serializedWindowBlur(params)
        }
        return isInstalled && encoded != null && matchesWindowBlur(encoded, mode, blendColor, mixColor, contour.weight)
    }

    fun updateRadius(radius: Float) {
        check(isInstalled) { "Window blur drawable lost" }
        checkNotNull(corner).invokeOplus(manager, radius, radius, radius, radius)
    }

    fun clear() {
        val target = manager
        manager = null
        corner = null
        val owned = drawable
        val restore = previous
        drawable = null
        previous = null
        try {
            if (owned != null && view.background === owned) view.background = restore
        } finally {
            target?.javaClass?.getMethod("setBlurRadius", Int::class.javaPrimitiveType)?.invokeOplus(target, 0)
        }
    }
}

// BackgroundBlurDrawable.toString() on .301 reports the same 18 entries as BlurRegion.
// A partial or changed diagnostic format must fail closed, including an ignored radius.
internal fun installedWindowBlur(description: String, blurPx: Int, radiusPx: Float): FloatArray? {
    if (!description.startsWith("BackgroundBlurDrawable{blurRadius=$blurPx, ")) return null
    fun fields(prefix: String, suffix: String, count: Int): FloatArray? {
        val values = description.substringAfter(prefix, "").substringBefore(suffix, "").split(',')
        if (values.size != count) return null
        return FloatArray(count) { values[it].trim().toFloatOrNull() ?: Float.NaN }
            .takeIf { data -> data.all(Float::isFinite) }
    }
    val corners = fields("corners={", "}", 8) ?: return null
    if (corners.any { it != radiusPx }) return null
    return fields("blurParams={[", "]}", 18)
}

// On .301 the no-argument convenience method delegates to the same 18-field writer.
// Only a missing public method permits trying the alternate form. Never accept an incomplete write.
internal fun serializedWindowBlur(params: Any): FloatArray? {
    val type = params.javaClass
    val read = try {
        type.getMethod("toFloatArray")
    } catch (_: NoSuchMethodException) {
        val values = FloatArray(18) { Float.NaN }
        type.getMethod("writeToFloatArray", FloatArray::class.java, Int::class.javaPrimitiveType)
            .invoke(params, values, 0)
        return values.takeIf { it.all(Float::isFinite) }
    }
    return read.invoke(params) as? FloatArray
}

// OplusBlurParam.writeToFloatArray, ColorOS 17.0.2. Only check fields requested by the app.
internal fun matchesWindowBlur(
    encoded: FloatArray, mode: Int, blend: FloatArray, mix: FloatArray, weight: Float,
): Boolean = encoded.size >= 18 && encoded[0] == 2f && encoded[3] == mode.toFloat() &&
    (0..3).all { encoded[4 + it] == blend[it] && encoded[8 + it] == mix[it] } &&
    encoded[16] == weight && encoded[17] == 1f
