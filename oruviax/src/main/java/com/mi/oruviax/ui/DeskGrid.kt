package com.mi.oruviax.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import com.mi.couiopen17.CouiOpen17Theme
import com.mi.couiopen17.couiOpen17ShortcutBlur
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.zIndex
import com.mi.oruviax.R
import com.mi.oruviax.ui.navigation.FeatureLaunchSource
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

private const val DropStrokePx = 3
private val dropOutlineSpec = tween<Float>(350, easing = CubicBezierEasing(.3f, 0f, .1f, 1f))

/** CellLayout draws two paths on the hardware canvas. Compose's generic border
 * rasterizes the stroke separately, losing the native G2 corners on ColorOS. */
@Composable
private fun DeskDropHint(grid: DeskMetrics, target: DeskItem) {
    val style = LocalDeskStyle.current
    val native = CouiOpen17Theme.nativeContours
    val ink = if (CouiOpen17Theme.isDark) Color.White else Color.Black
    val plate = grid.localPlate(target)
    val density = LocalDensity.current
    val opacity = remember(target) { Animatable(0f) }
    LaunchedEffect(opacity) { opacity.animateTo(39f, dropOutlineSpec) }
    Spacer(Modifier.absoluteOffset { plate.topLeft.round() }
        .size(with(density) { plate.width.toDp() }, with(density) { plate.height.toDp() })
        .drawWithCache {
            val profile = style.contourFor(target.w, target.h)
            val half = size.minDimension / 2f
            val radius = if (profile == DeskContour.Round) half
                else style.radiusFor(target.w, target.h).dp.toPx().coerceAtMost(half)
            // Use the same mask as the app artwork. The inner path is inset by
            // half the physical stroke on each side, including its corner radius.
            fun mask(inset: Int) = deskAppMask(
                size.width.roundToInt() - inset, size.height.roundToInt() - inset,
                (radius - inset / 2f).coerceAtLeast(0f), profile.maskType, native,
            ).asComposePath()
            val fill = mask(0)
            val edge = if (size.minDimension > DropStrokePx) mask(DropStrokePx) else null
            val stroke = Stroke(DropStrokePx.toFloat())
            onDrawBehind {
                val alpha = opacity.value.toInt()
                drawPath(fill, ink, alpha = (alpha / 3) / 255f)
                if (edge != null) translate(DropStrokePx / 2f, DropStrokePx / 2f) {
                    drawPath(edge, ink, alpha = alpha / 255f, style = stroke)
                }
            }
        })
}

internal val LocalDeskStorage = staticCompositionLocalOf<DeskStorage?> { null }

@Composable
internal fun FeatureLauncherGrid(entries: List<FeatureTile>, onOpen: (FeatureTile) -> Unit) {
    val desk = remember(entries) { DeskEditor(entries.map { it.name }, null, mutableStateOf(null)) }
    DeskGrid(desk, onOpen)
}

internal data class DeskGridSpec(
    val metrics: DeskMetrics, val style: DeskStyle, val gap: Dp,
    val labelStyle: androidx.compose.ui.text.TextStyle,
)

