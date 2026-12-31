package com.mi.oruviax.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

// FolderPreviewItemAnim drives scale and both translations with the same
// ObjectAnimator fraction. Work in grid-local pixels so scrolling moves both ends.
private val changeEase = Easing { (.5 - .5 * cos(PI * it)).toFloat() }
internal val deskDissolveSpec = tween<Float>(200, easing = changeEase)

internal class DeskIconChange(
    val from: Rect, val to: Rect, val source: DeskItem, val morph: Boolean,
    val progress: Animatable<Float, AnimationVector1D> = Animatable(0f),
) {
    val extent get() = lerp(from.size, to.size, progress.value)
    val spec get() = if (source.folder) deskDissolveSpec else tween<Float>(350, easing = changeEase)
}

// Resolve Launcher3's final index -1 to the actual single cell, even for a
// wide, tall or highlighted folder. Both rectangles are local to the plate.
internal fun DeskMetrics.lastItemChange(
    folder: DeskItem, target: DeskItem, style: DeskStyle, density: Density,
    progress: Animatable<Float, AnimationVector1D>,
): DeskIconChange {
    val plate = localPlate(folder)
    val start = folder.memberBounds(0, style, density, Rect(Offset.Zero, plate.size), rtl)
    val end = localPlate(target)
    // The grid centres the two plates independently, including odd margins.
    val dx = end.left.roundToInt() - plate.left.roundToInt()
    val destination = Rect(Offset(dx.toFloat(), end.top - plate.top), end.size)
    return DeskIconChange(start, destination, folder, morph = false, progress = progress)
}

internal fun Modifier.deskIconChange(move: DeskIconChange?): Modifier {
    if (move == null) return this
    return graphicsLayer {
        val remaining = 1f - move.progress.value
        val origin = move.to
        val target = move.from
        val delta = (target.center - origin.center) * remaining
        translationX = delta.x
        translationY = delta.y
        scaleX = 1f + (target.width / origin.width - 1f) * remaining
        scaleY = 1f + (target.height / origin.height - 1f) * remaining
    }
}

// DragOverViewHelper uses integer translations relative to the original icon
// centre. A compact icon retains its fractional drawable scale. Extended icons
// use SizeSpacingConfig's pixel-rounded preview side and integer drawable bounds.
internal class DeskReceiver(
    val original: Size, private val item: DeskItem, style: DeskStyle, base: Float,
    minimumPadding: Int, rtl: Boolean,
) {
    private val identity = Offset(1f, 1f)
    private val targetScale: Offset
    private val targetOffset: Offset
    private val scale = Animatable(identity, Offset.VectorConverter)
    private val translation = Animatable(Offset.Zero, Offset.VectorConverter)
    val blend = Animatable(0f)
    val growth = Animatable(1f)
    private var delegated = false
    val atRest by derivedStateOf {
        scale.value == identity && translation.value == Offset.Zero && blend.value == 0f &&
            growth.value == 1f && !scale.isRunning && !translation.isRunning && !blend.isRunning
    }

    init {
        val w = original.width
        val h = original.height
        val edge: Float
        val padX: Float
        val padY: Float
        val gap: Float
        if (item.smallFolder) {
            val rectangle = style.corner <= 0
            edge = w * if (rectangle) .2f else .18f
            val factor = if (rectangle) .38f else .2f
            padX = (w - 3f * edge) / (2f + 6f * factor)
            padY = padX
            gap = padX * factor
        } else {
            val square = item.w == item.h
            val span = if (square) minOf(w, h) else maxOf(w, h)
            val nominal = base * if (style.corner == 2) .63f else .67f
            val pad = ((span - 3f * nominal) / 6f).roundToInt().coerceAtLeast(minimumPadding)
            edge = ((span - 6f * pad) / 3f).roundToInt().coerceAtLeast(1).toFloat()
            gap = (2f / 3f * pad).toInt().toFloat()
            fun inset(axis: Float, longAxis: Boolean) = when {
                square -> ((axis - 4f * pad - 3f * edge) / 2f).roundToInt()
                longAxis -> pad
                else -> ((axis - (span - 2f * pad) / 3f) / 2f).toInt()
            }.toFloat()
            padX = inset(w, item.w > item.h)
            padY = inset(h, item.h > item.w)
        }
        targetScale = Offset(edge / w, edge / h)
        val x = (((targetScale.x - 1f) * w) / 2f + padX + gap).toInt()
        val y = (((targetScale.y - 1f) * h) / 2f + padY + gap).toInt()
        targetOffset = Offset(if (rtl) -x.toFloat() else x.toFloat(), y.toFloat())
    }

    val extent: Size get() {
        val sx = original.width * scale.value.x
        val sy = original.height * scale.value.y
        return if (item.smallFolder) Size(sx, sy) else Size(
            sx.toInt().coerceAtLeast(1).toFloat(), sy.toInt().coerceAtLeast(1).toFloat())
    }

    fun transform(layer: GraphicsLayerScope) = with(layer) {
        val live = extent
        scaleX = live.width / original.width
        scaleY = live.height / original.height
        // DrawableInDragIcon centres its new bounds with integer division.
        translationX = translation.value.x - if (item.smallFolder) 0f else (original.width - live.width) % 2f / 2f
        translationY = translation.value.y - if (item.smallFolder) 0f else (original.height - live.height) % 2f / 2f
    }

    suspend fun animate(accepting: Boolean): Unit = coroutineScope {
        // animateScale reads the previous delegate span before onAnimationStart
        // attaches the plate. A newly created background always starts at 70 ms.
        val duration = if (delegated) item.acceptMillis else 70
        delegated = true
        val plate = if (accepting) item.acceptScale else 1f
        val size = if (accepting) targetScale else identity
        val position = if (accepting) targetOffset else Offset.Zero
        val mix = if (accepting && !item.smallFolder) 1f else 0f
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
            growth.snapTo(plate)
            scale.snapTo(size)
            translation.snapTo(position)
            blend.snapTo(mix)
            return@coroutineScope
        }
        launch {
            growth.animateTo(plate, tween(duration, easing = folderAcceptEase))
        }
        val spec = if (item.smallFolder) tween<Offset>(300, easing = CubicBezierEasing(0f, 0f, .1f, 1f))
            else spring(1f, 246.74f, visibilityThreshold = Offset(.00075f, .00075f))
        launch { scale.animateTo(size, spec) }
        launch { translation.animateTo(position, spec) }
        if (!item.smallFolder) {
            blend.animateTo(mix, spring(1f, 246.74f, visibilityThreshold = .00075f))
        }
    }
}

