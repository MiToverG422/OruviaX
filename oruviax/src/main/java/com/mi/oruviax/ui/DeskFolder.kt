package com.mi.oruviax.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndSelectAll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import com.mi.couiopen17.CouiOpen17Theme
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.mi.couiopen17.rememberCouiOpen17FocusBlur
import com.mi.oruviax.R
import com.mi.oruviax.ui.navigation.LocalFeatureOwner
import com.mi.couiopen17.rememberCouiOpen17IconContour
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt

// BigFolderGridOrganizer reserves the last slot for a stack only on overflow.
// Its first four children are a static summary; they are live on the next page.
private data class PreviewPage(val direct: List<String>, val stack: List<String>, val hero: Boolean)

internal val DeskItem.smallFolder get() = w == 1 && h == 1
private val DeskItem.fourGrid get() = w == 2 && h == 2 && style == 1
private val DeskItem.previewColumns get() = if (fourGrid) 2 else if (!smallFolder && w == 1) 1 else 3
private val DeskItem.previewRows get() = if (fourGrid) 2 else if (!smallFolder && h == 1) 1 else 3
private val compactOval = GenericShape { size, _ -> deskSquircle(size) }
internal val folderAcceptEase = CubicBezierEasing(0f, 0f, .2f, 1f)

@Composable
internal fun DeskStyle.deskOutline(item: DeskItem, radius: Float? = null): androidx.compose.ui.graphics.Shape {
    when (contourFor(item.w, item.h)) {
        DeskContour.Round -> return if (radius == null) CircleShape else RoundedCornerShape(radius)
        DeskContour.Oval -> return compactOval
        DeskContour.Smooth -> Unit
    }
    val contour = rememberCouiOpen17IconContour()
    val base = with(LocalDensity.current) { iconDp.dp.toPx() }
    return remember(contour, base, this, radius) {
        GenericShape { size, _ -> addPath(contour(Rect(Offset.Zero, size), radius ?: plateRadius(size, base))) }
    }
}

// .301 SizeSpacingConfig. Both the compact preview and the expanded child
// trajectories must use the same cells, including the enlarged first slot.
internal class PreviewGrid(
    item: DeskItem, style: DeskStyle, width: Dp, height: Dp,
) {
    private val columns = item.previewColumns
    private val rows = item.previewRows
    private val count = maxOf(columns, rows)
    private val small = item.smallFolder
    private val rectangle = style.corner <= 0
    private val gapFactor = when {
        small -> if (rectangle) .38f else .2f
        item.fourGrid -> .75f
        else -> 2f / 3f
    }
    private val iconSize = when {
        small -> minOf(width, height) * if (rectangle) .2f else .18f
        item.fourGrid -> style.iconDp.dp
        else -> style.iconDp.dp * if (style.corner == 2) .63f else .67f
    }
    private val span = when {
        columns == rows -> minOf(width, height)
        columns > rows -> width
        else -> height
    }
    private val factor = 2f + gapFactor * 2 * count
    private val padding = ((span - iconSize * count) / factor)
        .coerceAtLeast(if (small) 0.dp else if (item.fourGrid) 7.dp else 4.5.dp)
        .coerceAtMost(span / factor)
    val edge = minOf((span - padding * factor) / count, width, height).coerceAtLeast(1.dp)
    private val stride = edge + padding * (2f * gapFactor)
    private val dx = (width - edge - stride * (columns - 1)) / 2
    private val dy = (height - edge - stride * (rows - 1)) / 2

    fun cell(rank: Int, hero: Boolean) = if (!hero) rank else when (rank) {
        0 -> 0
        1 -> 2
        else -> rank + 3
    }
    fun side(rank: Int, hero: Boolean) = if (hero && rank == 0) edge + stride else edge
    fun left(cell: Int) = dx + stride * (cell % columns)
    fun top(cell: Int) = dy + stride * (cell / columns)

    fun bounds(density: Density, plate: Rect, rank: Int, hero: Boolean, rtl: Boolean): Rect = with(density) {
        val slot = cell(rank, hero).coerceAtMost(rows * columns - 1)
        val size = side(rank, hero).roundToPx().toFloat()
        val fromEdge = left(slot).roundToPx()
        val x = if (rtl) plate.right - fromEdge - size else plate.left + fromEdge
        val y = plate.top + top(slot).roundToPx()
        Rect(x, y, x + size, y + size)
    }

    val stackSide get() = (edge / 2 - 4.dp).coerceAtLeast(1.dp)
    fun stackOffset(index: Int) = 2.dp + (edge / 2) * index
    fun stackBounds(density: Density, plate: Rect, rank: Int, rtl: Boolean): Rect = with(density) {
        val last = rows * columns - 1
        val index = rank.coerceIn(0, 3)
        val dx = left(last).roundToPx() + stackOffset(index % 2).roundToPx()
        val dy = top(last).roundToPx() + stackOffset(index / 2).roundToPx()
        val size = stackSide.roundToPx().toFloat()
        val x = if (rtl) plate.right - dx - size else plate.left + dx
        val slot = Rect(x, plate.top + dy, x + size, plate.top + dy + size)
        if (rank < 4) slot else Rect(slot.center, size * .1f)
    }
}

