package com.mi.couiopen17

import android.graphics.Outline
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import android.view.WindowManager
import java.lang.reflect.Method
import kotlin.math.abs

/** Most framework setters are void. Boolean setters can reject without throwing. */
internal fun Method.invokeOplus(receiver: Any?, vararg args: Any?) {
    val result = invoke(receiver, *args)
    check(returnType == Void.TYPE || result == true) { "OPlus rejected $name" }
}

internal fun readOplusVersion(): OplusVersion? {
    val sdk = try {
        Class.forName("com.oplus.os.OplusBuild\$VERSION")
    } catch (_: ClassNotFoundException) {
        return null
    }
    return OplusVersion(sdk.getField("SDK_VERSION").getInt(null), sdk.getField("SDK_SUB_VERSION").getInt(null))
}

internal fun validRenderWindow(view: View): Boolean =
    view.isAttachedToWindow && view.windowToken != null && view.isHardwareAccelerated &&
        view.context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true

// The adapters silently substitute ordinary round rects when full smoothing is off.
private fun fullSmoothEnabled(): Boolean = Class.forName("com.oplus.view.OplusSmoothRoundedManager")
    .getMethod("isFullSmoothOn").invoke(null) == true

private fun backgroundEffectsEnabled(sdk: OplusVersion): Boolean {
    val type = Class.forName("com.oplus.view.OplusViewBackgroundRenderEffect")
    // The setter returns void even when every effect is ignored. Honor explicit false.
    val flag = runCatching { type.getDeclaredField("BLUR_ON").apply { isAccessible = true }.getBoolean(null) }
    // On the SDK 40 framework the public smooth flag requires all of BLUR_ON's
    // conditions plus a non-default G1 weight. Do not infer this on a new major.
    return flag.getOrElse { sdk.major == 40 && fullSmoothEnabled() }
}

internal fun verifyCouiOpen17Capability(
    view: View, capability: RenderCapability, dark: Boolean, sdk: OplusVersion,
): Boolean = when (capability) {
    RenderCapability.SYSTEM -> sdk.supportsCaustics
    RenderCapability.WINDOW -> validRenderWindow(view)
    RenderCapability.BACKGROUND -> backgroundEffectsEnabled(sdk)
    RenderCapability.PATH -> fullSmoothEnabled() && listOf(systemMenuContour, MaterialContour.Panel).all { contour ->
        val rect = RectF(0f, 0f, 180f, 120f)
        val rounded = Path()
        val card = Path()
        addWeightedSmoothRoundRect(rounded, rect, 28f, contour.weight) && rounded.matchesContour(rect) &&
            addNativeCardPath(card, rect, FloatArray(8) { 24f }, contour.weight) && card.matchesContour(rect)
    }
    RenderCapability.OUTLINE -> applyNativeOutline(Outline(), 180, 120, 28f)
    RenderCapability.POPUP, RenderCapability.DIALOG -> {
        val test = OplusWindowBlur(view)
        try {
            val radius = minOf(view.width, view.height) / 4f
            test.install(dark, radius, capability == RenderCapability.POPUP) && test.isInstalled
        } finally {
            test.clear()
        }
    }
    RenderCapability.POPUP_SHADOW -> verifyCouiOpen17PopupShadow(view)
    RenderCapability.BUTTON -> verifyCouiOpen17DialogButtons(view, dark)
    RenderCapability.CHROME -> verifyCouiOpen17Chrome(view, dark)
}

@Suppress("DEPRECATION")
private fun Path.matchesContour(expected: RectF): Boolean {
    if (isEmpty || isRect(RectF())) return false
    val bounds = RectF()
    computeBounds(bounds, true)
    return abs(bounds.left - expected.left) < .5f && abs(bounds.top - expected.top) < .5f &&
        abs(bounds.right - expected.right) < .5f && abs(bounds.bottom - expected.bottom) < .5f
}

internal fun applyNativeOutline(outline: Outline, width: Int, height: Int, radius: Float): Boolean {
    val type = Class.forName("com.oplus.graphics.OplusOutlineAdapter")
    val adapter = type.getConstructor(Outline::class.java, Int::class.javaPrimitiveType).newInstance(outline, 1)
    type.getMethod("setSmoothRoundRect", Rect::class.java, Float::class.javaPrimitiveType,
        Float::class.javaPrimitiveType).invokeOplus(adapter, Rect(0, 0, width, height), radius, systemMenuContour.weight)
    return !outline.isEmpty && outline.canClip()
}

private val nativeCardPath by lazy {
    val adapter = Class.forName("com.oplus.graphics.OplusPathAdapter")
    adapter.getConstructor(Path::class.java, Int::class.javaPrimitiveType) to adapter.getMethod(
        "addSmoothRoundRect", RectF::class.java, FloatArray::class.java, Path.Direction::class.java,
        Float::class.javaPrimitiveType,
    )
}

internal fun addNativeCardPath(path: Path, rect: RectF, radii: FloatArray, weight: Float): Boolean = runCatching {
    val (constructor, add) = nativeCardPath
    add.invokeOplus(constructor.newInstance(path, 1), rect, radii, Path.Direction.CCW, weight)
    !path.isEmpty
}.getOrDefault(false)

internal fun addOplusSmoothRoundRect(
    path: Path,
    rect: RectF,
    radius: Float,
    weight: Float = MaterialContour.Menu.weight,
): Boolean = addWeightedSmoothRoundRect(path, rect, radius, weight)

internal fun addWeightedSmoothRoundRect(
    path: Path, rect: RectF, radius: Float, weight: Float,
): Boolean = runCatching {
    val adapterClass = Class.forName("com.oplus.graphics.OplusPathAdapter")
    val adapter = adapterClass
        .getConstructor(Path::class.java, Int::class.javaPrimitiveType)
        .newInstance(path, 1)
    val directionClass = Path.Direction::class.java
    val rectMethod = runCatching {
        adapterClass.getMethod(
            "addSmoothRoundRect",
            RectF::class.java,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            directionClass,
        )
    }.getOrNull()
    if (rectMethod != null) {
        rectMethod.invokeOplus(
            adapter,
            rect,
            radius,
            radius,
            weight,
            Path.Direction.CCW,
        )
    } else {
        adapterClass.getMethod(
            "addSmoothRoundRect",
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            directionClass,
        ).invokeOplus(
            adapter,
            rect.left,
            rect.top,
            rect.right,
            rect.bottom,
            radius,
            radius,
            weight,
            Path.Direction.CCW,
        )
    }
    !path.isEmpty
}.getOrDefault(false)