// The fixed sample and the editable grid share measurements, never layout data or gesture state.
@Composable
internal fun BoxWithConstraintsScope.deskGridSpec(): DeskGridSpec {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pref = LocalDeskStyle.current
    val configuration = LocalConfiguration.current
    val landscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val locale = configuration.locales[0]
    val chinese = locale.language in listOf("zh", "yue") && locale.country in listOf("CN", "HK", "TW")
    val cols = deskColumns(maxWidth.value, pref.columns, pref.hideLabels)
    val style = if (pref.columns == cols) pref else pref.copy(columns = cols)
    val density = LocalDensity.current
    val margin = deskMarginDp(cols, style.hideLabels).dp
    // Match the gap to the first visible stroke, not just the drawable padding.
    val gap = if (landscape) 12.dp else if (chinese) 2.5.dp else 4.dp
    val namePx = style.namePx(density.density)
    val baseStyle = LocalTextStyle.current
    val labelStyle = remember(baseStyle, namePx, density) {
        baseStyle.copy(
            fontSize = with(density) { namePx.toSp() },
            lineHeight = TextUnit.Unspecified, fontWeight = FontWeight.Medium,
            platformStyle = PlatformTextStyle(includeFontPadding = true),
        )
    }
    // Launcher measures ascent/descent for grid placement, but TextView draws
    // with the larger top/bottom font metrics. Counting padding twice moves the plate.
    val textHeight = remember(namePx) {
        val metrics = android.graphics.Paint().apply {
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            textSize = namePx.toFloat()
        }.fontMetrics
        kotlin.math.ceil(metrics.descent - metrics.ascent).toInt()
    }
    val width = if (landscape) {
        val shortSide = LocalWindowInfo.current.containerSize.height
        minOf(constraints.maxWidth, maxOf(shortSide, with(density) { 320.dp.roundToPx() }))
    } else constraints.maxWidth
    val grid = remember(density, cols, width, rtl, style.iconDp, style.hideLabels, textHeight, gap, chinese) {
        deskGeometry(cols, width - 2 * with(density) { margin.roundToPx() }, density.density,
            style, textHeight, with(density) { gap.roundToPx() }, rtl, chinese)
    }
    return remember(grid, style, gap, labelStyle) { DeskGridSpec(grid, style, gap, labelStyle) }
}

@Composable
internal fun DeskGrid(desk: DeskEditor, onOpen: (FeatureTile) -> Unit) {
    val depth = LocalDeskDepth.current
    val foreground = depth?.foreground?.takeIf { depth.editor === desk && depth.folderMotion == null }
    val lifted = foreground?.layer ?: rememberGraphicsLayer()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        val spec = deskGridSpec()
        val (grid, style) = spec
        val cols = grid.columns
        val rtl = grid.rtl
        val density = LocalDensity.current
        val stride = with(density) { grid.cell.height.toDp() }
        val cell = with(density) { grid.cell.width.toDp() }
        SideEffect { desk.attach(grid) }
        // Folder.closeComplete and onDropCompleted can run in either order.
        // Keep slot zero until both have finished. A batch can leave several
        // singletons, all handed over to the committed layout on the same frame.
        val replacement = desk.replacing
        val dissolving = if (replacement == null) emptyMap() else {
            val progress = remember(replacement) { Animatable(0f) }
            val motions = remember(grid, style, progress) {
                buildMap {
                    for (source in replacement.items) if (source.lastInFolder) {
                        val target = desk.item(source.members.single()) ?: continue
                        put(source.id, grid.lastItemChange(source, target, style, density, progress))
                    }
                }
            }
            LaunchedEffect(desk, progress) {
                snapshotFlow {
                    desk.exitingFolder?.id !in motions || depth?.folderMotion?.landed == true
                }.first { it }
                progress.animateTo(1f, deskDissolveSpec)
                desk.finishReplacement(replacement)
            }
            motions
        }
        val shown = replacement ?: desk.candidate
        val layout = if (shown.columns == cols) shown else shown.fit(cols, desk.ids)
        val baseRows = desk.layout.items.maxOfOrNull { it.y + it.h } ?: 1
        val rows = maxOf(layout.items.maxOfOrNull { it.y + it.h } ?: 1, baseRows,
            if (desk.editing || desk.drag != null) desk.editRows else 1)
        val raised = if (desk.drag != null) null else depth?.id?.let { id -> layout.items.firstOrNull { it.id == id } }
        // Preserve a single live press source, hit region and navigation anchor.
        // Split its display list out of the common 1:1 drag-layer recording.
        val overlay = (if (raised == null || foreground != null) Modifier else Modifier.drawWithContent {
            drawContent()
            val x = if (rtl) (grid.columns - raised.x) * grid.cell.width - lifted.size.width else grid.left(raised)
            translate(x.roundToInt().toFloat(), (raised.y * grid.cell.height).roundToInt().toFloat()) {
                drawLayer(lifted)
            }
        }).couiOpen17ShortcutBlur(depth?.id != null && desk.folder == null) { depth?.progress ?: 0f }
        Box(Modifier.align(Alignment.TopCenter).width(cell * cols).height(stride * rows)
            .onGloballyPositioned { grid.grid = it }.then(overlay), contentAlignment = AbsoluteAlignment.TopLeft) {
            CompositionLocalProvider(LocalDeskStyle provides style) {
                val drag = desk.drag
                val changes = rememberDeskIconChanges(grid, layout, style, drag)
                DeskOutgoingPlates(grid, layout, changes)
                if (drag != null && drag.destination == null && drag.hover == null && desk.folder == null) {
                    drag.dropHint?.let { DeskDropHint(grid, it) }
                }
                val responses = remember(desk.layout, layout, drag, drag?.destination) {
                    drag?.reorder?.finalResponses ?: deskReorderResponses(desk.layout, layout, drag?.moving.orEmpty())
                }
                val hover = drag?.hover
                for (item in layout.items) key(item.id) {
                    val hovered = item.id == hover
                    val selected = item.id == raised?.id
                    // A previous receiver keeps its return spring after the pointer leaves.
                    val tileDrag = drag?.takeIf {
                        item.folder || hovered || item.id in it.moving || item.id in it.receivers
                    }
                    DeskGridCell(desk, spec, item, responses[item.id] ?: .30f, tileDrag, hovered,
                        if (selected) lifted else null, if (selected) foreground else null,
                        changes, dissolving[item.id], onOpen)
                }
            }
        }
    }
}

