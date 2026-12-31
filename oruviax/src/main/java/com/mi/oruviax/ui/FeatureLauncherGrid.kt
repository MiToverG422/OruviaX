package com.mi.oruviax.ui

import android.graphics.Paint
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.CubicBezierEasing
import com.mi.couiopen17.couiOpen17AnimationLevel
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mi.couiopen17.rememberCouiOpen17IconContour
import com.mi.oruviax.R
import com.mi.oruviax.ui.navigation.Page
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@Immutable
internal class FeatureTile private constructor(val title: Int, val destination: Page) {
    val feature = destination.preview
    val name = feature?.name ?: destination.name

    @Composable
    fun label(): String {
        if (feature != ONextBoxFeature.AppInstaller) return stringResource(title)
        val pm = LocalContext.current.packageManager
        val installer = remember(pm) {
            feature.packages.firstOrNull { runCatching { pm.getApplicationInfo(it, 0).enabled }.getOrDefault(false) }
        }
        return stringResource(if (installer == "com.oplus.stdsp") R.string.onextbox_stdsp_core else title)
    }

    companion object {
        val Display = FeatureTile(R.string.display_theme, Page.Display)
        val Update = FeatureTile(R.string.update, Page.Update)
        val AppSettings = FeatureTile(R.string.app_settings, Page.AppSettings)
        val shortcuts = listOf(Display, Update, AppSettings)
        val previews = Page.entries.mapNotNull { page -> page.preview?.let { FeatureTile(it.title, page) } }
        val entries = shortcuts + previews
        private val byId = entries.associateBy { it.name }
        fun valueOf(name: String) = byId.getValue(name)
    }
}

private const val PressedScale = .85f
private const val PressMillis = 200

// Normal 1 × 1 launcher icons rebound in proportion to the actual compression.
internal fun featurePressResetMillis(scale: Float, minimum: Float = PressedScale): Int =
    (PressMillis * ((1f - scale) / (1f - minimum)).coerceIn(0f, 1f)).toInt()

internal fun lightIconPress(level: Int?) = level == 3 || level == 4
private val lightPressEase = CubicBezierEasing(.33f, 0f, .67f, 1f)

internal class LauncherPress(private val light: Boolean = lightIconPress(couiOpen17AnimationLevel)) {
    var extended = false
    val source = MutableInteractionSource()
    var scale by mutableFloatStateOf(1f)
        private set
    var shade by mutableFloatStateOf(0f)
        private set
    private var animation: Job? = null
    private var active: PressInteraction.Press? = null

    // The floating window has captured the pressed bounds. Its later UP must
    // not restart a darkening animation on the source or the returning icon.
    fun reset() {
        animation?.cancel()
        animation = null
        active = null
        scale = 1f
        shade = 0f
    }

    suspend fun observe() = coroutineScope {
        source.interactions.collect { event ->
            when (event) {
                is PressInteraction.Press -> active = event
                is PressInteraction.Release -> if (event.press !== active) return@collect
                is PressInteraction.Cancel -> if (event.press !== active) return@collect
                else -> return@collect
            }
            animation?.cancel()
            val down = event is PressInteraction.Press
            val cancelled = event is PressInteraction.Cancel
            if (!down) active = null
            if (cancelled) shade = 0f
            val start = scale
            val startShade = shade
            val minimum = if (light) 1f else if (extended) .95f else PressedScale
            val end = if (down) minimum else 1f
            // LauncherIcon paints 0.4 * shade. LightAnimation only darkens up to 0.2.
            val peak = if (light) .5f else 1f
            val duration = when {
                light -> if (down) 50 else (50 * startShade / peak).toInt().coerceIn(0, 50)
                down -> PressMillis
                else -> featurePressResetMillis(start, minimum)
            }
            if (duration == 0) {
                reset()
                return@collect
            }
            animation = launch {
                animate(0f, 1f, animationSpec = tween(duration, easing = if (light) lightPressEase else FastOutSlowInEasing)) { t, _ ->
                    scale = start + (end - start) * t
                    if (!cancelled) shade = if (down) startShade + (peak - startShade) * t else startShade * (1f - t)
                }
            }
        }
    }
}

private val launcherHaloBlur = 7.dp
// The shadow kernel extends beyond its radius. Leave room for the tail and pixel rounding.
internal val launcherHaloOutsets = LayerOutsets(launcherHaloBlur * 2 + 1.dp)

