package com.mi.oruviax.launcher.icons

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import java.lang.reflect.Method

private const val BIG = FOLDER + "big."
private const val HOST_VIEW = HOME + "viewcontainer.ShortcutContainer"

internal fun IconHost.installDotPaint() {
    val palette = if (settings[IconOption.Color]) runCatching { BadgePalette(this) }.getOrNull() else null
    val inherited = ThreadLocal<Int>()
    fun scope(method: Method, resolve: (Call) -> Int?) {
        around(method) { call ->
            if (!settings[IconOption.Color]) return@around call.proceed()
            val color = runCatching { resolve(call) }.getOrNull() ?: return@around call.proceed()
            val previous = inherited.get()
            inherited.set(color)
            try { call.proceed() } finally {
                if (previous != null) inherited.set(previous) else inherited.remove()
            }
        }
        deopt(method.declaringClass.name, method.name)
    }
    if (palette != null) {
        bind("folder child color") {
            val params = require(FOLDER + "PreviewItemDrawingParams")
            val item = params.slot("item")
            val method = require(BIG + "BigFolderPreviewItemManager")
                .getDeclaredMethod("drawDotIfNecessary", Canvas::class.java, params)
            scope(method) { call -> palette.item(call.getArg(1)?.let { item.get(it) }) }
        }
        listOf(FOLDER + "FlexibleFolderIcon" to "drawDot", HOST_VIEW to "dispatchDraw").forEach { (owner, draw) ->
            bind(owner) {
                val method = require(owner).getDeclaredMethod(draw, Canvas::class.java)
                scope(method) { call -> palette.resolve(call.thisObject) }
            }
        }
    }
    for ((name, big) in listOf(HOME + "icons.OplusDotRenderer" to false, BIG + "BigFolderNumBadgeRender" to true)) {
        bind(name) {
            val renderer = require(name)
            val view = renderer.field("drawDotView")
            val pill = renderer.field("mGradientNumBg")
            val text = renderer.field("mBadgeNumTextColor")
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            var last = 0
            var ink = Color.BLACK
            val shadow = runCatching { DotShadow(this, renderer, big) }.getOrNull()
            for (method in renderer.methodsNamed("draw", "drawNumber", "drawNumberForBigFolderItem")) {
                val number = method.name != "draw"
                val paramIndex = if (number) 2 else 1
                if (method.parameterCount <= paramIndex || method.parameterTypes[0] != Canvas::class.java) continue
                val params = method.parameterTypes[paramIndex]
                if (params.field("iconBounds") == null) continue
                val fallback = params.field("appColor")
                val bounds = params.slot("iconBounds")
                val size = renderer.field("mDotSize")
                if (number && (palette == null || pill == null || text?.type != Integer.TYPE)) continue
                around(method) { call ->
                    val owner = call.thisObject ?: return@around call.proceed()
                    val canvas = call.getArg(0) as? Canvas ?: return@around call.proceed()
                    val data = call.getArg(paramIndex) ?: return@around call.proceed()
                    val target = if (number) call.args.lastOrNull() as? View else view?.get(owner) as? View
                    if (!number && settings[IconOption.Shadow]) bind("dot shadow $name") {
                        shadow?.draw(canvas, owner, target, data, call)
                    }
                    if (palette == null || !settings[IconOption.Color]) return@around call.proceed()
                    val tint = inherited.get() ?: palette.resolve(target) ?: fallback?.getInt(data)?.takeIf {
                        it != Color.BLACK && Color.alpha(it) == 255
                    } ?: return@around call.proceed()
                    if (tint != last) {
                        paint.colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
                        ink = numberInk(tint)
                        last = tint
                    }
                    if (number) {
                        val background = pill?.get(owner) as? Drawable ?: return@around call.proceed()
                        val saved = background.colorFilter
                        val previous = text!!.getInt(owner)
                        try {
                            background.colorFilter = paint.colorFilter
                            text.setInt(owner, ink)
                            call.proceed()
                        } finally {
                            background.colorFilter = saved
                            text.setInt(owner, previous)
                        }
                    } else {
                        // The native dot drawable lives in an obfuscated, process-wide singleton.
                        // Tint only this draw. The shadow stays outside the layer.
                        val rect = bounds.get(data) as? Rect ?: return@around call.proceed()
                        val room = (size?.getInt(owner) ?: rect.width() / 2).coerceAtLeast(1).toFloat()
                        val checkpoint = canvas.saveLayer(rect.left - room, rect.top - room,
                            rect.right + room, rect.bottom + room, paint)
                        try { call.proceed() } finally { canvas.restoreToCount(checkpoint) }
                    }
                }
                deopt(name, method.name)
            }
        }
    }
    deopt(HOME + "iconrender.impl.IconNotificationDotRenderer", "drawDotIfNecessary")
    deopt(BUBBLE, "drawDotIfNecessary")
}