// The expanded grid and the preview have different page capacities. During
// a close, use the expanded page's first member, including on a short last page.
private fun DeskItem.previewPage(start: Int): PreviewPage {
    val hero = w == 2 && h == 2 && style == 2 && start == 0
    val capacity = previewColumns * previewRows - if (hero) 3 else 0
    val stacked = !smallFolder && members.size - start > capacity
    val end = minOf(members.size, start + capacity - if (stacked) 1 else 0)
    val stack = if (stacked) members.subList(end, minOf(end + 4, members.size)) else emptyList()
    return PreviewPage(members.subList(start, end), stack, hero)
}

internal fun DeskItem.firstPreviewMembers(): List<String> {
    val page = previewPage(0)
    return page.direct + page.stack
}

private fun DeskItem.previewPages(): List<PreviewPage> = buildList {
    var start = 0
    do {
        val page = previewPage(start)
        add(page)
        start += page.direct.size
    } while (!smallFolder && start < members.size)
}

// A normal preview tile has a full-size halo. The summary in the last
// slot of an overflowing grid and all small-folder icons scale as a unit.
internal val DeskItem.fullHaloSlots: Int
    get() = if (smallFolder) 0 else previewPage(0).direct.size

// Use the same integer slot geometry for a desktop handoff and for opening a panel.
internal fun DeskItem.memberBounds(
    rank: Int, style: DeskStyle, density: Density, plate: Rect, rtl: Boolean, first: Int = 0,
): Rect = with(density) {
    if (!folder) return plate
    val page = previewPage(first)
    val grid = PreviewGrid(this@memberBounds, style, plate.width.toDp(), plate.height.toDp())
    if (smallFolder && rank >= page.direct.size) {
        val last = grid.bounds(density, plate, page.direct.lastIndex.coerceAtLeast(0), false, rtl)
        return Rect(last.center, last.width * .05f)
    }
    if (!smallFolder && page.stack.isNotEmpty() && rank >= page.direct.size)
        grid.stackBounds(density, plate, rank - page.direct.size, rtl)
    else grid.bounds(density, plate, rank, page.hero, rtl)
}

private data class FolderSlot(val left: Dp, val top: Dp, val side: Dp)
private class SlotHistory(var last: FolderSlot? = null)

// Start one conversion per layout change. Continuous drag widths and the
// settings preview still follow their live bounds without chasing a spring.
@Composable
private fun PreviewGrid.movingSlot(item: DeskItem, rank: Int, hero: Boolean): FolderSlot {
    val cell = cell(rank, hero)
    val target = FolderSlot(left(cell), top(cell), side(rank, hero))
    val history = remember { SlotHistory() }
    val from = remember(item.w, item.h, hero, item.fourGrid, rank) { history.last }
    val progress = remember(item.w, item.h, hero, item.fourGrid, rank) { Animatable(if (from == null) 1f else 0f) }
    if (from != null) {
        LaunchedEffect(progress) {
            progress.animateTo(1f, folderSpring(.15f, .45f))
        }
    }
    val t = progress.value
    val result = if (from == null || t == 1f) target else FolderSlot(
        lerp(from.left, target.left, t),
        lerp(from.top, target.top, t),
        lerp(from.side, target.side, t).coerceAtLeast(1.dp),
    )
    SideEffect { history.last = result }
    return result
}

