package com.mi.couiopen17

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withMatrix
import androidx.core.graphics.withSave
import kotlin.math.ceil
import kotlin.math.roundToInt

// The drag limit is measured from the centre. Each edge also travels by half
// the stretch (up to 20%), plus the entrance/release spring overshoot.
internal fun popupOverscan(width: Float, height: Float, travel: Float) =
    Offset(travel + .14f * width, travel + .14f * height)

@Composable
internal fun CouiOpen17PopupUnderlay(
    modifier: Modifier,
    contour: PopupContour,
    dark: Boolean,
    hdr: Boolean,
    transform: PopupTransform,
    alpha: Float,
    drawShadow: Boolean = true,
    onTextureReady: () -> Unit,
) {
    val motion by rememberUpdatedState(transform)
    val opacity by rememberUpdatedState(alpha.coerceIn(0f, 1f))
    val mask = remember(contour, dark, drawShadow) {
        Modifier.drawWithCache {
            val path = contour.path(size.width, size.height)
            val shadow = if (drawShadow) PopupShadow(path, size.width, size.height, 30.dp.toPx(), dark) else null
            val matrix = Matrix()
            val clip = Path()
            onDrawWithContent {
                val frame = motion
                val a = (opacity * 255).roundToInt()
                if (a == 0 || frame.scaleX <= 0f || frame.scaleY <= 0f) {
                    // Record the stationary child before starting the spring.
                    // It must remain invisible even if the placement changes.
                    drawContext.canvas.nativeCanvas.withClip(0f, 0f, 0f, 0f) {
                        this@onDrawWithContent.drawContent()
                    }
                    return@onDrawWithContent
                }
                val shift = frame.translation(size.width, size.height)
                matrix.setScale(frame.scaleX, frame.scaleY, size.width / 2, size.height / 2)
                matrix.postTranslate(shift.x, shift.y)
                path.transform(matrix, clip)

                val canvas = drawContext.canvas.nativeCanvas
                if (shadow != null) canvas.withMatrix(matrix) { shadow.draw(this, path, a) }
                canvas.withClip(clip) { this@onDrawWithContent.drawContent() }
            }
        }
    }
    // The material is a single filtered texture. Fade its draw without a
    // changing saveLayerAlpha crop or a compositing switch at full opacity.
    // Like RoundFrameLayout, leave the separate foreground and shadow alone.
    CouiOpen17WindowBackdrop(
        modifier = modifier.then(mask).graphicsLayer {
            compositingStrategy = CompositingStrategy.ModulateAlpha
            this.alpha = opacity
        },
        shape = contour,
        contour = contour.profile,
        dark = dark,
        hdr = hdr,
        fallback = popupFallbackColor(dark),
        onMenuTextureReady = onTextureReady,
    )
}

/** The anchor has zero height. Place the menu-sized caster without changing its hit bounds. */
@Composable
internal fun PopupAnchorShadow(
    measured: IntSize,
    above: Boolean,
    contour: PopupContour,
    dark: Boolean,
    transform: () -> PopupTransform,
    alpha: () -> Float,
) {
    val session = LocalCouiOpen17Render.current
    val density = LocalDensity.current.density
    val placement = Modifier.layout { measurable, _ ->
        val child = measurable.measure(Constraints.fixed(measured.width, measured.height))
        val gap = 8.dp.roundToPx()
        // Keep the anchor width even in an RTL Box, where zero width starts on the right.
        layout(child.width, 0) { child.place(0, if (above) -child.height - gap else gap) }
    }.popupMotion(transform)
    if (session.native) {
        key(contour, dark, session, density) {
            AndroidView(
                factory = { PopupAnchorShadowView(it, session, contour, dark, density) },
                update = { it.opacity = alpha().coerceIn(0f, 1f) },
                modifier = placement,
            )
        }
    } else {
        val opacity by rememberUpdatedState(alpha)
        val mask = remember(contour, dark) {
            Modifier.drawWithCache {
                val path = contour.path(size.width, size.height)
                val shadow = PopupShadow(path, size.width, size.height, 30.dp.toPx(), dark)
                onDrawBehind {
                    val a = (opacity().coerceIn(0f, 1f) * 255).roundToInt()
                    if (a > 0) shadow.draw(drawContext.canvas.nativeCanvas, path, a)
                }
            }
        }
        Spacer(placement.then(mask))
    }
}

internal fun Modifier.popupMotion(transform: () -> PopupTransform) = graphicsLayer {
    val frame = transform()
    scaleX = frame.scaleX
    scaleY = frame.scaleY
    val shift = frame.translation(size.width, size.height)
    translationX = shift.x
    translationY = shift.y
}

/**
 * One shadow mask per contour/size, never an elevated, deforming blur node.
 * The 30 dp fallback elevation and spot colours come from RoundFrameLayout.
 * The two penumbras approximate the platform projection in local coordinates.
 * Only the soft shadow is quarter-resolution. Its cutout is the full-size path.
 */
internal class PopupShadow(path: Path, width: Float, height: Float, elevation: Float, dark: Boolean) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val bitmap: Bitmap
    private val destination: RectF

    init {
        val scale = .25f
        val z = elevation * scale
        val pad = ceil(z * 3.5f).toInt()
        val w = ceil(width * scale).toInt() + 2 * pad
        val h = ceil(height * scale).toInt() + 2 * pad
        bitmap = createBitmap(w, h)
        destination = RectF(-pad / scale, -pad / scale, (w - pad) / scale, (h - pad) / scale)
        val caster = Path()
        path.transform(Matrix().apply {
            setScale(scale, scale)
            postTranslate(pad.toFloat(), pad.toFloat())
        }, caster)
        val buffer = Canvas(bitmap)
        val blur = Paint(Paint.ANTI_ALIAS_FLAG)
        fun lobe(color: Int, opacity: Float, radius: Float) {
            blur.color = color
            blur.alpha = (Color.alpha(color) * opacity).roundToInt()
            blur.maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
            buffer.drawPath(caster, blur)
        }
        lobe(Color.BLACK, .04f, .7f * z)
        buffer.translate(0f, .4f * z)
        lobe(if (dark) 0x88AAAAAA.toInt() else 0x80000000.toInt(), .25f, 1.7f * z)
    }

    fun draw(canvas: Canvas, path: Path, alpha: Int) {
        canvas.withSave {
            clipOutPath(path)
            paint.alpha = alpha
            drawBitmap(bitmap, null, destination, paint)
        }
    }
}