// Keep the animated resize frame in this cell's restart scope. The grid can also
// update its hover and drop outline without rebuilding every unrelated tile.
@Composable
private fun DeskGridCell(
    desk: DeskEditor, spec: DeskGridSpec, item: DeskItem, reorderResponse: Float,
    drag: DeskDrag?, hovered: Boolean, lifted: GraphicsLayer?, foreground: DeskForeground?,
    changes: Map<String, DeskIconChange>, dissolve: DeskIconChange?, onOpen: (FeatureTile) -> Unit,
) {
    val (grid, style, gap, labelStyle) = spec
    val rtl = grid.rtl
    val density = LocalDensity.current
    val depth = LocalDeskDepth.current
    val stride = with(density) { grid.cell.height.toDp() }
    val cell = with(density) { grid.cell.width.toDp() }
    val side = with(density) { grid.side.toDp() }
    val wide = with(density) { grid.w2.toDp() }
    val top = with(density) { grid.top.toDp() }
    val resize = desk.resize?.takeIf { it.item.id == item.id }
    val frame = deskPlateFrame(desk, grid, item, resize)
    val changingSpan = frame.to != grid.extent(item) || frame.changing
    val response = if (changingSpan) .35f else reorderResponse
    val omega = 2f * kotlin.math.PI.toFloat() / response
    val moving = drag?.takeIf { item.id in it.moving }
    val offset by animateIntOffsetAsState(IntOffset(grid.left(item).roundToInt(),
        (item.y * grid.cell.height).roundToInt()),
        if (moving != null) snap()
        else spring(if (changingSpan) .8f else 1f, omega * omega),
        label = "Desk reorder")
    val extent = frame.extent
    val plateWidth = with(density) { extent.x.toDp() }
    val plateHeight = with(density) { extent.y.toDp() }
    val focused = desk.focus == item.id || resize != null
    val selected = lifted != null
    val capture = if (lifted == null) Modifier else Modifier.onPlaced {
        foreground?.position = it.positionInRoot()
    }.drawWithContent {
        lifted.record { this@drawWithContent.drawContent() }
    }
    val growth = ((plateWidth - side) / (wide - side).coerceAtLeast(1.dp)).coerceIn(0f, 1f)
    val frameWidth = plateWidth + (cell - side) + (cell - wide + side) * growth
    val modifier = Modifier.absoluteOffset {
        // Keep the logical start edge in place as the handle moves,
        // including a change of span or a resisted overshoot.
        if (rtl && (resize != null || frameWidth.roundToPx() != (cell * item.w).roundToPx()))
            IntOffset(((grid.columns - item.x) * grid.cell.width).roundToInt() - frameWidth.roundToPx(), offset.y)
        else offset
    }.size(frameWidth, plateHeight + stride - side)
        .zIndex(if (focused || hovered || selected) 1f else 0f)
        .then(capture)
        .graphicsLayer {
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f,
                ((grid.top + plateHeight.toPx() / 2f) / size.height).coerceIn(0f, 1f))
            scaleX = if (selected) deskFocusScale(item, plateWidth.toPx(), density.density, depth?.lift ?: 0f) else 1f
            scaleY = scaleX
        }
        .deskTileTarget(grid, item, desk)
    // The preview snaps carried cells to the candidate position. Keep
    // any remaining text at the original cell during its short fade.
    val source = moving?.takeUnless { it.labelsReady }?.items?.first { it.id == item.id }
    val caption = if (source == null || source == item) Modifier else Modifier.absoluteOffset {
        IntOffset((grid.left(source) - grid.left(item)).roundToInt(),
            ((source.y - item.y) * grid.cell.height).roundToInt())
    }
    val artwork = if (moving == null) Modifier else Modifier.graphicsLayer { alpha = moving.reveal }
    val outline = style.deskOutline(item, frame.radius)
    val release = changes[item.id]
    val plate = Modifier.size(plateWidth, plateHeight)
        .deskIconChange(release).testTag("deskPlate-" + item.id)
        .graphicsLayer {
            shadowElevation = if (selected) 30.dp.toPx() * (depth?.lift ?: 0f) else 0f
            shape = outline
        }
    val title = if (item.folder) item.title.ifBlank { stringResource(R.string.desk_folder) }
        else FeatureTile.valueOf(item.id).label()
    val label = if (style.hideLabels) Modifier.semantics { contentDescription = title } else Modifier
    if (item.folder) {
        val press = rememberDeskPress(desk, item.id, item.w > 1 || item.h > 1)
        val open = { if (desk.focus != null) desk.done() else desk.openFolder(item.id) }
        Column(modifier.testTag("deskFolder").then(label)
            .tileTouch(press, open),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Box(artwork.padding(top = top)) {
                val outside = drag != null && drag.destination == null &&
                    drag.fromFolder == item.id && desk.folder != item.id
                val preview = if (outside) item.withoutDragged(drag.moving) else item
                DeskFolderPreview(preview, plate, desk.editing || desk.folder != null || (desk.exitingFolder != null && depth?.folderMotion?.released != true),
                    open,
                    onSlot = { id, coords -> desk.previewChildren[id] = coords }, changes = changes,
                    radius = frame.radius, dissolve = dissolve, travelling = desk.folder == item.id ||
                        (desk.exitingFolder?.id == item.id && depth?.folderMotion?.landed != true)) { id, size ->
                    DeskChild(desk, id, size, false, onOpen)
                }
                DeskHandle(item, frame, focused, resize != null)
                DeskCheck(desk.multiple && item.members.any { it in desk.selected }, true)
            }
            if (dissolve == null) {
                DeskFolderCaption(desk, item, style.hideLabels) {
                    DeskLabel(title, labelStyle, gap, desk, item.id, caption,
                        resizing = resize != null || frame.changing)
                }
            } else if (!style.hideLabels) {
                DeskDissolvingLabels(title, dissolve, spec, desk)
            }
        }
    } else {
        val tile = FeatureTile.valueOf(item.id)
        val press = rememberDeskPress(desk, item.id, item.w > 1 || item.h > 1)
        val color = LocalPalette.current.primary
        FeatureLaunchSource(tile.destination, { onOpen(tile) }, press.source, { press.scale }, press::reset,
            floatingIcon = {
                LauncherIcon(tile, LocalPalette.current.primary, floating = true, spanX = item.w, spanY = item.h) { press.shade }
            }, spanX = item.w, spanY = item.h, canHit = desk.folder == null && !desk.editing,
            touchRegion = grid.touchRegion(item),
        ) { anchor, hitArea, window, launch ->
            val click = {
                when {
                    desk.multiple -> desk.toggle(item.id)
                    desk.editing -> desk.done()
                    else -> launch()
                }
            }
            Column(modifier.testTag("mainFeature-" + item.id).then(hitArea).then(label)
                .tileTouch(press, click), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(artwork.padding(top = top)) {
                    val receiver = rememberDeskReceiver(item, grid, drag)
                    if (receiver != null) {
                        DeskGroupPreview(item, receiver, hovered && drag?.destination == null)
                    }
                    DeskCheck(desk.multiple, item.id in desk.selected) { capture ->
                        val art = plate.then(anchor).then(capture)
                        if (receiver != null) Box(art.graphicsLayer { receiver.transform(this) }) {
                            Box(Modifier.matchParentSize().testTag("deskReceiver-" + item.id)) {
                                if (item.smallFolder) {
                                    LauncherIcon(tile, color, Modifier.fillMaxSize(), frame = frame)
                                } else {
                                    DeskFolderHandoff(item, color, receiver.original, false,
                                        { receiver.extent }, { receiver.blend.value })
                                }
                            }
                        } else LauncherIcon(tile, color, art,
                            hideArtwork = window != null, spanX = item.w, spanY = item.h, frame = frame,
                            glow = { window?.sourceHaloShare ?: 1f }) { press.shade }
                    }
                    DeskHandle(item, frame, focused, resize != null)
                }
                if (!style.hideLabels) DeskLabel(title, labelStyle, gap, desk, item.id, caption, release = release,
                    resizing = resize != null || frame.changing)
            }
        }
    }
}

