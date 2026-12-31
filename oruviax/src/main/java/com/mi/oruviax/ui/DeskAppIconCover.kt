package com.mi.oruviax.ui

import android.app.WallpaperColors
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import kotlin.math.ln

/** C17's cover-up uses the complete application icon, trimmed before extracting the dominant color. */
internal fun deskCoverIcon(icon: Drawable, resources: Resources): Bitmap {
    val limit = maxOf(240, (60 * resources.displayMetrics.density).toInt())
    val w = icon.intrinsicWidth.takeIf { it > 0 } ?: limit
    val h = icon.intrinsicHeight.takeIf { it > 0 } ?: limit
    val scale = minOf(1f, limit.toFloat() / maxOf(w, h))
    val image = icon.renderDeskAppIcon(maxOf(1, (w * scale).toInt()), maxOf(1, (h * scale).toInt()))
    val pixels = IntArray(image.width * image.height)
    image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
    var left = image.width
    var right = -1
    var top = image.height
    var bottom = -1
    for (y in 0 until image.height) {
        for (x in 0 until image.width) {
            if (pixels[y * image.width + x] ushr 24 == 0) continue
            left = minOf(left, x)
            top = minOf(top, y)
            right = maxOf(right, x)
            bottom = maxOf(bottom, y)
        }
    }
    if (left == 0 && top == 0 && right == image.width - 1 && bottom == image.height - 1) return image
    val width = (right + 1 - left) and -2
    val height = (bottom + 1 - top) and -2
    return if (width > 0 && height > 0) Bitmap.createBitmap(image, left, top, width, height) else image
}

internal fun deskAppCover(
    launcher: Resources?,
    icon: Bitmap,
    suffix: String,
    width: Int,
    height: Int,
    color: Int,
    circle: Boolean,
): Bitmap {
    val result = createBitmap(width, height)
    val canvas = Canvas(result)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val layer = launcher?.let {
        runCatching {
            val id = it.uxResourceId("ux_icon_mt_layer$suffix", "drawable")
            if (id != 0) BitmapFactory.decodeResource(it, id) else null
        }.getOrNull()
    }
    if (layer != null) {
        canvas.drawBitmap(layer, null, Rect(0, 0, width, height), paint)
    } else {
        // Other launchers need not ship the ColorOS underlay. Keep the tint opaque there as well.
        canvas.drawColor(0xffc2c2c2.toInt())
    }
    canvas.drawColor(color)

    val target = when (suffix) {
        "_1x2" -> (width * .74).toInt()
        "_2x1" -> (height * .74).toInt()
        else -> (height * .49).toInt()
    }
    fun even(value: Float) = maxOf(2, (value.toInt() + 1) and -2)
    if (circle) {
        val diameter = even(target.toFloat()).toFloat()
        val scale = diameter / minOf(icon.width, icon.height)
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate((width - scale * icon.width) * .5f, (height - scale * icon.height) * .5f)
        }
        paint.shader = BitmapShader(icon, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(matrix) }
        canvas.drawCircle(width * .5f, height * .5f, diameter * .5f, paint)
    } else {
        val scale = target.toFloat() / maxOf(icon.width, icon.height)
        val w = even(icon.width * scale)
        val h = even(icon.height * scale)
        val box = RectF((width - w) * .5f, (height - h) * .5f, (width + w) * .5f, (height + h) * .5f)
        canvas.drawBitmap(icon, null, box, paint)
    }
    return result
}

/** Launcher ignores high-contrast edges, then ranks the remaining 4×4×4 RGB bins by count and saturation. */
internal fun deskCoverColor(icon: Bitmap): Int {
    val scale = minOf(1f, 60f / maxOf(icon.width, icon.height))
    val w = maxOf(1, (icon.width * scale).toInt())
    val h = maxOf(1, (icon.height * scale).toInt())
    val sample = icon.scale(w, h, filter = true)
    val pixels = IntArray(w * h)
    sample.getPixels(pixels, 0, w, 0, 0, w, h)
    val bins = arrayOfNulls<CoverBin>(64)
    for (y in 0 until h) pixel@ for (x in 0 until w) {
        val color = pixels[y * w + x]
        if (color ushr 24 == 0) continue
        val red = Color.red(color)
        val green = Color.green(color)
        val blue = Color.blue(color)
        val top = maxOf(0, y - 3)
        val bottom = minOf(h - 1, y + 3)
        val left = maxOf(0, x - 3)
        val right = minOf(w - 1, x + 3)
        // Start with the maximum neighbour count, excluding the centre. Invisible
        // pixels can only shrink it, so exceeding 15% contrast is final.
        var neighbours = (bottom - top + 1) * (right - left + 1) - 1
        var contrast = 0
        for (v in top..bottom) {
            for (u in left..right) {
                val other = pixels[v * w + u]
                if (other == color) continue
                if (other ushr 24 == 0) {
                    neighbours--
                } else {
                    val dr = red - Color.red(other)
                    val dg = green - Color.green(other)
                    val db = blue - Color.blue(other)
                    if (dr * dr + dg * dg + db * db < 1936) continue
                    contrast++
                }
                if (contrast * 20 > neighbours * 3) continue@pixel
            }
        }
        val index = (red / 64) * 16 + (green / 64) * 4 + blue / 64
        val bin = bins[index] ?: CoverBin().also { bins[index] = it }
        bin.add(red, green, blue)
    }
    return bins.filterNotNull().maxByOrNull { it.score }?.average
        ?: WallpaperColors.fromBitmap(sample).primaryColor.toArgb()
}

private class CoverBin {
    private var red = 0
    private var green = 0
    private var blue = 0
    private var saturation = 0f
    private var count = 0

    fun add(r: Int, g: Int, b: Int) {
        red += r
        green += g
        blue += b
        val peak = maxOf(r, g, b)
        if (peak > 0) saturation += (peak - minOf(r, g, b)).toFloat() / peak
        count++
    }

    val score get() = (1f + .15f * saturation / count) * ln(count + 1f)
    val average get() = Color.rgb(red / count, green / count, blue / count)
}