/** Only a 1×1 launch adds a temporary tail below the square. A stretched
 * plate owns its whole rectangle, including the lower part of a 1×2 icon. */
internal class LauncherHalo(private val plate: Color, private val blur: Float) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.TRANSPARENT }
    private var lastRadius = 0f

    fun draw(scope: DrawScope, frame: Rect, strength: Float, plateRadius: Float, mask: Path? = null,
        blurScale: Float = 1f) {
        if (strength <= 0f || frame.isEmpty) return
        val color = plate.copy(alpha = .7f * strength).toArgb()
        val radius = blur * blurScale
        if (paint.shadowLayerColor != color || lastRadius != radius) {
            paint.setShadowLayer(radius, 0f, 0f, color)
            lastRadius = radius
        }
        if (mask != null) {
            scope.drawContext.canvas.nativeCanvas.drawPath(mask.asAndroidPath(), paint)
            return
        }
        scope.drawContext.canvas.nativeCanvas.drawRoundRect(
            frame.left, frame.top, frame.right, frame.bottom,
            plateRadius, plateRadius, paint,
        )
    }
}

@Composable
internal fun rememberLauncherHalo(color: Color): LauncherHalo? {
    if (!LocalDeskStyle.current.iconGlow) return null
    val blur = with(LocalDensity.current) { launcherHaloBlur.toPx() }
    return remember(color, blur) { LauncherHalo(color, blur) }
}

@Composable
internal fun LauncherIcon(
    tile: FeatureTile, plate: Color, modifier: Modifier = Modifier, floating: Boolean = false,
    hideArtwork: Boolean = false, glow: () -> Float = { 1f },
    spanX: Int = 1, spanY: Int = 1, frame: DeskPlateFrame? = null,
    haloScale: () -> Float = { 1f }, pressed: () -> Float = { 0f },
) {
    val icons = LocalDeskTargets.current[tile]?.icons
    DeskArtwork(icons?.glow ?: plate, modifier, floating, hideArtwork, glow, spanX, spanY, frame, pressed, icons, haloScale) {
        drawLauncherGlyph(tile, Color.White.copy(alpha = it))
    }
}

@Composable
internal fun DeskArtwork(
    plate: Color, modifier: Modifier, floating: Boolean = false, hideArtwork: Boolean = false,
    glow: () -> Float = { 1f }, spanX: Int = 1, spanY: Int = 1, frame: DeskPlateFrame? = null,
    pressed: () -> Float = { 0f }, icons: DeskIconSet? = null, haloScale: () -> Float = { 1f },
    transitionMask: ((Size) -> Path)? = null,
    glyph: DrawScope.(Float) -> Unit,
) {
    // The resting halo can return while the moving artwork still covers it.
    val halo = if (floating) null else rememberLauncherHalo(plate)
    val extended = spanX > 1 || spanY > 1
    val style = LocalDeskStyle.current
    val profile = style.contourFor(spanX, spanY)
    val oval = if (profile == DeskContour.Oval) remember { Path() } else null
    val contour = if (profile == DeskContour.Smooth) rememberCouiOpen17IconContour() else null
    val responsive = extended || frame != null
    val tint = if (responsive && icons == null) remember {
        launcherTint()
    } else null
    val images = if (icons != null) remember { DeskIconLayers() } else null
    Canvas(modifier) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val base = style.iconDp.dp.toPx()
        val radius = frame?.radius ?: if (responsive) style.plateRadius(size, base) else size.width * style.radiusDp / style.iconDp
        val mask = transitionMask?.invoke(size) ?: contour?.invoke(Rect(Offset.Zero, size), radius)
            ?: oval?.apply { deskSquircle(size) }
        val bounds = if (responsive) size else Size(size.width, minOf(size.width, size.height))
        if (halo != null) {
            // The opening 1×1 plate grows a tail. Its halo stays on the
            // square source, also when a custom path overrides drawRoundRect.
            val box = Rect(Offset.Zero, bounds)
            val haloMask = if (bounds == size) mask else contour?.invoke(box, radius)
                ?: oval?.let { Path().apply { deskSquircle(bounds) } }
            halo.draw(this, box, glow(), radius, haloMask, haloScale())
        }
        if (hideArtwork) return@Canvas
        val corner = CornerRadius(radius)
        if (icons != null && images != null) {
            val target = icons[spanX, spanY]
            val old = if (frame?.changing == true) icons.at(frame.from) else target
            images.draw(drawContext.canvas.nativeCanvas, bounds, target, old, frame?.blend ?: 1f, icons.masks)
        } else {
            if (mask != null) drawPath(mask, plate) else drawRoundRect(plate, cornerRadius = corner)
            if (tint != null) {
                val strength = if (frame == null) 1f else {
                    val before = if (maxOf(frame.from.x, frame.from.y) > base + 1f) 1f else 0f
                    before + ((if (extended) 1f else 0f) - before) * frame.blend
                }
                if (mask != null) drawPath(mask, tint, alpha = strength)
                else drawRoundRect(tint, cornerRadius = corner, alpha = strength)
            }
            if (frame != null && frame.changing) {
                // BubbleTextView gives the old and new drawable the same live
                // bounds. Their native aspect ratios determine how the art stretches.
                val a = frame.from
                val b = frame.to
                if (frame.blend < 1f && a.x * b.y != a.y * b.x) {
                    drawResizeGlyph(a, 1f - frame.blend, glyph)
                    drawResizeGlyph(b, frame.blend, glyph)
                } else drawResizeGlyph(b, 1f, glyph)
            } else {
                val side = if (responsive) size.minDimension else size.width
                val scale = side * (34f / (54f * 24f))
                val inset = side * (10f / 54f)
                withTransform({
                    if (responsive) translate(inset + (size.width - side) / 2f, inset + (size.height - side) / 2f)
                    else translate(inset, inset)
                    scale(scale, scale, Offset.Zero)
                }) { glyph(1f) }
            }
        }
        val shade = pressed()
        if (shade > 0f) {
            if (mask != null) drawPath(mask, Color.Black, alpha = .4f * shade)
            else drawRoundRect(Color.Black, cornerRadius = corner, alpha = .4f * shade)
        }
    }
}

