package com.mi.oruviax.launcher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Looper
import android.util.Log
import com.mi.oruviax.diagnostics.DiagnosticData
import com.mi.oruviax.diagnostics.FeatureProbe
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import kotlin.math.abs

private const val TAG = "OruviaX-Folder"
private const val FOLDER = "com.android.launcher3.folder."

// The launcher alone decides when the last item is committed. Never run its callback ourselves.
internal fun installDissolveHook(api: XposedInterface, loader: ClassLoader) {
    runCatching {
        FeatureProbe.record(DISSOLVE_KEY) { registerDissolve(api, loader) }
    }.onFailure { Log.w(TAG, "Launcher folder animation unavailable", it) }
}

private fun registerDissolve(api: XposedInterface, loader: ClassLoader) {
    val binding = FolderBinding(loader)
    val settings = api.getRemotePreferences(LAUNCHER_GROUP)
    api.hook(binding.create).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
        val result = chain.proceed()
        if (!DiagnosticData.paused && result != null && chain.getArg(1) == true && chain.getArg(0) is Runnable &&
            Looper.myLooper() == Looper.getMainLooper()) {
            runCatching {
                if (settings.getBoolean(DISSOLVE_KEY, false)) chain.thisObject?.let { binding.repair(it, result) }
            }.onFailure { Log.w(TAG, "Keeping the original folder animation", it) }
        }
        result
    }
    DiagnosticData.installed(binding.create)
    Log.i(TAG, "Launcher folder animation registered")
}

/** Match only the C17 animation factory and its drawing parameters. No launcher model writes. */
internal class FolderBinding(loader: ClassLoader) {
    private val manager = loader.loadClass(FOLDER + "PreviewItemManager")
    private val animation = loader.loadClass(FOLDER + "FolderPreviewItemAnim")
    private val drawing = loader.loadClass(FOLDER + "PreviewItemDrawingParams")
    private val icon = loader.loadClass(FOLDER + "FlexibleFolderIcon")
    val create = manager.getDeclaredMethod("createFirstItemAnimation", Runnable::class.java, Boolean::class.javaPrimitiveType)
        .also { check(it.returnType == animation) }
    private val getIcon = manager.getMethod("getFolderIcon")
    private val getSide = manager.getMethod("getIntrinsicIconSize")
    private val getCache = manager.getMethod("getPreviewCacheDrawables")
    private val page = manager.getDeclaredField("mPreviewPage").apply { isAccessible = true }
    private val getInfo = icon.getMethod("getFolderInfo")
    private val info = getInfo.returnType
    private val contents = info.getField("contents")
    private val spanX = info.getMethod("getSpanX")
    private val spanY = info.getMethod("getSpanY")
    private val scrolling = icon.getMethod("isScrolling")
    private val converting = icon.getMethod("inIconFallenOrConverting")
    private val background = icon.getMethod("getPreviewBackground")
    private val bounds = background.returnType.getMethod("getBounds", Rect::class.java)
    private val getPlate = icon.getMethod("getItemIconPreview")
    private val getTitle = icon.getMethod("getSelfTitle")
    private val animator = animation.getDeclaredField("mAnimator").apply { isAccessible = true }
    private val target = animation.getDeclaredField("finalState").apply { isAccessible = true }
    private val params = animation.getDeclaredField("mParams").apply { isAccessible = true }
    private val scale = drawing.getDeclaredField("scale").apply { isAccessible = true }
    private val x = drawing.getDeclaredField("transX").apply { isAccessible = true }
    private val y = drawing.getDeclaredField("transY").apply { isAccessible = true }

    fun repair(owner: Any, result: Any) {
        val clock = animator.get(result) as? ObjectAnimator ?: return
        if (clock.isStarted || clock.duration != 200L || !ValueAnimator.areAnimatorsEnabled()) return
        val host = getIcon.invoke(owner) as? ViewGroup ?: return
        if (!host.isAttachedToWindow || !host.isLaidOut || scrolling.invoke(host) == true || converting.invoke(host) == true) return
        val model = getInfo.invoke(host) ?: return
        val remaining = (contents.get(model) as? List<*>)?.singleOrNull() ?: return
        val item = params.get(result) ?: return
        val start = floatArrayOf(scale.getFloat(item), x.getFloat(item), y.getFloat(item))
        val end = target.get(result) as? FloatArray ?: return
        val rect = Rect()
        bounds.invoke(background.invoke(host), rect)
        val columns = spanX.invoke(model) as Int
        val rows = spanY.invoke(model) as Int
        val side = getSide.invoke(owner) as Float
        val destination = restoreTarget(start, end, columns, rows, side, rect.left, rect.top, rect.right,
            rect.bottom, host.width, host.height, host.layoutDirection == View.LAYOUT_DIRECTION_RTL) ?: return
        val cache = (getCache.invoke(owner) as? Map<*, *>)?.get(page.getInt(owner)) as? Drawable
        fun child(value: Any?) = (value as? View)?.takeIf {
            it.parent === host && it.visibility == View.VISIBLE && it.alpha > 0f && it.width > 0 && it.height > 0
        }
        val plate = child(getPlate.invoke(host))
        val title = child(getTitle.invoke(host))
        val name = runCatching { remaining.javaClass.getField("title").get(remaining) as? CharSequence }.getOrNull()
        val motion = DissolveMotion(host, plate, title, cache, destination, side, columns, rows, name)
        // FolderPreviewItemAnim uses [scale, x, y]. Preserve its evaluator, duration, item
        // identity and end listener. Only the defective (0,2) -> (0,-1) endpoint changes.
        clock.setObjectValues(start, destination)
        destination.copyInto(end)
        clock.addUpdateListener(motion)
        clock.addListener(motion)
        Log.d(TAG, "Restoring ${columns}x$rows folder icon")
    }
}

