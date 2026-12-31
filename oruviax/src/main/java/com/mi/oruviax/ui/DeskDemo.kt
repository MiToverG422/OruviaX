package com.mi.oruviax.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.mi.oruviax.R

private val demoColors = listOf(
    Color(0xff657189), Color(0xff2699fa), Color(0xff7959ed), Color.Transparent,
    Color(0xff22ba92), Color(0xffffaa22), Color(0xff39bf68), Color(0xff2683ff),
    Color(0xffec6259), Color(0xffea5788),
)

// Keep the folder visible and samples in their own row throughout reflow.
// Four columns retain the usual camera, weather, clock, tools order.
private val demoRows = arrayOf(
    intArrayOf(0, 3, 4, 5),
    intArrayOf(0, 1, 3, 4, 5, 6),
    intArrayOf(0, 1, 2, 3, 4, 5, 6, 7),
    intArrayOf(0, 1, 2, 3, 8, 4, 5, 6, 7, 9),
)

/** Two rows of illustrations. No feature IDs, saved items, input handlers or launch anchors. */
@Composable
internal fun DeskDemo(modifier: Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val spec = deskGridSpec()
        val (grid, style) = spec
        val names = stringArrayResource(R.array.desk_demo_labels)
        val pitch = animateFloatAsState(grid.cell.height, tween(220), label = "Row pitch")
        val motion = rememberDemoMotion(spec)
        // Keep the halo renderer until its opacity reaches zero. Strength is read
        // during drawing, so fading the glow never remeasures the entire grid.
        val glowing by remember(motion) { derivedStateOf { motion.glow.value > 0f } }
        val drawing = if (glowing && !style.iconGlow) style.copy(iconGlow = true) else style
        CompositionLocalProvider(LocalDeskStyle provides drawing) {
            Box(Modifier.fillMaxSize().graphicsLayer {
                val fit = (size.height / (2 * pitch.value.coerceAtLeast(1f))).coerceAtMost(1f)
                scaleX = fit
                scaleY = fit
            }, contentAlignment = Alignment.Center) {
                for (index in demoColors.indices) key(index) {
                    DemoCell(index, names[index], spec, motion)
                }
            }
        }
    }
}

private class DemoMotion(
    val side: State<Float>, val inset: State<Float>, val font: State<Float>,
    val labels: State<Float>, val glow: State<Float>, val corner: State<Float>,
    val mask: ((Size) -> Path)?,
)

private val DeskMetrics.centerInset get() = top + (side - cell.height) * .5f

@Composable
private fun rememberDemoMotion(spec: DeskGridSpec): DemoMotion {
    val (grid, style) = spec
    val side = animateFloatAsState(grid.side, spring(dampingRatio = 1f, stiffness = 1800f),
        visibilityThreshold = .1f, label = "Preview icon size")
    val inset = animateFloatAsState(grid.centerInset, tween(160), label = "Icon inset")
    val font = animateFloatAsState(style.namePx(LocalDensity.current.density).toFloat(), tween(160), label = "Name size")
    val labels = animateFloatAsState(if (style.hideLabels) 0f else 1f, tween(150), label = "Names")
    val glow = animateFloatAsState(if (style.iconGlow) 1f else 0f, tween(180), label = "Glow")
    val corner = animateFloatAsState(style.corner.toFloat(), tween(210), label = "Icon contour")
    val mask = rememberDemoContour(corner, style.corner)
    return remember(side, inset, font, labels, glow, corner, mask) {
        DemoMotion(side, inset, font, labels, glow, corner, mask)
    }
}

