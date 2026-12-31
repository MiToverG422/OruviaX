package com.mi.oruviax.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Picture
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.withScale
import com.mi.couiopen17.CouiOpen17Theme
import kotlin.math.roundToInt

// DrawableInDragIcon is a LayerDrawable with the default icon underneath.
// FastBitmapDrawable uses integer bounds, Paint(3) and SRC_OVER for each child.
// The alpha is applied to the flattened bitmap, never to individual strokes.
internal class DeskIconLayers {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bounds = android.graphics.Rect()

    fun draw(
        canvas: android.graphics.Canvas, size: Size, single: Bitmap, expanded: Bitmap, fraction: Float,
        masks: Map<Bitmap, DeskBitmapMask> = emptyMap(),
    ) {
        bounds.set(0, 0, size.width.roundToInt(), size.height.roundToInt())
        val t = if (single === expanded) 1f else fraction.coerceIn(0f, 1f)
        paint.alpha = (t * 255f).toInt()
        if (paint.alpha > 0) drawLayer(canvas, single, masks[single])
        paint.alpha = ((1f - t) * 255f).toInt()
        if (paint.alpha > 0) drawLayer(canvas, expanded, masks[expanded])
    }

    private fun drawLayer(canvas: android.graphics.Canvas, image: Bitmap, mask: DeskBitmapMask?) {
        if (mask == null) {
            canvas.drawBitmap(image, null, bounds, paint)
            return
        }
        canvas.withScale(bounds.width().toFloat() / image.width, bounds.height().toFloat() / image.height) {
            paint.shader = mask.shader
            drawPath(mask.contour, paint)
            paint.shader = null
        }
    }
}

private class DeskIconSource(val image: Bitmap, val mask: Path)

// DragPreviewProvider records the source at its measured size. Internal
// shortcuts use the same native-size snapshot contract as installed apps.
@Composable
private fun rememberIconSource(
    tile: FeatureTile, color: Color, w: Int, h: Int, size: Size, image: Bitmap?,
): DeskIconSource {
    val style = LocalDeskStyle.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val native = CouiOpen17Theme.nativeContours
    return remember(tile, color, w, h, size, image, style, density, direction, native) {
        val width = size.width.roundToInt().coerceAtLeast(1)
        val height = size.height.roundToInt().coerceAtLeast(1)
        val radius = with(density) { style.radiusFor(w, h).dp.toPx() }
        val mask = deskAppMask(width, height, radius, style.contourFor(w, h).maskType, native).asComposePath()
        if (image != null) return@remember DeskIconSource(image, mask)
        val picture = Picture()
        val canvas = androidx.compose.ui.graphics.Canvas(picture.beginRecording(width, height))
        CanvasDrawScope().draw(density, direction, canvas, Size(width.toFloat(), height.toFloat())) {
            drawPath(mask, color)
            if (w > 1 || h > 1) drawPath(mask, launcherTint())
            val unit = this.size.minDimension * (34f / (54f * 24f))
            withTransform({
                translate(center.x - 12f * unit, center.y - 12f * unit)
                scale(unit, unit, Offset.Zero)
            }) { drawLauncherGlyph(tile, Color.White) }
        }
        picture.endRecording()
        DeskIconSource(Bitmap.createBitmap(picture), mask)
    }
}

internal fun launcherTint() =
    Brush.linearGradient(listOf(Color(0x20FFFFFF), Color.Transparent, Color(0x15000000)))

@Composable
internal fun DeskFolderHandoff(
    item: DeskItem, color: Color, original: Size, compact: Boolean,
    extent: () -> Size, blend: () -> Float,
) {
    val tile = FeatureTile.valueOf(item.id)
    val icons = LocalDeskTargets.current[tile]?.icons
    val side = with(LocalDensity.current) { LocalDeskStyle.current.iconDp.dp.roundToPx().toFloat() }
    val source = rememberIconSource(tile, color, item.w, item.h, original, icons?.get(item.w, item.h))
    val normal = rememberIconSource(tile, color, 1, 1, Size(side, side), icons?.single)
    val halo = rememberLauncherHalo(icons?.glow ?: color)
    val layers = remember { DeskIconLayers() }
    Canvas(Modifier.fillMaxSize()) {
        val live = extent().minDimension
        if (size.minDimension <= 0f || live <= 0f) return@Canvas
        val t = blend().coerceIn(0f, 1f)
        if (halo != null) {
            fun glow(icon: DeskIconSource, strength: Float, radiusScale: Float = 1f) {
                if (strength <= 0f) return
                withTransform({
                    scale(size.width / icon.image.width, size.height / icon.image.height, Offset.Zero)
                }) { halo.draw(this, Rect(Offset.Zero, size), strength, 0f, icon.mask, radiusScale) }
            }
            glow(source, 1f - t)
            glow(normal, t, if (compact) 1f else side / live)
        }
        // Both drawables fill the same rectangle. The parent DragView owns
        // the two independent scale factors, including during a long-to-square drop.
        layers.draw(drawContext.canvas.nativeCanvas, size, normal.image, source.image, t, icons?.masks.orEmpty())
    }
}