@Composable
private fun DeskDissolvingLabels(title: String, dissolve: DeskIconChange, spec: DeskGridSpec, desk: DeskEditor) {
    val item = dissolve.source
    val (grid, _, gap, labelStyle) = spec
    val cell = with(LocalDensity.current) { grid.cell.width.toDp() }
    // Follow the bottom centre of the shrinking plate.
    // Each name keeps its own width and font metrics.
    val tile = FeatureTile.valueOf(item.members.single())
    val dx = (if (grid.rtl) 1f else -1f) * grid.cell.width * (item.w - 1) / 2f
    val dy = -grid.cell.height * (item.h - 1)
    Box(Modifier.fillMaxWidth()) {
        DeskLabel(title, labelStyle, gap, desk, item.id,
            modifier = Modifier.graphicsLayer {
                val t = dissolve.progress.value
                alpha = (1f - 2f * t).coerceAtLeast(0f)
                translationX = dx * t
                translationY = dy * t
            })
        DeskLabel(tile.label(), labelStyle, gap, desk, tile.name,
            modifier = Modifier.width(cell).graphicsLayer {
                val t = dissolve.progress.value
                alpha = (2f * t - 1f).coerceAtLeast(0f)
                translationX = dx * (t - 1f)
                translationY = dy * t
            })
    }
}