@Composable
private fun DemoCell(index: Int, name: String, spec: DeskGridSpec, motion: DemoMotion) {
    val (grid, style, gap, text) = spec
    val slot = demoRows[grid.columns - 2].indexOf(index)
    val visible = slot >= 0
    // Both animations belong to this slot for its entire lifetime, including
    // interrupted exits. Never interleave Float and Offset remembers in a loop.
    val presence = animateFloatAsState(if (visible) 1f else 0f,
        if (visible) tween(145, delayMillis = 75) else tween(100), label = "Cell visibility")
    // An exiting sample stays in its original row as space closes around it.
    val columns = if (visible) grid.columns else if (index >= 8) 5 else 4
    val placement = if (visible) slot else demoRows[columns - 2].indexOf(index)
    val pitch = grid.cell.width * grid.columns / columns
    val center = animateOffsetAsState(
        Offset((placement % columns - (columns - 1) * .5f) * pitch,
            (placement / columns - .5f) * grid.cell.height),
        tween(220), label = "Preview cell",
    )
    // Keep the ten lightweight samples mounted. An interrupted switch can
    // reuse its text layout and render layers without rebuilding a subtree.
    val semantics = if (visible) Modifier else Modifier.clearAndSetSemantics { hideFromAccessibility() }

    val density = LocalDensity.current
    val width = with(density) { grid.cell.width.toDp() }
    val height = with(density) { grid.cell.height.toDp() }
    val namePx = style.namePx(density.density).toFloat()
    // Measure the final geometry just once per setting change. Frame updates
    // only translate/scale existing layers, including the label and folder.
    val tag = if (visible) slot.toString() else "leaving-$index"
    Column(semantics.requiredSize(width, height)
        .graphicsLayer {
            translationX = if (grid.rtl) -center.value.x else center.value.x
            translationY = center.value.y
            alpha = presence.value
            scaleX = .65f + .35f * presence.value
            scaleY = scaleX
        }.testTag("deskDemoCell-$tag"), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(with(density) { grid.top.toDp() }))
        val art = Modifier.size(with(density) { grid.side.toDp() }).graphicsLayer {
            scaleX = motion.side.value / grid.side.coerceAtLeast(1f)
            scaleY = scaleX
            translationY = motion.inset.value - grid.centerInset
        }.testTag("deskDemoPlate-$tag")
        if (index == 3) DemoFolder(art, motion.mask, motion.corner)
        else DemoArt(index, art, motion.mask, motion.glow)

        val withLabel by remember(motion.labels) { derivedStateOf { motion.labels.value > 0f } }
        if (!style.hideLabels || withLabel) DeskLabelText(name, text, gap,
            Modifier.wrapContentHeight(Alignment.Top, unbounded = true).fillMaxWidth().graphicsLayer {
                transformOrigin = TransformOrigin(.5f, 0f)
                scaleX = motion.font.value / namePx
                scaleY = scaleX
                alpha = motion.labels.value
                translationY = motion.inset.value - grid.centerInset + (motion.side.value - grid.side) * .5f +
                    (motion.labels.value - 1f) * 4.dp.toPx()
            })
    }
}

@Composable
private fun DemoFolder(modifier: Modifier, mask: ((Size) -> Path)?, position: State<Float>) {
    val corner = position.value
    val style = LocalDeskStyle.current
    val examples = remember { listOf(1, 4, 5, 8, 2, 9) }
    val item = remember { DeskItem("demo", 0, 0, members = examples.map { "demo$it" }) }
    BoxWithConstraints(modifier) {
        val shape = if (mask == null) style.deskOutline(item)
            else remember(mask, corner) { GenericShape { size, _ -> addPath(mask(size)) } }
        // Fade just the material. The miniature icons keep moving on a single layer.
        Crossfade(style.folderBlur to style.folderLight, Modifier.matchParentSize().testTag("deskDemoFolder"),
            animationSpec = tween(180), label = "Folder material") { (blur, light) ->
            CompositionLocalProvider(LocalDeskStyle provides style.copy(folderBlur = blur, folderLight = light)) {
                FolderPlate(item, shape, Modifier.fillMaxSize())
            }
        }
        val square = PreviewGrid(item, style.copy(corner = 0), maxWidth, maxHeight)
        val rounded = PreviewGrid(item, style.copy(corner = 1), maxWidth, maxHeight)
        val fraction = corner.coerceIn(0f, 1f)
        val edge = lerp(square.edge, rounded.edge, fraction)
        examples.forEachIndexed { rank, sample ->
            val x = lerp(square.left(rank), rounded.left(rank), fraction)
            val y = lerp(square.top(rank), rounded.top(rank), fraction)
            DemoArt(sample, Modifier.offset(x, y).size(edge), mask, mini = true)
        }
    }
}