@Composable
internal fun DeskFolderPreview(
    item: DeskItem,
    modifier: Modifier,
    editing: Boolean,
    onOpen: (() -> Unit)?,
    onSlot: ((String, LayoutCoordinates) -> Unit)? = null,
    changes: Map<String, DeskIconChange> = emptyMap(),
    radius: Float? = null,
    travelling: Boolean = false,
    dissolve: DeskIconChange? = null,
    icon: @Composable (String, Modifier) -> Unit,
) {
    val style = LocalDeskStyle.current
    val small = item.smallFolder
    // A change of layout also changes page capacity. Return to the first
    // page with the old cells before animating them into the new pattern.
    var shownStyle by remember(item.id, item.w, item.h) { mutableIntStateOf(item.style) }
    val preview = if (shownStyle == item.style) item else item.copy(style = shownStyle)
    val columns = preview.previewColumns
    val rows = preview.previewRows
    val pages = remember(preview) { preview.previewPages() }
    val editor = LocalDeskDepth.current?.editor
    val drag = editor?.drag
    val returning = editor?.previewReturn?.takeIf {
        onSlot != null && !travelling && !editing && drag == null && it.item == preview
    }
    // DragPreviewProvider draws the visible preview page without its indicator.
    // Keep the original pager on the grid so releasing does not reset it.
    val draggingFolder = onSlot == null && drag != null && item.id in drag.moving
    val pager = if (pages.size > 1 && !draggingFolder) rememberPagerState { pages.size } else null
    if (onSlot != null && editor != null && pager != null) {
        DisposableEffect(editor, item.id, pager) {
            editor.previewPagers[item.id] = pager
            onDispose { editor.previewPagers.remove(item.id, pager) }
        }
    }
    val dragPage = if (draggingFolder && pages.size > 1) remember(drag, item.id) {
        editor.previewPagers[item.id]?.currentPage ?: 0
    } else null
    // The expanded panel has already captured the current preview. Reset the
    // hidden pager so it cannot flash its old page after the return.
    if (travelling && pager != null) {
        LaunchedEffect(pager) { pager.scrollToPage(0) }
    } else if (item.style != shownStyle) {
        LaunchedEffect(item.style, pager) {
            if (pager != null && (pager.currentPage != 0 || pager.currentPageOffsetFraction != 0f)) {
                pager.animateScrollToPage(0, animationSpec = previewHomeSpec)
            }
            shownStyle = item.style
        }
    }
    val accepting = onSlot != null && drag != null && drag.hover == item.id && drag.destination == null
    // Workspace hands the same plate to the new folder, even on a quick UP
    // before the accept animation has reached its full scale.
    val growth = remember(item.id) {
        val first = item.members.first()
        val receiver = if (onSlot != null && drag != null && drag.hover == first && drag.destination != null)
            drag.receivers[first] else null
        Animatable(receiver?.growth?.value ?: 1f)
    }
    var delegated by remember(growth) { mutableStateOf(growth.value != 1f) }
    LaunchedEffect(growth, accepting, small) {
        val end = if (accepting) item.acceptScale else 1f
        val duration = if (accepting && !delegated) 70 else item.acceptMillis
        if (accepting) delegated = true
        if (growth.value != end) growth.animateTo(end, tween(duration, easing = folderAcceptEase))
    }
    val shape = style.deskOutline(item, radius)
    val open = stringResource(R.string.desk_folder_open)
    val name = item.title.ifBlank { stringResource(R.string.desk_folder) }
    // The folder in the drag overlay is just artwork, never a new touch target.
    val target = if (onOpen == null) modifier else modifier.semantics { contentDescription = name }
        .clickable(interactionSource = null, indication = null, role = Role.Button,
            onClickLabel = open, onClick = onOpen)
    BoxWithConstraints(target) {
        // The icon cluster, its label and the launch coordinates must stay put.
        FolderPlate(item, shape, Modifier.matchParentSize().dissolvingPlate(dissolve).graphicsLayer {
            scaleX = growth.value
            scaleY = scaleX
            if (dissolve != null) alpha = 1f - dissolve.progress.value
            if (accepting && drag.fromFolder == item.id) alpha = drag.sourcePlateAlpha
        }, radius)
        // The panel owns the artwork until its return spring lands. Anchor
        // the waiting preview to slot zero now, without a second rank spring.
        val visibility = if (travelling) Modifier.drawWithContent { } else Modifier
        if (dissolve != null) {
            // Draw a single desktop-sized source throughout. The folder clip
            // must not truncate its halo as the plate recedes underneath.
            val member = item.members.single()
            val end = dissolve.to
            val side = with(LocalDensity.current) { end.width.toDp() }
            val iconModifier = visibility.align(AbsoluteAlignment.TopLeft)
                .absoluteOffset { IntOffset(end.left.roundToInt(), end.top.roundToInt()) }
                .size(side).deskIconChange(dissolve).testTag("folderPreview-$member")
            LauncherIcon(FeatureTile.valueOf(member), LocalPalette.current.primary,
                iconModifier.onGloballyPositioned { onSlot?.invoke(member, it) },
                haloScale = {
                    // Miniatures scale as a unit. Large-folder slots already
                    // have the full desktop blur radius, even in hero mode.
                    if (small) 1f else end.width / dissolve.extent.width
                })
            return@BoxWithConstraints
        }
        val grid = PreviewGrid(preview, style, maxWidth, maxHeight)
        // A member may still be travelling from a neighbouring cell. Clip the
        // plate independently until every incoming glyph is inside its slot.
        val arriving = changes.isNotEmpty() && item.members.any { it in changes }
        val pageClip = if (arriving && pages.size == 1) Modifier else Modifier.clip(shape)
        // FolderIcon.dispatchDraw and BigFolderPreviewItemManager leave the
        // background in the workspace. The panel alone owns the moving icons.
        PreviewPages(Modifier.fillMaxSize().then(pageClip).then(visibility), maxWidth,
            enabled = !editing && item.style == shownStyle && onOpen != null,
            pager = pager, dragPage = dragPage?.coerceIn(pages.indices), returning = returning) { index ->
            val page = if (returning != null) preview.previewPage(index * returning.capacity) else pages[index]
            // A mini in the stack is a live tile on the following page. Never
            // let its off-screen copy overwrite the current landing bounds.
            val register = onSlot?.takeIf { returning == null && (pager == null || index == pager.currentPage) }
            page.direct.forEachIndexed { rank, member ->
                key(member) {
                    val (left, top, side) = grid.movingSlot(preview, rank, page.hero)
                    val move = changes[member]
                    val slot = Modifier.offset(left, top).size(side)
                        .deskIconChange(move).testTag("folderPreview-$member")
                    Box(if (register == null) slot else slot.onGloballyPositioned { register(member, it) }) {
                        if (move?.morph == true) {
                            DeskFolderHandoff(move.source, LocalPalette.current.primary,
                                move.from.size, small, { move.extent }, { move.progress.value })
                        } else if (small || editing || returning != null) {
                            MiniIcon(member, side, compact = small)
                        } else {
                            val tile = FeatureTile.entries.firstOrNull { it.name == member }
                            val label = tile?.label() ?: member
                            icon(member, Modifier.size(side).semantics { contentDescription = label })
                        }
                    }
                }
            }
            if (!small && page.stack.isNotEmpty()) {
                val side = grid.stackSide
                val last = rows * columns - 1
                Box(Modifier.offset(grid.left(last), grid.top(last)).size(grid.edge)) {
                    page.stack.forEachIndexed { i, member ->
                        val sub = Modifier.offset(grid.stackOffset(i % 2), grid.stackOffset(i / 2))
                        Box(if (register == null) sub else sub.onGloballyPositioned { register(member, it) }) {
                            MiniIcon(member, side)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniIcon(member: String, side: Dp, compact: Boolean = true, haloScale: (() -> Float)? = null) {
    val tile = FeatureTile.entries.firstOrNull { it.name == member } ?: return
    val drag = LocalDeskDepth.current?.editor?.drag
    val modifier = if (drag != null && member in drag.moving) {
        Modifier.size(side).graphicsLayer { alpha = drag.reveal }
    } else Modifier.size(side)
    // Non-interactive previews still own the same pixels while lifted. Only
    // miniature slots scale the entire source, including its halo.
    val ratio = if (compact) side.value / LocalDeskStyle.current.iconDp else 1f
    LauncherIcon(tile, LocalPalette.current.primary, modifier, haloScale = haloScale ?: { ratio })
}

// FolderAnimUtil uses DEACCEL_5 for the accelerated opening path. The normal
// path and the return use qi.e, a normalized 0.8 s, zero-bounce spring.
private val folderOpenEase = Easing { t -> 1f - (1f - t).pow(10) }
private val folderEase = run {
    fun response(t: Float): Double {
        val x = (2 * PI / .8) * t
        return 1.0 - (1.0 + x) * exp(-x)
    }
    val end = response(1f)
    Easing { t -> (response(t) / end).toFloat() }
}

private fun folderSpring(bounce: Float, response: Float, threshold: Float = .001f) = spring(
    dampingRatio = 1f - bounce, stiffness = (2 * PI / response).pow(2).toFloat(),
    visibilityThreshold = threshold,
)

/** A single interruptible timeline for the scrim, the underlying workspace,
 * and the folder. Closing must not start a second blur after the icons land. */
internal class DeskFolderMotion {
    // A child can be subcomposed again at a new rank or in a new pager
    // slot. Its previous offset belongs to this opening of the folder.
    private val positions = mutableMapOf<String, Animatable<IntOffset, AnimationVector2D>>()
    fun positionOf(id: String, start: IntOffset) = positions.getOrPut(id) {
        Animatable(start, IntOffset.VectorConverter)
    }

    val workspace = Animatable(0f)
    val scale = Animatable(0f)
    val fade = Animatable(0f)
    val header = Animatable(0f)
    val labels = Animatable(0f)
    // The workspace and the child springs finish independently. Track only
    // attached children so removing a dragged item cannot block the return.
    val returningIcons = mutableStateMapOf<String, Unit>()
    var pageReturn: DeskPreviewReturn? = null
    var landed by mutableStateOf(false)
        private set
    var outlineReady by mutableStateOf(false)
        private set
    var closing by mutableStateOf(false)
    var renaming by mutableStateOf(false)
    var released by mutableStateOf(false)
        private set
    var detached by mutableStateOf(false)
    var openScale by mutableFloatStateOf(.92f)
    val workspaceScale get() = 1f - (1f - openScale) * scale.value
    val dismissing get() = closing || detached
    private var returningTitle by mutableStateOf(false)
    val titleAlpha get() = if (returningTitle) header.value else (header.value * 2f - 1f).coerceIn(0f, 1f)

    suspend fun run(accelerated: Boolean, close: Boolean = dismissing,
        onLanded: () -> Unit = {}, onFaded: () -> Unit = {}) = coroutineScope {
        released = false
        landed = false
        val target = if (close) 0f else 1f
        val ease = if (!close && accelerated) folderOpenEase else folderEase
        val fraction = scale.value.coerceIn(0f, 1f)
        outlineReady = false
        if (close) {
            header.snapTo(titleAlpha)
            returningTitle = true
        } else if (returningTitle) {
            header.snapTo(.5f + titleAlpha * .5f)
            returningTitle = false
        }
        val fastDuration = if (close) (400 * fraction).roundToInt() else 300
        launch {
            workspace.animateTo(target, tween(if (close) (800 * fraction).roundToInt() else 850, easing = ease))
            outlineReady = !close
        }
        launch { scale.animateTo(target, tween(fastDuration, easing = ease)) }
        launch {
            fade.animateTo(target, tween(fastDuration, easing = ease))
            if (close) {
                // Release the input surface without cutting short a distant
                // icon's return or making a fast second tap wait for blur.
                released = true
                onFaded()
                snapshotFlow { returningIcons.isEmpty() }.first { it }
                landed = true
                onLanded()
            }
        }
        launch { header.animateTo(target, folderSpring(0f, if (close) .15f else .4f)) }
        labels.animateTo(target, folderSpring(0f, .3f))
    }
}

/** Keep the old panel through drag-out, even if committing the drop dissolves it. */
@Composable
internal fun rememberDeskFolderPanel(desk: DeskEditor): DeskItem? {
    val open = desk.activeFolder
    val departing = desk.exitingFolder
    if (open != null && departing != null) {
        // Cancelling a drag can restore this folder before the exit completes.
        SideEffect { if (desk.activeFolder != null) desk.exitingFolder = null }
    }
    return open ?: departing
}

private fun launcherFastFolderOpen() = com.mi.couiopen17.couiOpen17AnimationLevel in 1..3

// OplusFolderAnimationManager.getLevel reverses the origin on close.
// A folder in the centre third contributes no stagger along that axis.
private fun closeBounce(
    origin: Offset?, width: Int, height: Int, x: Int, y: Int, lastX: Int, lastY: Int,
): Float {
    if (origin == null) return .1f
    var level = 0
    var maximum = 0
    fun axis(position: Float, size: Int, index: Int, last: Int) {
        level += when {
            position <= size * .33f -> index
            position > size * .66f -> last - index
            else -> return
        }
        maximum += last
    }
    axis(origin.x, width, x, lastX)
    axis(origin.y, height, y, lastY)
    return .16f - .06f * (level + 1) / (maximum + 1)
}

/** A sibling of the workspace. Keep the child launch anchors and root drag hit
 * testing in the same Compose tree, including when returning from a detail. */
@Composable
internal fun DeskOpenFolder(
    item: DeskItem,
    modifier: Modifier,
    editing: Boolean,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onBounds: (Rect) -> Unit,
    sourceBounds: Rect? = null,
    active: Boolean = true,
    motion: DeskFolderMotion = remember(item.id) { DeskFolderMotion() },
    dragging: Boolean = false,
    renameOnOpen: Boolean = false,
    desk: DeskEditor? = null,
    onOpen: ((FeatureTile) -> Unit)? = null,
    icon: (@Composable (String, Modifier) -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val style = LocalDeskStyle.current
    val density = LocalDensity.current
    val accelerated = remember { launcherFastFolderOpen() }
    val depth = LocalDeskDepth.current
    val blur = rememberCouiOpen17FocusBlur()
    val twoPanels = LocalConfiguration.current.smallestScreenWidthDp >= 600
    val openScale = remember(motion) {
        when {
            // The drag workspace is already at its spring-loaded scale.
            dragging -> 1f
            editing -> if (twoPanels) .76f else .85f
            else -> .92f
        }
    }
    val detached = desk != null && desk.folder == null && desk.exitingFolder?.id == item.id
    SideEffect {
        motion.openScale = openScale
        motion.detached = detached
    }
    DisposableEffect(desk, item.id) {
        onDispose {
            if (desk?.folderGrid?.folderId == item.id) desk.folderGrid = null
        }
    }
    val owner = LocalFeatureOwner.current
    val foreground = active && !detached && (owner == null || owner.host.flight == null && owner.host.isTop(owner.key))
    val focus = LocalFocusManager.current
    val title = item.title.ifBlank { stringResource(R.string.desk_folder) }
    val rename = stringResource(R.string.desk_rename)
    // Menu rename is an opening intent. Consuming it once keeps ordinary
    // recompositions (including the saved title changing) from reopening IME.
    val draft = key(item.id) {
        rememberTextFieldState(initialText = title, initialSelection = TextRange(0, title.length))
    }
    var renaming by rememberSaveable(item.id) { mutableStateOf(renameOnOpen) }
    SideEffect { motion.renaming = renaming }
    val closing = motion.closing || detached
    val fromPreview = remember(motion) { desk?.previewPagers?.get(item.id)?.currentPage ?: 0 }
    val dismiss by rememberUpdatedState(onDismiss)
    // Rebuild slots by current rank in the unscaled grid. A measured child
    // can be clipped by a pager, or still in its old cell after a reorder.
    val start = sourceBounds?.takeUnless { it.isEmpty }
    var destination by remember(item.id) { mutableStateOf(Rect.Zero) }
    // Leave just the workspace filter running after the last visible frame.
    // Changing the logical owner here must not restart the closing spring.
    LaunchedEffect(motion, closing) {
        motion.run(accelerated, closing, onLanded = {
            if (desk != null && desk.folder == null && desk.drag == null && desk.exitingFolder?.id == item.id) {
                desk.previewReturn = motion.pageReturn
            }
        }) {
            if (!detached && desk != null && desk.folder == item.id) {
                desk.exitingFolder = item
                dismiss()
            }
        }
        if (closing) {
            if (desk == null) dismiss()
            else if (desk.folder == null && desk.exitingFolder?.id == item.id) desk.exitingFolder = null
        }
    }
    if (closing && motion.landed) return
    fun finishName() {
        if (!renaming) return
        renaming = false
        focus.clearFocus()
        val name = draft.text.toString().trim()
        if (name.isNotEmpty() && name != title) onRename(name)
    }
    fun back() {
        if (renaming) finishName() else motion.closing = true
    }
    BackHandler(enabled = foreground) { back() }
    val editor = remember(item.id) { arrayOfNulls<LayoutCoordinates>(2) }
    val blockOutside = if (!renaming) Modifier else Modifier.onGloballyPositioned { editor[0] = it }
        .pointerInput(item.id) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val point = down.position + (editor[0]?.positionInRoot() ?: Offset.Zero)
                fun over(view: LayoutCoordinates?) = view?.isAttached == true && view.boundsInRoot().contains(point)
                if (!over(editor[1])) {
                    down.consume()
                    finishName()
                }
            }
        }
    BoxWithConstraints(modifier.then(blockOutside), contentAlignment = Alignment.Center) {
        val landscape = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val margin = if (landscape && maxWidth >= 480.dp) 90.dp else 30.dp
        val contentWidth = (maxWidth - margin * 2).coerceIn(1.dp, 440.dp)
        val cols = if (contentWidth < 230.dp) 2 else 3
        val cell = contentWidth / cols
        val side = minOf(style.iconDp.dp * if (landscape) 38f / 56 else 1f, cell - 8.dp).coerceAtLeast(1.dp)
        // n04 rounds each dimension before adding it. The 3 × 4 phone
        // profile uses 11 dp + icon + 6 dp + two 16 dp text slots.
        val rowHeight = with(density) {
            val normal = (11.dp.roundToPx() + side.roundToPx() + 6.dp.roundToPx() +
                2 * 16.dp.roundToPx()).toDp()
            val name = if (style.hideLabels) 0.dp else (style.namePx(this.density) * 1.4f).toDp() + 6.dp
            maxOf(if (landscape) 78.dp else normal, side + 18.dp + name)
        }
        // OplusFolder.onMeasure measures its wrap-content editor first.
        // On the phone the resulting header is 62 dp even with a 48 dp XML height.
        val titleHeight = if (landscape) 32.dp else 62.dp
        val titleGap = if (landscape) 0.dp else 14.dp
        val pageTop = if (landscape) 8.dp else 16.dp
        val pageBottom = if (landscape) 8.dp else 10.dp
        val reserved = titleHeight + titleGap + pageTop + pageBottom + 12.dp
        val rows = minOf((item.members.size + cols - 1) / cols,
            ((maxHeight - reserved) / rowHeight).toInt().coerceIn(1, 4)).coerceAtLeast(1)
        val capacity = cols * rows
        val count = ((item.members.size + capacity - 1) / capacity).coerceAtLeast(1)
        // FolderOpenAnimHelper maps a scrolled thumbnail to its containing
        // full page. A preview may have fewer live icons than a full row.
        val previewStride = item.previewColumns * item.previewRows - 1
        val initialPage = if (fromPreview == 0) 0 else
            ((fromPreview * previewStride + 1) / capacity).coerceIn(0, count - 1)
        val panelPager = rememberPagerState(initialPage) { count }
        val landingPage = remember(panelPager, closing) { if (closing) panelPager.targetPage else null }
            ?.coerceIn(0, count - 1)
        val pageReturn = remember(item, landingPage, capacity) {
            if (landingPage != null && landingPage > 0) DeskPreviewReturn(item, landingPage, capacity) else null
        }
        SideEffect { motion.pageReturn = pageReturn }
        // OplusFolderPagedView creates a full CellLayout even on a short
        // last page. Preserve that origin, but leave blank space dismissible.
        val panelTop = with(density) {
            val nav = WindowInsets.navigationBars.getBottom(this).toDp()
            val status = WindowInsets.statusBars.getTop(this).toDp()
            val ime = WindowInsets.ime.getBottom(this).toDp()
            val bottom = if (nav >= 24.dp) nav + 15.dp else 35.dp
            val full = titleHeight + titleGap + pageTop + rowHeight * 4 + 120.dp + bottom
            val actual = reserved + rowHeight * rows
            val top = if (landscape || maxHeight - full < status)
                (maxHeight - actual) / 2 else maxHeight - full
            // Opening the IME must not recenter an already visible editor.
            val limit = maxHeight - ime - titleHeight - titleGap - pageTop - rowHeight
            minOf(top, limit.coerceAtLeast(status)).coerceAtLeast(0.dp)
        }
        val shape = RoundedCornerShape(if (landscape) 15.dp else 30.dp)
        val dark = CouiOpen17Theme.isDark
        // DeskWallpaper owns the material mix. A second full-screen tint here
        // would obscure both the wallpaper and the workspace during handoff.
        if (!motion.released) Spacer(Modifier.matchParentSize()
            .clickable(interactionSource = null, indication = null, enabled = foreground, onClick = ::back))
        val headerLayer = Modifier.graphicsLayer {
            val p = depth?.progress ?: 0f
            renderEffect = blur(p)
            alpha = (motion.titleAlpha * (1f - .4f * p)).coerceIn(0f, 1f)
        }
        Column(
            Modifier.align(Alignment.TopCenter).padding(top = panelTop)
                .width(contentWidth + 20.dp).onGloballyPositioned {
                    val rect = it.boundsInRoot()
                    if (rect != destination) {
                        destination = rect
                        onBounds(rect)
                    }
                }.testTag("folderPanel")
                // Reserve gaps between children without intercepting root drag gestures.
                .then(if (motion.released) Modifier else Modifier.pointerInput(Unit) {
                    awaitPointerEventScope { while (true) awaitPointerEvent() }
                }),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // oplus_user_folder_icon_normalized keeps the header at full width.
            // Only the centred name field has a 228 dp cap. Editing never inserts a second row.
            val editAlpha = animateFloatAsState(if (renaming) 1f else 0f,
                tween(150), label = "Folder name background")
            val nameField = Modifier.widthIn(max = 228.dp).fillMaxWidth().heightIn(min = titleHeight)
            val nameStyle = TextStyle(color = palette.foreground, fontSize = 24.sp,
                fontWeight = FontWeight.Normal, textAlign = TextAlign.Center)
            Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp).then(headerLayer).testTag("folderNameBar")
                .onGloballyPositioned { editor[1] = it }.drawBehind {
                    val corner = 10.dp.toPx()
                    drawRoundRect(if (dark) Color(0x4dffffff) else Color(0x1a000000),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner), alpha = editAlpha.value)
                }, contentAlignment = Alignment.Center) {
                if (renaming) {
                    val request = remember { FocusRequester() }
                    LaunchedEffect(request, foreground) {
                        if (foreground) {
                            snapshotFlow { motion.titleAlpha }.first { it > 0f }
                            request.requestFocus()
                        }
                    }
                    Box(Modifier.fillMaxWidth().padding(horizontal = 37.5.dp), contentAlignment = Alignment.Center) {
                        BasicTextField(
                            state = draft,
                            inputTransformation = remember {
                                InputTransformation {
                                    if (Character.codePointCount(asCharSequence(), 0, length) > 32) revertAllChanges()
                                }
                            },
                            modifier = nameField.focusRequester(request).testTag("folderRename")
                                .semantics { contentDescription = rename },
                            textStyle = nameStyle, cursorBrush = SolidColor(palette.primary),
                            lineLimits = TextFieldLineLimits.SingleLine,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            onKeyboardAction = { finishName() },
                            decorator = { field ->
                                Box(Modifier.fillMaxWidth().heightIn(min = titleHeight), contentAlignment = Alignment.Center) { field() }
                            },
                        )
                    }
                    val clear = stringResource(R.string.feature_clear)
                    // C17's folder_name_clear is a static ImageView with no pressed background.
                    Canvas(Modifier.align(Alignment.CenterEnd).padding(end = 6.dp).height(titleHeight).width(31.dp)
                        .testTag("folderClear").semantics { contentDescription = clear }
                        .clickable(interactionSource = null, indication = null, role = Role.Button) { draft.clearText() }) {
                        val radius = 9.dp.toPx()
                        val ink = if (dark) Color.White else Color.Black
                        drawCircle(ink, radius, alpha = .35f)
                        val d = 3.2.dp.toPx()
                        val pen = 1.5.dp.toPx()
                        for (sign in listOf(-1f, 1f)) {
                            val diagonal = Offset(d, sign * d)
                            drawLine(if (dark) Color(0xff343434) else Color.White, center - diagonal,
                                center + diagonal, pen, androidx.compose.ui.graphics.StrokeCap.Round)
                        }
                    }
                } else {
                    Box(nameField.testTag("folderTitle").clickable(role = Role.Button, onClickLabel = rename,
                        enabled = foreground && !closing && !dragging) {
                        draft.setTextAndSelectAll(title)
                        renaming = true
                    }, contentAlignment = Alignment.Center) {
                        Text(title, style = nameStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(Modifier.height(titleGap))
            // oplus_user_folder_icon_normalized places the title outside the
            // grid. The content background is a drag outline, not a solid card.
            val showOutline = dragging && !closing && motion.outlineReady
            val outline = animateFloatAsState(if (showOutline) 1f else 0f,
                tween(if (showOutline) 200 else 100), label = "Folder drop outline")
            Box(Modifier.fillMaxWidth()) {
                if (showOutline || outline.value > 0f) {
                    Spacer(Modifier.matchParentSize().graphicsLayer { alpha = outline.value }
                        .border(1.dp, Color(0x8cc6c6c6), shape).testTag("folderDropOutline"))
                }
                val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                var area by remember(motion) { mutableStateOf(Rect.Zero) }
                val grid = remember(item.id, area, cols, rows, rtl, count, side, density) {
                    DeskFolderGrid(item.id, area, cols, rows, rtl, count,
                        iconSide = with(density) { side.roundToPx().toFloat() },
                        iconTop = with(density) { 11.dp.roundToPx().toFloat() })
                }
                val rowsPx = with(density) { (rowHeight * rows).roundToPx() }
                ExpandedFolderPages(Modifier.padding(start = 10.dp, end = 10.dp, top = pageTop, bottom = pageBottom)
                    .onGloballyPositioned {
                        val rect = it.boundsInRoot()
                        area = Rect(rect.left, rect.top, rect.right, rect.top + rowsPx)
                    }
                    .fillMaxWidth().height(rowHeight * rows + if (count > 1) 12.dp else 0.dp),
                    contentWidth, enabled = foreground && !closing && !renaming && !dragging,
                    desk = desk, grid = grid, landingPage = landingPage, pager = panelPager,
                    onOutsideTap = ::back,
                    viewport = this@BoxWithConstraints.maxWidth, spacing = if (landscape) 74.dp else 14.dp,
                    headerAlpha = { motion.header.value.coerceIn(0f, 1f) }) { page ->
                    // A key survives crossing a row. Neighbours move without
                    // transferring the source anchor to the next child.
                    val first = page * capacity
                    val end = minOf(item.members.size, first + capacity)
                    val anchor = if (!closing && fromPreview > 0 && page == initialPage) {
                        (fromPreview * previewStride - if (item.style == 2 && item.w == 2 && item.h == 2) 3 else 0)
                            .coerceIn(0, item.members.lastIndex.coerceAtLeast(0))
                    } else first
                    val fullHaloSlots = remember(item, anchor) {
                        if (item.smallFolder) 0 else item.previewPage(anchor).direct.size
                    }
                    for (index in first until end) {
                        val member = item.members[index]
                        val tile = FeatureTile.entries.firstOrNull { it.name == member } ?: continue
                        key(member) {
                            val rank = index - anchor
                            val source = remember(item, rank, anchor, start, style, density, rtl) {
                                start?.takeIf { rank >= 0 }?.let { item.memberBounds(rank, style, density, it, rtl, anchor) }
                            }
                            FolderChild(tile, source, start?.center, motion, index - first, end - first, cols,
                                cell, rowHeight, side, rank >= fullHaloSlots, page == initialPage || closing,
                                desk, onOpen, icon)
                        }
                    }
                }
                // First tap outside the editor commits its text. Never also
                // launch the item under that tap or select it in edit mode.
                if (renaming) Spacer(Modifier.matchParentSize().clickable(interactionSource = null,
                    indication = null) { finishName() })
            }
        }
        if (closing && !motion.released) Spacer(Modifier.matchParentSize().clickable(interactionSource = null, indication = null) {})
    }
}

@Composable
private fun FolderChild(
    tile: FeatureTile, source: Rect?, folderCenter: Offset?, motion: DeskFolderMotion,
    index: Int, count: Int, columns: Int, cell: Dp, rowHeight: Dp, side: Dp, compact: Boolean, animateEntry: Boolean,
    desk: DeskEditor?, onOpen: ((FeatureTile) -> Unit)?,
    icon: (@Composable (String, Modifier) -> Unit)?,
) {
    val style = LocalDeskStyle.current
    val label = tile.label()
    val depth = LocalDeskDepth.current
    val blur = rememberCouiOpen17FocusBlur()
    val density = LocalDensity.current
    val x = index % columns
    val y = index / columns
    // FolderPagedView.realTimeReorder uses the same ordered springs as
    // CellLayout. The overlay already carries the item under the finger.
    val drag = desk?.drag
    val response = drag?.folderResponses?.get(tile.name) ?: .30f
    val omega = 2f * kotlin.math.PI.toFloat() / response
    val slot = with(density) { IntOffset((cell * x).roundToPx(), (rowHeight * y).roundToPx()) }
    val position = remember(motion, tile) { motion.positionOf(tile.name, slot) }
    val carried = drag != null && tile.name in drag.moving
    LaunchedEffect(position, slot, carried) {
        if (carried) position.snapTo(slot)
        else if (position.value != slot) position.animateTo(slot, spring(1f, omega * omega))
    }
    val view = LocalView.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val closing = motion.dismissing
    val pixels = with(density) { side.roundToPx().coerceAtLeast(1).toFloat() }
    val pivotY = with(density) { 11.dp.roundToPx() + pixels / 2 }
    var target by remember { mutableStateOf<Offset?>(null) }
    val travel = remember(motion) { AnimationState(if (animateEntry) motion.scale.value else 1f) }
    DisposableEffect(motion, tile, closing, carried) {
        if (closing && !carried) motion.returningIcons[tile.name] = Unit
        onDispose { motion.returningIcons.remove(tile.name) }
    }
    LaunchedEffect(motion, closing, carried) {
        if (closing) {
            val lastX = minOf(count, columns) - 1
            val bounce = closeBounce(folderCenter, view.width, view.height,
                if (rtl) lastX - x else x, y, lastX, (count - 1) / columns)
            // X, Y and scale use the same spring. Convert C17's separate
            // 0.5px and 0.002 scale cutoffs to the shared progress domain.
            val pivot = target
            val distance = if (source != null && pivot != null) source.center - pivot else Offset.Zero
            val sizeDelta = if (source != null) abs(1f - source.width / pixels) else 1f
            val tolerance = minOf(.375f / maxOf(1f, abs(distance.x), abs(distance.y)),
                .0015f / sizeDelta.coerceAtLeast(.001f))
            travel.animateTo(0f, folderSpring(bounce, .4f, tolerance)) {
                if (abs(value) < tolerance && abs(velocity) < tolerance * 62.5f) cancelAnimation()
            }
            motion.returningIcons.remove(tile.name)
        } else {
            travel.animateTo(1f, folderSpring(.15f, .45f))
        }
    }
    // The moving layer also scales its shadow. Direct slots keep the same
    // screen-space radius as the resting tile. Miniatures shrink as a unit.
    val iconScale = {
        if (source == null) .78f + .22f * travel.value
        else 1f + (source.width / pixels - 1f) * (1f - travel.value)
    }
    val haloScale = { if (compact || source == null) 1f else 1f / iconScale().coerceAtLeast(.01f) }
    // Only the child's icon is the pivot. Label height, hidden labels and
    // non-square folder previews must not bend or stretch the return path.
    Column(Modifier.zIndex(if (depth?.id == tile.name) 1f else -index.toFloat())
        .offset { position.value }.size(cell, rowHeight)
        .onGloballyPositioned {
            target = it.positionInRoot() + Offset(it.size.width / 2f, pivotY)
        }
        .graphicsLayer {
            val t = travel.value
            val pivot = target
            transformOrigin = TransformOrigin(.5f, pivotY / size.height.coerceAtLeast(1f))
            if (source != null && pivot != null) {
                val delta = source.center - pivot
                translationX = delta.x * (1f - t)
                translationY = delta.y * (1f - t)
            }
            scaleX = iconScale()
            val p = depth?.progress ?: 0f
            val selected = depth?.id == tile.name
            if (selected) scaleX *= 1f + 6.dp.toPx() / pixels * depth.lift
            scaleY = scaleX
            renderEffect = if (selected) null else blur(p)
            // Only the name and badges fade. Keep the glyph opaque all the
            // way to its slot and hand it back in the same frame.
            alpha = when {
                source == null -> motion.labels.value.coerceIn(0f, 1f)
                pivot == null -> 0f
                else -> 1f
            }
        }
        .testTag("folderItem-" + tile.name).padding(top = 11.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        val caption: @Composable () -> Unit = {
            if (!style.hideLabels) {
                val nameAlpha = deskLabelAlpha(desk, tile.name)
                Text(label, Modifier.padding(top = 6.dp).testTag("folderLabel-" + tile.name)
                    .graphicsLayer {
                        alpha = motion.labels.value.coerceIn(0f, 1f) * nameAlpha.value
                    },
                    style = LocalTextStyle.current.copy(
                        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = true),
                        fontSize = with(density) { style.namePx(this.density).toSp() },
                        lineHeight = TextUnit.Unspecified, fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = LocalPalette.current.foreground, textAlign = TextAlign.Center)
            }
        }
        val image = Modifier.size(side).semantics { contentDescription = label }
        if (motion.detached) {
            MiniIcon(tile.name, side, compact, haloScale)
            caption()
        } else if (desk != null && onOpen != null) {
            DeskChild(desk, tile.name, image, true, onOpen, caption, haloScale)
        } else {
            checkNotNull(icon)(tile.name, image)
            caption()
        }
    }
}