@Composable
private fun BoxScope.DeskHandle(item: DeskItem, frame: DeskPlateFrame, focused: Boolean, active: Boolean) {
    DeskResizeFrame(Modifier.matchParentSize(), item, frame, active, focused || active)
    if (!focused && !active) return
    val label = stringResource(R.string.desk_resize)
    Spacer(Modifier.align(Alignment.BottomEnd).offset(deskHandlePaddingX, deskHandlePaddingY)
        .size(deskHandleSize(item.w, item.h))
        .testTag("deskHandle").semantics { contentDescription = label })
}

@Composable
internal fun deskLabelAlpha(desk: DeskEditor?, id: String): State<Float> {
    // Follow the held item, independently of the much longer shortcut blur exit.
    val drag = desk?.drag
    val hidden = desk?.preDrag == id || desk?.focus == id ||
        (drag != null && id in drag.moving && !drag.labelsReady)
    return animateFloatAsState(if (hidden) 0f else 1f, tween(if (hidden) 80 else 110), label = "Desk name")
}

@Composable
private fun DeskLabel(
    title: String, style: androidx.compose.ui.text.TextStyle, gap: Dp, desk: DeskEditor, id: String,
    modifier: Modifier = Modifier, release: DeskIconChange? = null, resizing: Boolean = false,
) {
    val nameAlpha = deskLabelAlpha(desk, id)
    val resizeAlpha = animateFloatAsState(if (resizing) 0f else 1f,
        if (resizing) snap() else tween(300), label = "Resize label")
    DeskLabelText(title, style, gap, modifier.fillMaxWidth().graphicsLayer {
        alpha = nameAlpha.value * resizeAlpha.value * (release?.progress?.value ?: 1f)
    })
}