private val iconStroke = Stroke(1.7f, cap = StrokeCap.Round)
private val sliderStroke = Stroke(1.8f, cap = StrokeCap.Round)

private fun DrawScope.drawResizeGlyph(format: Offset, alpha: Float, glyph: DrawScope.(Float) -> Unit) {
    if (alpha <= 0f) return
    val unit = minOf(format.x, format.y) * (34f / (54f * 24f))
    val x = unit * size.width / format.x
    val y = unit * size.height / format.y
    withTransform({
        translate(center.x - 12f * x, center.y - 12f * y)
        scale(x, y, Offset.Zero)
    }) { glyph(alpha) }
}

internal fun DrawScope.drawLauncherGlyph(tile: FeatureTile, ink: Color) {
    when (tile) {
        FeatureTile.Display -> {
            drawRoundRect(ink, Offset(5f, 2f), Size(14f, 20f), CornerRadius(3f), style = iconStroke)
            drawLine(ink, Offset(10f, 19f), Offset(14f, 19f), iconStroke.width, StrokeCap.Round)
        }
        FeatureTile.Update -> {
            drawCircle(ink, 9.5f, Offset(12f, 12f), style = iconStroke)
            val tip = Offset(12f, 7f)
            drawLine(ink, tip, Offset(8f, 11f), iconStroke.width, StrokeCap.Round)
            drawLine(ink, tip, Offset(16f, 11f), iconStroke.width, StrokeCap.Round)
            drawLine(ink, tip, Offset(12f, 17f), iconStroke.width, StrokeCap.Round)
        }
        FeatureTile.AppSettings -> {
            drawSlider(ink, 8.5f, 6f)
            drawSlider(ink, 15.5f, 12f)
            drawSlider(ink, 8.5f, 18f)
        }
        else -> {
            // A package drawable is loaded off the UI thread.
            repeat(4) { i ->
                drawRoundRect(ink, Offset(5f + 8f * (i % 2), 5f + 8f * (i / 2)), Size(6f, 6f), CornerRadius(1.5f))
            }
        }
    }
}

private fun DrawScope.drawSlider(ink: Color, x: Float, y: Float) {
    drawLine(ink, Offset(3f, y), Offset(x - 2.5f, y), sliderStroke.width, StrokeCap.Round)
    drawLine(ink, Offset(x + 2.5f, y), Offset(21f, y), sliderStroke.width, StrokeCap.Round)
    drawCircle(ink, 2.5f, Offset(x, y), style = sliderStroke)
}