@Composable
private fun DemoArt(
    index: Int, modifier: Modifier, mask: ((Size) -> Path)?, glow: State<Float>? = null, mini: Boolean = false,
) {
    DeskArtwork(demoColors[index], modifier, floating = mini, glow = { glow?.value ?: 1f }, transitionMask = mask) {
        sampleGlyph(index)
    }
}

private val line = Stroke(1.8f, cap = StrokeCap.Round)
private val white = Color.White

// Original illustrations in the same 24-unit viewport as the feature icons.
private fun DrawScope.sampleGlyph(index: Int) {
    fun stroke(a: Float, b: Float, x: Float, y: Float, color: Color = white) =
        drawLine(color, Offset(a, b), Offset(x, y), 1.8f, StrokeCap.Round)
    when (index) {
        0 -> {
            drawRoundRect(white, Offset(2f, 5.5f), Size(20f, 15f), CornerRadius(4f))
            drawRoundRect(white, Offset(8f, 3f), Size(8f, 5f), CornerRadius(2f))
            drawCircle(demoColors[0], 5.4f, Offset(12f, 13f))
            drawCircle(Color(0xffa9d4ff), 2.8f, Offset(12f, 13f))
            drawCircle(white, 1.1f, Offset(11f, 12f))
        }
        1 -> {
            drawCircle(Color(0xffffd257), 5.8f, Offset(15.5f, 8.2f))
            drawCircle(white, 4.6f, Offset(6.5f, 15f))
            drawCircle(white, 5.6f, Offset(12f, 13f))
            drawRoundRect(white, Offset(4f, 12f), Size(18f, 7.6f), CornerRadius(4f))
        }
        2 -> {
            drawCircle(white, 9.5f, Offset(12f, 12f), style = line)
            stroke(12f, 6f, 12f, 12f)
            stroke(12f, 12f, 16f, 15f)
        }
        4 -> {
            drawRoundRect(white, Offset(2f, 3f), Size(20f, 18f), CornerRadius(4f))
            drawCircle(Color(0xffffbf37), 2.4f, Offset(8f, 8f))
            drawPath(Path().apply {
                moveTo(4f, 18f); lineTo(9f, 12f); lineTo(12f, 15f)
                lineTo(16f, 10f); lineTo(20f, 18f); close()
            }, demoColors[4])
        }
        5 -> {
            drawRoundRect(white, Offset(4f, 2f), Size(16f, 20f), CornerRadius(3f))
            for (y in listOf(8f, 12f, 16f)) stroke(8f, y, if (y == 16f) 12f else 16f, y, demoColors[5])
        }
        6 -> {
            drawRoundRect(white, Offset(2f, 3f), Size(20f, 16f), CornerRadius(7f))
            drawPath(Path().apply { moveTo(6f, 16f); lineTo(5f, 22f); lineTo(13f, 17f); close() }, white)
            for (x in listOf(7f, 12f, 17f)) drawCircle(demoColors[6], 1.1f, Offset(x, 11f))
        }
        7 -> {
            drawRoundRect(white, Offset(2f, 4f), Size(20f, 16f), CornerRadius(4f))
            stroke(3f, 7f, 12f, 13f, demoColors[7])
            stroke(12f, 13f, 21f, 7f, demoColors[7])
        }
        8 -> {
            drawRoundRect(white, Offset(3f, 5f), Size(18f, 16f), CornerRadius(3f))
            stroke(8f, 3f, 8f, 6f); stroke(16f, 3f, 16f, 6f)
            for (x in listOf(8f, 12f, 16f)) for (y in listOf(11f, 15f))
                drawCircle(demoColors[8], 1.2f, Offset(x, y))
        }
        9 -> {
            stroke(9f, 6f, 19f, 4f); stroke(9f, 8f, 19f, 6f)
            for (x in listOf(9f, 19f)) {
                val y = if (x == 9f) 18f else 16f
                stroke(x, y - 12f, x, y)
                drawCircle(white, 3.3f, Offset(x - 2.5f, y))
            }
        }
    }
}