@Composable
internal fun DeskLabelText(title: String, style: androidx.compose.ui.text.TextStyle, gap: Dp, modifier: Modifier) {
    Text(title, modifier.padding(top = gap, start = 2.dp, end = 2.dp),
        color = LocalPalette.current.foreground, style = style, textAlign = TextAlign.Center,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun DeskChild(
    desk: DeskEditor, id: String, modifier: Modifier, inside: Boolean, onOpen: (FeatureTile) -> Unit,
    caption: (@Composable () -> Unit)? = null, haloScale: () -> Float = { 1f },
) {
    val tile = FeatureTile.valueOf(id)
    val press = rememberDeskPress(desk, id)
    val color = LocalPalette.current.primary
    val coords = if (!inside) Modifier else Modifier.onGloballyPositioned { desk.children[id] = it }
    FeatureLaunchSource(tile.destination, { onOpen(tile) }, press.source, { press.scale }, press::reset,
        floatingIcon = { LauncherIcon(tile, LocalPalette.current.primary, floating = true) { press.shade } }
    ) { anchor, hitArea, window, launch ->
        // Only the artwork is an animation anchor. Its caption belongs to the same touch target.
        val target = if (!inside) Modifier else Modifier.onGloballyPositioned { desk.childTargets[id] = it }
        Column(target.then(hitArea)
            .tileTouch(press) {
                if (desk.multiple) desk.toggle(id) else if (desk.focus != null) desk.done() else launch()
            }, horizontalAlignment = Alignment.CenterHorizontally) {
            val moving = desk.drag?.takeIf { id in it.moving }
            val artwork = if (moving == null) Modifier else Modifier.graphicsLayer { alpha = moving.reveal }
            Box(artwork.then(modifier).then(coords).testTag("deskChild-" + id)) {
                DeskCheck(desk.multiple, id in desk.selected) { capture ->
                    LauncherIcon(tile, color, Modifier.fillMaxSize().then(anchor).then(capture),
                        hideArtwork = window != null, glow = { window?.sourceHaloShare ?: 1f },
                        haloScale = haloScale) { press.shade }
                }
            }
            caption?.invoke()
        }
    }
}

@Composable
private fun rememberDeskPress(editor: DeskEditor, id: String, extended: Boolean = false): LauncherPress {
    val press = remember { LauncherPress() }
    SideEffect { press.extended = extended }
    LaunchedEffect(press) { press.observe() }
    DisposableEffect(editor, id, press) {
        editor.presses[id] = press
        onDispose {
            if (editor.presses[id] === press) editor.presses.remove(id)
        }
    }
    return press
}

private fun Modifier.deskTileTarget(grid: DeskMetrics, item: DeskItem, desk: DeskEditor) =
    pointerInput(grid, item.id) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val current = desk.item(item.id) ?: return@awaitEachGesture
            val point = grid.cellBounds(current).topLeft + down.position
            val badge = if (desk.multiple) 19.dp.toPx() else 0f
            if (desk.focus == null && grid.hit(point, desk.layout, badge)?.id != item.id) down.consume()
        }
    }

private fun Modifier.tileTouch(press: LauncherPress, onClick: () -> Unit) =
    observeHeroPress(press.source)
        .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick)
        .graphicsLayer { scaleX = press.scale; scaleY = scaleX }