@Composable
internal fun rememberDeskReceiver(item: DeskItem, grid: DeskMetrics, drag: DeskDrag?): DeskReceiver? {
    if (drag == null || item.id in drag.moving) return null
    val accepting = drag.destination == null && drag.hover == item.id
    if (!accepting && item.id !in drag.receivers) return null
    val density = LocalDensity.current
    val style = LocalDeskStyle.current
    val move = remember(drag, item.id, item.w, item.h, grid) {
        DeskReceiver(grid.localPlate(item).size, item, style, grid.side,
            (4.5f * density.density).roundToInt(), grid.rtl)
    }
    LaunchedEffect(move) {
        drag.receivers[item.id] = move
        // Retarget the running Animatables so rapidly leaving and re-entering
        // preserves each spring's instantaneous velocity.
        snapshotFlow { drag.destination == null && drag.hover == item.id }
            .collect { active -> launch { move.animate(active) } }
    }
    return move.takeIf { accepting || !it.atRest }
}

private class GridHistory(var last: DeskLayout)

@Composable
internal fun rememberDeskIconChanges(
    grid: DeskMetrics, layout: DeskLayout, style: DeskStyle, drag: DeskDrag?,
): Map<String, DeskIconChange> {
    val density = LocalDensity.current
    val history = remember(grid) { GridHistory(layout) }
    val moves = remember(grid, layout) {
        val before = history.last
        if (before === layout) emptyMap() else buildMap {
            for (target in layout.items) {
                for ((rank, id) in target.members.withIndex()) {
                    // The floating drag layer already owns the picked members.
                    if (drag != null && id in drag.moving) continue
                    val source = before.items.firstOrNull { id in it.members } ?: continue
                    // The last member already travelled on the source plate.
                    // Do not replay the manual disband when its new key appears.
                    if (source.lastInFolder || source.folder == target.folder) continue
                    // performCreateAnimation places the receiver directly in
                    // slot zero. Only performCreateAnimationBatch starts the
                    // extra 350 ms FolderPreviewItemAnim with the 1×1 artwork.
                    // A toolbar group has no floating drag layer or receiver.
                    // Its selected icons all travel from their desktop bounds.
                    if (!source.folder && drag != null &&
                        (rank != 0 || drag.ids.size < 2 || drag.hover != id)) continue
                    val plate = grid.localPlate(source)
                    val from = if (source.folder || drag == null)
                        source.memberBounds(source.members.indexOf(id), style, density, plate, grid.rtl)
                    else Rect(plate.center, grid.side / 2f)
                    val to = target.memberBounds(rank, style, density, grid.localPlate(target), grid.rtl)
                    val morph = drag == null && !source.folder && !source.smallFolder
                    if (!from.isEmpty && !to.isEmpty) put(id, DeskIconChange(from, to, source, morph))
                }
            }
        }
    }
    SideEffect { history.last = layout }
    if (moves.isEmpty()) return emptyMap()
    var finished by remember(moves) { mutableStateOf(false) }
    LaunchedEffect(moves) {
        coroutineScope {
            moves.values.forEach { move ->
                launch { move.progress.animateTo(1f, move.spec) }
            }
        }
        finished = true
    }
    return if (finished) emptyMap() else moves
}

// Keep one non-interactive glass plate under the departing members. The old
// folder may have several members, or may still exist after extracting one.
@Composable
internal fun DeskOutgoingPlates(grid: DeskMetrics, layout: DeskLayout, moves: Map<String, DeskIconChange>) {
    if (moves.isEmpty()) return
    val density = LocalDensity.current
    for (move in moves.values.distinctBy { it.source.id }) {
        val source = move.source
        if (!source.folder || layout.items.any { it.id == source.id }) continue
        val bounds = grid.localPlate(source)
        FolderPlate(source, LocalDeskStyle.current.deskOutline(source),
            Modifier.absoluteOffset { IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()) }
                .size(with(density) { bounds.width.toDp() }, with(density) { bounds.height.toDp() })
                .graphicsLayer { alpha = 1f - move.progress.value }
                .testTag("deskOutgoing-" + source.id))
    }
}

internal val DeskItem.acceptScale get() = if (smallFolder) 1.08f else 1.03f
internal val DeskItem.acceptMillis get() = if (smallFolder) 70 else 433

@Composable
internal fun BoxScope.DeskGroupPreview(item: DeskItem, receiver: DeskReceiver, accepting: Boolean) {
    if (!accepting && receiver.growth.value == 1f) return
    val outline = LocalDeskStyle.current.deskOutline(item)
    FolderPlate(item, outline, Modifier.matchParentSize().graphicsLayer {
        scaleX = receiver.growth.value
        scaleY = scaleX
    }.testTag("deskAccept-" + item.id))
}
