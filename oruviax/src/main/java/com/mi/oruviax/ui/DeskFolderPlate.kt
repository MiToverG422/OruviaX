package com.mi.oruviax.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onLayoutRectChanged
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.mi.couiopen17.CouiOpen17Theme
import com.mi.couiopen17.LocalCouiOpen17Effects
import com.mi.couiopen17.rememberCouiOpen17FolderBlur
import com.mi.couiopen17.rememberCouiOpen17FolderLight
import com.mi.couiopen17.rememberCouiOpen17IconContour
import kotlin.math.roundToInt

// Resize the sampler, outline and clip together. Scaling the completed glass
// would distort the wallpaper and stroke on 2×1 and 1×2 folders.
internal fun Modifier.dissolvingPlate(move: DeskIconChange?): Modifier {
    if (move == null) return this
    return layout { measurable, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val bounds = lerp(Rect(0f, 0f, w.toFloat(), h.toFloat()), move.to, move.progress.value)
        val content = measurable.measure(Constraints.fixed(bounds.width.roundToInt(), bounds.height.roundToInt()))
        layout(w, h) { content.place(bounds.left.roundToInt(), bounds.top.roundToInt()) }
    }
}

// Launcher GlassEffectType chooses its B+ stroke by *width*, including 1x2.
// The service scene IDs (2 / 15 / 16 / 1) do not represent blur radii.
private val singleColumn = Brush.verticalGradient(
    .02f to Color(0x64FFFFFF), .20f to Color(0x1EFFFFFF), .50f to Color(0x14FFFFFF),
    .85f to Color(0x1EFFFFFF), .98f to Color(0x64FFFFFF),
)
private val doubleColumn = Brush.verticalGradient(
    .02f to Color(0x64FFFFFF), .04f to Color(0x32FFFFFF), .50f to Color(0x0AFFFFFF),
    .95f to Color(0x32FFFFFF), .98f to Color(0x64FFFFFF),
)

@Composable
private fun Modifier.folderLight(item: DeskItem, style: DeskStyle, liveRadius: Float?): Modifier {
    val profile = style.contourFor(item.w, item.h)
    val light = rememberCouiOpen17FolderLight(item.w, item.h)
    if (light != null) return graphicsLayer {
        val half = size.minDimension / 2f
        val radius = when (profile) {
            DeskContour.Round -> liveRadius ?: half
            DeskContour.Oval -> half
            DeskContour.Smooth -> liveRadius ?: style.plateRadius(size, style.iconDp.dp.toPx())
        }
        val weight = when (profile) {
            DeskContour.Round -> 1f
            DeskContour.Oval -> .99f
            DeskContour.Smooth -> 3f
        }
        // The visible path retains its true radius. Launcher expands only
        // the shader radius by one physical pixel for edge antialiasing.
        renderEffect = if (half > 0f) light(size, minOf(half, radius + minOf(1f, radius)), weight) else null
    }
    // GlassDrawable B+: inset both the path and the radius, keeping the
    // gradient anchored to the full bounds. No second stroke over A+.
    val contour = rememberCouiOpen17IconContour()
    val brush = if (item.w == 2) doubleColumn else singleColumn
    return drawWithCache {
        val width = minOf(.8.dp.toPx(), size.minDimension)
        val inset = width * .5f
        val bounds = Rect(Offset.Zero, size).deflate(inset)
        val radius = ((liveRadius ?: style.plateRadius(size, style.iconDp.dp.toPx())) - inset).coerceAtLeast(0f)
        val path = when (profile) {
            DeskContour.Smooth -> contour(bounds, radius)
            DeskContour.Oval -> Path().apply { deskSquircle(size, -inset) }
            DeskContour.Round -> null
        }
        val stroke = Stroke(width)
        onDrawWithContent {
            drawContent()
            if (path != null) drawPath(path, brush, style = stroke)
            else drawRoundRect(brush, bounds.topLeft, bounds.size, CornerRadius(radius), style = stroke)
        }
    }
}

// A graphicsLayer can move and scale a folder without remeasuring its
// contents. Map the shared wallpaper into the padded sampler on those frames too.
private class FolderSample(private val source: LayoutCoordinates) {
    var transform by mutableStateOf<Matrix?>(null)
        private set
    private var target: LayoutCoordinates? = null

    fun update(current: LayoutCoordinates? = target) {
        target = current
        if (current == null || !current.isAttached || !source.isAttached) {
            transform = null
            return
        }
        val next = Matrix()
        current.transformFrom(source, next)
        if (!next.values.contentEquals(transform?.values)) {
            transform = next.takeIf { it.values.all(Float::isFinite) }
        }
    }
}

/** Sample only the shared wallpaper. Blur the surrounding pixels *before*
 * cropping to the folder, so the filter never stretches a clipped corner. */
@Composable
internal fun FolderPlate(item: DeskItem, shape: Shape, modifier: Modifier, radius: Float? = null) {
    if (!LocalAppearance.current.supportsFeatureBackground) {
        val color = if (LocalAppearance.current.style == UiStyle.MD3E)
            MaterialTheme.colorScheme.surfaceContainerHighest else CouiOpen17Theme.card
        Spacer(modifier.clip(shape).drawBehind { drawRect(color) })
        return
    }
    val dark = CouiOpen17Theme.isDark
    val effects = LocalCouiOpen17Effects.current
    val style = LocalDeskStyle.current
    val depth = LocalDeskDepth.current
    val wallpaper = depth?.wallpaper
    val source = depth?.wallpaperBounds
    val editor = depth?.editor
    val light = style.folderLight && effects.outline && editor?.resize?.item?.id != item.id &&
        editor?.focus != item.id
    val frame = modifier.clip(shape)
    val canSample = style.folderBlur && effects.backgroundBlur && source != null && wallpaper != null
    val fallback = if (dark) Color(0x66999999) else Color(0x66A6A6A6)
    Box(if (light) frame.folderLight(item, style, radius) else frame) {
        if (!canSample) {
            Spacer(Modifier.matchParentSize().drawBehind { drawRect(fallback) })
            return@Box
        }
        val blur = rememberCouiOpen17FolderBlur()
        val sample = remember(source, wallpaper) { FolderSample(source) }
        Spacer(Modifier.matchParentSize().layout { measurable, constraints ->
            val pad = 180
            val w = constraints.maxWidth
            val h = constraints.maxHeight
            val content = measurable.measure(Constraints.fixed(w + 2 * pad, h + 2 * pad))
            layout(w, h) { content.place(-pad, -pad) }
        }.onGloballyPositioned(sample::update)
        .onLayoutRectChanged(throttleMillis = 0, debounceMillis = 0) { sample.update() }
        .graphicsLayer {
            compositingStrategy = CompositingStrategy.Offscreen
            renderEffect = if (sample.transform != null) blur(1f) else null
        }.drawBehind {
            val matrix = sample.transform
            if (matrix == null || wallpaper.size.width <= 0 || !source.isAttached) {
                drawRect(fallback)
                return@drawBehind
            }
            withTransform({ transform(matrix) }) { drawLayer(wallpaper) }
            // BlurUtils mode 2 applies luminosity and then color dodge.
            drawRect(if (dark) Color(0x66526366) else Color(0x1A000000), blendMode = BlendMode.Luminosity)
            if (dark) drawRect(Color(0xFF333333), blendMode = BlendMode.ColorDodge)
        })
    }
}