private class DotShadow(host: IconHost, renderer: Class<*>, private val big: Boolean) {
    private val params = host.require(HOME + "icons.DotRenderer\$DrawParams")
    private val bounds = params.slot("iconBounds")
    private val factor = params.slot("scale")
    private val left = params.slot("leftAlign")
    private val size = renderer.slot("mDotSize")
    private val offset = renderer.field("mNumBadgeBGOffsetByDesign")
    private val top = renderer.field("mDotTopOffset")
    private val end = renderer.field("mDotEndOffset")
    private val position = host.type("com.android.common.util.IconUtils")?.method("getPositionForDot",
        Rect::class.java, Rect::class.java, Integer.TYPE, Integer.TYPE, java.lang.Boolean.TYPE)
    private val fallen = renderer.methodsNamed("adjustDotOffestForFallen").singleOrNull { it.parameterCount == 2 }
        ?.apply { isAccessible = true }
    private val zoom = renderer.method("getDotScale", params, View::class.java)
    private val res = renderer.field("mDotSizeRes")
    private val percent = renderer.field("mDotSizePercent")
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Rect()

    fun draw(canvas: Canvas, owner: Any, view: View?, data: Any, call: Call) {
        val scale = factor.getFloat(data)
        if (!scale.isFinite() || scale <= 0f) return
        val rect = bounds.get(data) as? Rect ?: return
        val start = left.getBoolean(data)
        val side = if (big && res != null && percent != null) {
            (res.getInt(owner) * if (call.args.lastOrNull() == true) 1f else percent.getFloat(owner)).toInt()
        } else size.getInt(owner)
        if (side <= 0) return
        val radius = side / 2f
        val x: Float
        val y: Float
        val center = big || call.args.getOrNull(2) == true
        if (big) {
            val right = when (val area = call.args.getOrNull(2)) {
                is RectF -> area.right
                is Rect -> area.right.toFloat()
                else -> rect.right.toFloat()
            }
            val inset = (end?.get(owner) as? Number)?.toFloat() ?: 0f
            x = if (start) maxOf(0f, rect.left - inset) else minOf(right - side, rect.right - side + inset)
            y = maxOf(0f, rect.top - ((top?.get(owner) as? Number)?.toFloat() ?: 0f))
        } else {
            val inset = offset?.getInt(owner) ?: 0
            canvas.getClipBounds(clip)
            val origin = position?.invoke(null, rect, clip, side / 2, inset, !start) as? Rect
            if (origin != null) {
                fun nudge(horizontal: Boolean): Float {
                    val move = fallen ?: return 0f
                    val delta = if (move.parameterTypes[0] == java.lang.Boolean.TYPE)
                        move.invoke(owner, horizontal, view) else move.invoke(owner, view, horizontal)
                    return (delta as Number).toFloat()
                }
                x = origin.left + nudge(true)
                y = origin.top + nudge(false)
            } else {
                val gapX = if (start) rect.left - clip.left else clip.right - rect.right
                val gapY = rect.top - clip.top
                val gap = minOf(gapX, gapY)
                val safe = if (gapX >= side / 2 && gapY >= side / 2 - 2) inset
                    else if (start) side - gap else maxOf(inset, gap)
                x = (if (start) rect.left + safe else rect.right - safe) - radius
                y = rect.top + safe - radius
            }
        }
        val scales = if (center) null else zoom?.invoke(owner, data, view) as? FloatArray
        val sx = scales?.getOrNull(0) ?: scale
        val sy = scales?.getOrNull(1) ?: scale
        if (!sx.isFinite() || !sy.isFinite() || minOf(sx, sy) <= 0f) return
        val saved = canvas.save()
        try {
            canvas.translate(x, y)
            if (center) canvas.scale(sx, sy, radius, radius) else canvas.scale(sx, sy)
            paint.setShadowLayer(side / 24f, 0f, side / 16f, 0x3d000000)
            canvas.drawCircle(radius, radius, radius, paint)
            paint.setShadowLayer(side / 24f, 0f, 0f, 0x58000000)
            canvas.drawCircle(radius, radius, radius, paint)
        } finally {
            canvas.restoreToCount(saved)
        }
    }
}