/** Never override a launcher that already moves the item, or a transient invalid layout. */
internal fun restoreTarget(
    start: FloatArray, end: FloatArray, columns: Int, rows: Int, side: Float,
    left: Int, top: Int, right: Int, bottom: Int, width: Int, height: Int, rtl: Boolean,
): FloatArray? {
    if (columns !in 1..2 || rows !in 1..2 || start.size != 3 || end.size != 3 ||
        !side.isFinite() || side <= 0f || side > width || side > height ||
        left < 0 || top < 0 || right <= left || bottom <= top || right > width || bottom > height ||
        start[0] <= 0f || start[0] >= 1f || start.indices.any {
            !start[it].isFinite() || !end[it].isFinite() || abs(start[it] - end[it]) > .01f
        }) return null
    val x = if (rtl) right - side else left.toFloat()
    if (x < 0 || x + side > width + 1f || top + side > height + 1f) return null
    return floatArrayOf(1f, x, top.toFloat())
}

/** All visual changes follow the launcher's own interpolated clock, including cancellation. */
internal class DissolveMotion(
    private val host: ViewGroup,
    private val plate: View?,
    private val title: View?,
    private val cache: Drawable?,
    private val dest: FloatArray,
    private val side: Float,
    columns: Int,
    rows: Int,
    name: CharSequence?,
) : AnimatorListenerAdapter(), ValueAnimator.AnimatorUpdateListener {
    private val plateAlpha = plate?.alpha ?: 0f
    private val titleAlpha = title?.alpha ?: 0f
    private val sx = plate?.scaleX ?: 1f
    private val sy = plate?.scaleY ?: 1f
    private val tx = plate?.translationX ?: 0f
    private val ty = plate?.translationY ?: 0f
    private val label = if (title is TextView && !name.isNullOrBlank() && title.text.isNotEmpty()) {
        // The final shortcut does not exist until the framework's onAnimationEnd.
        TextView(host.context).apply {
            paint.set(title.paint)
            setTextColor(title.currentTextColor)
            includeFontPadding = title.includeFontPadding
            setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = android.view.Gravity.CENTER
            text = name
            alpha = 0f
            val width = minOf(host.width / columns, title.width)
            val left = (dest[1] + (side - width) / 2).toInt().coerceIn(0, host.width - width)
            val top = title.top - host.height * (rows - 1) / rows
            measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(title.height, View.MeasureSpec.EXACTLY))
            layout(left, top, left + width, top + title.height)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    } else null
    private var attached = false
    private var finished = false

    override fun onAnimationUpdate(animation: ValueAnimator) {
        if (finished) return
        runCatching {
            val p = animation.animatedFraction.coerceIn(0f, 1f)
            if (plate != null) {
                val scaleX = sx + (side / plate.width - sx) * p
                val scaleY = sy + (side / plate.height - sy) * p
                plate.translationX = tx + (dest[1] - plate.left - tx - plate.pivotX * (1f - side / plate.width)) * p
                plate.translationY = ty + (dest[2] - plate.top - ty - plate.pivotY * (1f - side / plate.height)) * p
                plate.scaleX = scaleX
                plate.scaleY = scaleY
                plate.alpha = plateAlpha * (1f - p)
            }
            title?.alpha = titleAlpha * (1f - p * 2f).coerceAtLeast(0f)
            if (label != null) {
                if (!attached) {
                    host.overlay.add(label)
                    attached = true
                }
                label.alpha = titleAlpha * (p * 2f - 1f).coerceAtLeast(0f)
            }
            // The GPU preview records its own RenderNode. Invalidating the folder alone
            // reuses that node, freezing the icon even when its parameters are changing.
            cache?.invalidateSelf()
        }.onFailure { finish() }
    }

    override fun onAnimationEnd(animation: Animator) = finish()
    override fun onAnimationCancel(animation: Animator) = finish()

    private fun finish() {
        if (finished) return
        finished = true
        runCatching {
            if (attached && label != null) host.overlay.remove(label)
            title?.alpha = titleAlpha
            plate?.apply {
                alpha = plateAlpha
                scaleX = sx
                scaleY = sy
                translationX = tx
                translationY = ty
            }
            cache?.invalidateSelf()
        }.onFailure { Log.w(TAG, "Cannot restore detached folder decorations", it) }
    }
}
