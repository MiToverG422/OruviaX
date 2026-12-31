package com.mi.oruviax.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.DropdownMenuPopupPositionProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupProperties
import com.mi.couiopen17.CouiOpen17ShortcutMenu
import com.mi.couiopen17.CouiOpen17ShortcutAnchor
import com.mi.couiopen17.CouiOpen17ShortcutChoices
import com.mi.couiopen17.CouiOpen17ShortcutWidth
import com.mi.couiopen17.couiOpen17ShortcutHeightPx
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.draw.drawWithContent
import com.mi.couiopen17.couiOpen17ShortcutBlur
import com.mi.couiopen17.rememberCouiOpen17FolderBlur
import com.mi.couiopen17.LocalCouiOpen17Effects
import com.mi.oruviax.R
import kotlin.math.roundToInt

internal class DeskDepth {
    var editor by mutableStateOf<DeskEditor?>(null)
    var folderMotion by mutableStateOf<DeskFolderMotion?>(null)
    var id by mutableStateOf<String?>(null)
    var progress by mutableFloatStateOf(0f)
    private val focusAmount = { progress }
    val chromeFocus: (() -> Float)? get() = if (id == null) null else focusAmount
    // FolderAnimUtil fades the workspace and hotseat together. AndroidView
    // elevation is outside its parent's ModulateAlpha, so expose the same
    // fraction to the shadow renderer, including interrupted returns.
    val chromeVisibility = { (1f - (folderMotion?.fade?.value ?: 0f)).coerceIn(0f, 1f) }
    var lift by mutableFloatStateOf(0f)
    var density = 1f
    var foreground by mutableStateOf<DeskForeground?>(null)
    var wallpaper by mutableStateOf<GraphicsLayer?>(null)
    var wallpaperBounds by mutableStateOf<LayoutCoordinates?>(null)
}

internal fun deskFocusScale(item: DeskItem, width: Float, density: Float, lift: Float): Float {
    val zoom = when {
        item.w == 1 && (item.h == 2 || item.folder) -> 0f
        item.folder -> .02f
        else -> 6f * density / width.coerceAtLeast(1f)
    }
    return 1f + zoom * lift
}

internal val LocalDeskDepth = staticCompositionLocalOf<DeskDepth?> { null }

// Custom shortcuts can supply either action independently of the icon source.
internal class DeskAppTarget(
    val packageName: String,
    val openApp: (() -> Unit)? = null,
    val restartScope: (() -> Unit)? = null,
    val activityName: String? = null,
    val iconPackages: List<String> = listOf(packageName),
) {
    var icons by mutableStateOf<DeskIconSet?>(null)
    var iconVersion by mutableIntStateOf(0)
    var rendered: DeskIconRequest? = null
}
internal val LocalDeskTargets = staticCompositionLocalOf<Map<FeatureTile, DeskAppTarget>> { emptyMap() }

@Composable
internal fun Modifier.deskChrome(hotseat: Boolean = false): Modifier {
    val depth = LocalDeskDepth.current ?: return this
    val folder = depth.folderMotion
    // The launcher positions its title over the search header. A fully
    // transparent sibling would still own DOWN. Keep its measurement and
    // registration, but omit placement until the return fade starts.
    val covered by remember(folder) { derivedStateOf { folder != null && folder.fade.value >= 1f } }
    if (covered || folder?.renaming == true) return layout { measurable, constraints ->
        val bar = measurable.measure(constraints)
        layout(bar.width, bar.height) {}
    }
    val modal = depth.editor?.focus != null || (folder != null && !folder.released)
    val blocker = if (!modal) Modifier else Modifier.pointerInput(depth) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val desk = depth.editor
            down.consume()
            if (desk?.focus != null) desk.done() else depth.folderMotion?.closing = true
        }
    }
    // FolderAnimUtil / Workspace.setPivotToScaleWithSelf. The bottom bar
    // shares the grid scale, with half the vertical distance to its pivot.
    val pivot = if (hotseat && folder != null) remember { mutableStateOf(TransformOrigin.Center) } else null
    val anchor = if (pivot == null) Modifier else Modifier.onGloballyPositioned { bar ->
        val workspace = depth.editor?.root?.takeIf { it.isAttached } ?: return@onGloballyPositioned
        val center = workspace.positionInRoot() + Offset(workspace.size.width * .5f, workspace.size.height * .5f)
        val delta = center - bar.positionInRoot()
        pivot.value = TransformOrigin(delta.x / bar.size.width.coerceAtLeast(1),
            delta.y / (2f * bar.size.height.coerceAtLeast(1)))
    }
    return then(blocker).then(anchor).graphicsLayer {
        compositingStrategy = CompositingStrategy.ModulateAlpha
        alpha = depth.chromeVisibility()
        if (pivot != null && folder != null) {
            transformOrigin = pivot.value
            scaleX = folder.workspaceScale
            scaleY = scaleX
        }
    }
}

@Composable
internal fun DeskWallpaper(
    primary: Color, dark: Boolean, active: Boolean,
    background: Color = com.mi.couiopen17.CouiOpen17Theme.surface,
) {
    val depth = LocalDeskDepth.current
    val appearance = LocalAppearance.current
    if (!appearance.supportsFeatureBackground) {
        Box(Modifier.fillMaxSize().background(background)) {
            DeskWallpaperShade(depth, dark, glass = false, backdrop = false)
        }
        return
    }
    val flow = appearance.showsFeatureBackground
    val blur = rememberCouiOpen17FolderBlur()
    val backdrop = LocalCouiOpen17Effects.current.backgroundBlur
    val enabled = backdrop && LocalDeskStyle.current.folderBlur
    val layer = rememberGraphicsLayer()
    DisposableEffect(depth, layer) {
        depth?.wallpaper = layer
        onDispose {
            if (depth?.wallpaper === layer) {
                depth.wallpaper = null
                depth.wallpaperBounds = null
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().onGloballyPositioned { depth?.wallpaperBounds = it }
            .drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            }.graphicsLayer {
                val p = depth?.folderMotion?.workspace?.value ?: 0f
                renderEffect = if (enabled) blur(p) else null
                // The mirror zooms into the texture. Never expose a gap at
                // the edges by shrinking a fullscreen composable.
                scaleX = 1f / (1f - .08f * p)
                scaleY = scaleX
            }.couiOpen17ShortcutBlur(flow && depth?.id != null, wallpaper = true) {
                depth?.progress ?: 0f
            }.background(background)) {
            if (flow) FlowBackground(primary, dark, animate = active)
        }
        DeskWallpaperShade(depth, dark, glass = enabled && flow, backdrop = backdrop)
    }
}

@Composable
private fun BoxScope.DeskWallpaperShade(depth: DeskDepth?, dark: Boolean, glass: Boolean, backdrop: Boolean) {
    Spacer(Modifier.matchParentSize().drawBehind {
        val folder = depth?.folderMotion?.workspace?.value ?: 0f
        if (folder > 0f) {
            if (glass) drawRect(Color(0x4D1C2634), alpha = folder)
            else drawRect(if (dark) Color.Black else Color.White, alpha = folder * if (dark) .48f else .90f)
        }
        val amount = depth?.progress ?: 0f
        if (amount > 0f) {
            if (!backdrop) drawRect(Color(0x66000000), alpha = amount)
            else {
                if (dark) drawRect(Color(0x78121821), alpha = amount)
                drawRect(Color(0x4D1C2634), alpha = amount)
            }
        }
    })
}

@Composable
internal fun DeskMenu(
    desk: DeskEditor, source: DeskItem, padding: PaddingValues, active: Boolean, fastDismiss: Boolean,
    onOpen: (FeatureTile) -> Unit, onScopeAction: (RestartTarget, ScopeAction) -> Unit,
    onRename: () -> Unit, onDissolve: () -> Unit,
) {
    val grid = desk.metrics ?: return
    val context = LocalContext.current
    // Resizing can also move the folder. Keep the outgoing popup over the old
    // anchor with its original options until its dismissal finishes.
    var closing by remember(source.id) { mutableStateOf<Pair<DeskItem, Int>?>(null) }
    LaunchedEffect(active) { if (active) closing = null }
    val item = if (active) source else closing?.first ?: source
    val tile = if (item.folder) null else FeatureTile.valueOf(item.id)
    val target = LocalDeskTargets.current[tile]
    val scope = if (target?.openApp == null && target?.restartScope == null && tile?.feature != null) {
        deskRestartTarget(tile.feature)
    } else null
    val showStyles = item.folder && item.w == 2 && item.h == 2
    val density = LocalDensity.current
    val edge = with(density) { 16.dp.roundToPx() }
    val rank = desk.activeFolder?.members?.indexOf(item.id) ?: -1
    val child = rank >= 0
    val folderGrid = desk.folderGrid?.takeIf { child && it.folderId == desk.folder }
    // fillTargetRect uses the resting icon bounds. A child's measured coordinates already
    // include the lift, so prefer its slot and only undo the transform during a page change.
    val plate = (if (!child) grid.plate(item) else folderGrid?.iconBounds(rank) ?: run {
        val childRect = desk.childRect(item.id) ?: return
        val lift = desk.depth?.takeIf { it.id == item.id }?.lift ?: 0f
        childRect.deflate((with(density) { 3.dp.toPx() } * lift).coerceAtMost(childRect.width * .25f))
    }).translate(-desk.origin)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val actions = buildList {
            if (tile != null) {
                if (target?.openApp == null) add(DeskAction(R.string.desk_open, "deskOpen") { onOpen(tile) })
                else add(DeskAction(R.string.desk_open_app, "deskOpen") { desk.done(); target.openApp.invoke() })
                if (scope != null) {
                    add(DeskAction(R.string.desk_restart_scope, "deskRestart") {
                        desk.done()
                        onScopeAction(scope, ScopeAction.Restart)
                    })
                    add(DeskAction(R.string.desk_reoptimize_scope, "deskReoptimize") {
                        desk.done()
                        onScopeAction(scope, ScopeAction.Reoptimize)
                    })
                } else if (target?.restartScope != null) {
                    add(DeskAction(R.string.desk_restart_scope, "deskRestart") { desk.done(); target.restartScope.invoke() })
                }
                if (tile.feature == null) add(DeskAction(R.string.desk_app_info, "deskInfo") {
                    desk.done()
                    val uri = Uri.fromParts("package", target?.packageName ?: context.packageName, null)
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)
                    if (intent.resolveActivity(context.packageManager) != null) context.startActivity(intent)
                })
                add(DeskAction(R.string.desk_multi, "deskMulti") { desk.multi() })
            }
            if (!child && (!item.folder || item.w == item.h)) {
                val grow = item.w == 1 && item.h == 1
                val label = when {
                    item.folder -> if (grow) R.string.desk_folder_larger else R.string.desk_folder_smaller
                    grow -> R.string.desk_larger
                    else -> R.string.desk_smaller
                }
                add(DeskAction(label, "deskToggleSize") {
                    val span = if (grow) 2 else 1
                    desk.layout.resize(item.id, span, span)?.let { resized ->
                        if (item.folder) {
                            closing = item to 90
                            desk.done()
                        }
                        desk.commit(resized)
                    }
                })
            }
            if (item.folder) {
                if (item.w > 1 || item.h > 1) add(DeskAction(R.string.desk_folder_open, "deskOpenFolder") {
                    closing = item to 180
                    desk.openFolder(item.id)
                })
                add(DeskAction(R.string.desk_rename, "deskRename") {
                    closing = item to 180
                    onRename()
                })
                add(DeskAction(R.string.desk_dissolve, "deskDissolve", onDissolve))
            }
        }
        val labels = actions.map { stringResource(it.label) }
        val material = LocalAppearance.current.style == UiStyle.MD3E
        val insets = WindowInsets.safeDrawing
        val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
        val left = maxOf(edge, insets.getLeft(density, direction))
        val right = constraints.maxWidth - maxOf(edge, insets.getRight(density, direction))
        val preferredWidth = if (material) 224.dp else CouiOpen17ShortcutWidth
        val width = with(density) { preferredWidth.roundToPx() }.coerceAtMost(right - left).coerceAtLeast(1)
        val columns = if (child) folderGrid?.columns ?: 3 else grid.columns
        val column = if (child) rank % columns else item.x
        val folderRow = if (child) rank / columns % (folderGrid?.rows ?: 3) else null
        val x = deskMenuLeft(plate, width, left, right, columns % 2 == 1 && column == columns / 2, grid.rtl)
        val top = maxOf(WindowInsets.statusBars.getTop(density) + edge, insets.getTop(density))
        val navigation = WindowInsets.navigationBars.getBottom(density)
        val bar = if (navigation == 0) edge else navigation + with(density) { 32.dp.roundToPx() }
        val bottom = constraints.maxHeight - maxOf(bar, insets.getBottom(density),
            with(density) { padding.calculateBottomPadding().roundToPx() })
        val desired = if (material) with(density) {
            (16.dp + 48.dp * (labels.size + if (showStyles) 1 else 0)).roundToPx()
        } else couiOpen17ShortcutHeightPx(labels, width, showStyles)
        val (above, y, limit) = deskMenuVertical(plate, top, bottom, desired, density.density, folderRow)
        val anchor = CouiOpen17ShortcutAnchor(above, ((plate.center.x - x) / width).coerceIn(0f, 1f),
            with(density) { width.toDp() }, with(density) { limit.toDp() }, fastDismiss, closing?.second,
            shadowInHost = true, pathOrigin = deskMenuPathOrigin(plate, x, y, width, above))
        val choices = if (!showStyles) null else CouiOpen17ShortcutChoices(
            groupLabel = stringResource(R.string.desk_folder_style),
            descriptions = listOf(stringResource(R.string.desk_nine), stringResource(R.string.desk_four),
                stringResource(R.string.desk_featured)),
            selectedIndex = item.style,
            modifier = { Modifier.testTag("deskStyle-$it") },
            icon = { index, color -> DeskFolderStyleIcon(index, color) },
            onSelect = { style ->
                if (active && style != item.style) {
                    desk.done()
                    desk.commit(desk.layout.style(item.id, style))
                }
            },
        )
        val dismiss: () -> Unit = { if (active) desk.done() }
        val select: (Int) -> Unit = { if (active) actions[it].run() }
        Box(Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset(x, y) }
            .width(anchor.width).height(0.dp)) {
            if (material) {
                MaterialDeskMenu(active, anchor, actions, labels, choices, dismiss, select)
                return@Box
            }
            CouiOpen17ShortcutMenu(
                show = active, anchor = anchor, labels = labels,
                onDismissRequest = dismiss, onItemClick = select,
                modifier = Modifier.testTag("deskMenu"), rowModifier = { Modifier.testTag(actions[it].tag) },
                leading = { index, color -> DeskActionIcon(actions[index].label, color) },
                destructiveIndex = actions.indexOfFirst { it.label == R.string.desk_dissolve },
                choices = choices,
            )
        }
    }
}

@Composable
private fun MaterialDeskMenu(
    active: Boolean, anchor: CouiOpen17ShortcutAnchor, actions: List<DeskAction>, labels: List<String>,
    choices: CouiOpen17ShortcutChoices?, dismiss: () -> Unit, select: (Int) -> Unit,
) {
    if (!active && anchor.fastDismiss) return
    val gap = with(LocalDensity.current) { 8.dp.roundToPx() }
    val position = remember(anchor.above, anchor.pivotX, gap) {
        object : DropdownMenuPopupPositionProvider {
            override val transformOrigin = TransformOrigin(anchor.pivotX, if (anchor.above) 1f else 0f)
            override fun calculatePosition(
                anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
            ): IntOffset {
                val y = if (anchor.above) anchorBounds.top - gap - popupContentSize.height else anchorBounds.bottom + gap
                return IntOffset(anchorBounds.left, y)
            }
        }
    }
    // The desk keeps the original pointer stream, BACK and taps outside the menu.
    // A focusable popup would prevent a second down on the resize grip.
    DropdownMenuPopup(
        expanded = active, onDismissRequest = dismiss, popupPositionProvider = position,
        properties = PopupProperties(focusable = false, dismissOnBackPress = false, dismissOnClickOutside = false),
        modifier = Modifier.width(anchor.width).heightIn(max = anchor.height).testTag("deskMenu"),
    ) {
        DropdownMenuGroup(MenuDefaults.groupShape(0, 1), modifier = Modifier.verticalScroll(rememberScrollState())) {
            val colors = MaterialTheme.colorScheme
            if (choices != null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).selectableGroup()
                    .semantics { contentDescription = choices.groupLabel }) {
                    choices.descriptions.forEachIndexed { index, label ->
                        val selected = index == choices.selectedIndex
                        Surface(
                            selected = selected, onClick = { choices.onSelect(index) },
                            modifier = choices.modifier(index).weight(1f).height(48.dp).semantics {
                                role = Role.RadioButton
                                contentDescription = label
                            },
                            shape = MaterialTheme.shapes.large,
                            color = if (selected) colors.secondaryContainer else Color.Transparent,
                            contentColor = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                        ) {
                            Box(contentAlignment = Alignment.Center) { choices.icon(index, LocalContentColor.current) }
                        }
                    }
                }
            }
            actions.forEachIndexed { index, action ->
                val tint = if (action.label == R.string.desk_dissolve) colors.error else Color.Unspecified
                DropdownMenuItem(
                    onClick = { select(index) }, text = { Text(labels[index]) },
                    shape = MenuDefaults.itemShape(index, actions.size).shape,
                    modifier = Modifier.fillMaxWidth().testTag(action.tag),
                    leadingIcon = { DeskActionIcon(action.label, LocalContentColor.current) },
                    colors = MenuDefaults.itemColors(textColor = tint, leadingIconColor = tint),
                )
            }
        }
    }
}

internal data class DeskMenuVertical(val above: Boolean, val anchorY: Int, val maxHeight: Int)

internal fun deskMenuVertical(
    plate: Rect, top: Int, bottom: Int, desired: Int, density: Float, folderRow: Int? = null,
): DeskMenuVertical {
    // C17 adds getDimensionPixelOffset(8dp) and getDimensionPixelSize(popup_padding_top).
    // The Compose popup rounds its own 8 dp, leaving the truncated half for this anchor.
    val couiGap = (8f * density).roundToInt()
    val launcherPadding = (8f * density).toInt()
    val upperAnchor = plate.top.roundToInt() - launcherPadding
    val lowerAnchor = plate.bottom.roundToInt() + launcherPadding
    val up = upperAnchor - couiGap - top
    val down = bottom - lowerAnchor - couiGap
    val above = when {
        up >= desired && down >= desired -> folderRow?.let { it > 1 } ?: (up > down)
        down >= desired -> false
        else -> up > down
    }
    return if (above) DeskMenuVertical(true, upperAnchor, up.coerceAtLeast(1))
        else DeskMenuVertical(false, lowerAnchor, down.coerceAtLeast(1))
}

internal fun deskMenuLeft(plate: Rect, width: Int, left: Int, right: Int,
    middle: Boolean, rtl: Boolean): Int {
    val canLeft = plate.left + width <= right
    val canRight = plate.right - width >= left
    val raw = when {
        middle -> plate.center.x - width * .5f
        canLeft && (!canRight || !rtl) -> plate.left
        canRight -> plate.right - width
        else -> plate.center.x - width * .5f
    }
    return raw.roundToInt().coerceIn(left, maxOf(left, right - width))
}

/** Launcher enables PopupMenuDomain's automatic edge slot. Use physical alignment after RTL
 * placement and safe-area clamping. The stationary plate excludes the two placement outsets. */
internal fun deskMenuPathOrigin(plate: Rect, x: Int, y: Int, width: Int, above: Boolean): Offset {
    val originX = when {
        plate.left.roundToInt() == x -> 0f
        plate.right.roundToInt() == x + width -> width.toFloat()
        else -> plate.center.x - x
    }
    val edgeY = if (above) plate.top else plate.bottom
    return Offset(originX, (edgeY.roundToInt() - y).toFloat())
}

private class DeskAction(val label: Int, val tag: String, val run: () -> Unit)

@Composable
private fun DeskFolderStyleIcon(index: Int, color: Color) {
    Canvas(Modifier.size(32.dp)) {
        val s = size.minDimension / 32f
        drawRoundRect(color, Offset(6*s, 6*s), Size(20*s, 20*s), CornerRadius(3*s), style = Stroke(1.6f*s))
        val n = if (index == 1) 2 else 3
        val pitch = if (n == 2) 7.5f else 5f
        for (i in 0 until n * n) {
            if (index == 2 && (i == 1 || i == 3 || i == 4)) continue
            val featured = index == 2 && i == 0
            val unit = (if (featured) 9f else pitch - 1f) * s
            drawRoundRect(color, Offset((9f + i % n * pitch) * s, (9f + i / n * pitch) * s), Size(unit, unit),
                CornerRadius((if (featured || n == 2) 1.4f else 1f) * s))
        }
    }
}

@Composable
private fun DeskActionIcon(action: Int, color: Color) {
    val iconSize = Modifier.size(20.dp)
    val icon = when (action) {
        R.string.desk_restart_scope -> R.drawable.ic_restart_scope
        R.string.desk_reoptimize_scope -> R.drawable.ic_reoptimize_scope
        else -> null
    }
    if (icon != null) {
        Glyph(icon, color, iconSize)
        return
    }
    Canvas(iconSize) {
        val s = size.width / 24f
        val line = 1.4f * s
        fun point(x: Int, y: Int) = Offset(x * s, y * s)
        fun stroke(a: Int, b: Int, c: Int, d: Int) =
            drawLine(color, point(a,b), point(c,d), line, StrokeCap.Round)
        fun box(x: Int, y: Int, side: Int) = drawRoundRect(color, point(x,y), Size(s * side, s * side),
            CornerRadius(2.5f * s), style = Stroke(line))
        when (action) {
            R.string.desk_folder_larger, R.string.desk_folder_smaller -> {
                drawRoundRect(color, Offset(2.7f*s, 2.7f*s), Size(13.5f*s, 13.5f*s),
                    CornerRadius(3.1f*s), style = Stroke(line))
                drawRoundRect(color, point(12,12), Size(9.3f*s, 9.3f*s), CornerRadius(2.1f*s), style = Stroke(line))
                stroke(6,6,10,10)
                if (action == R.string.desk_folder_larger) {
                    stroke(6,6,10,6); stroke(6,6,6,10)
                } else {
                    stroke(6,10,10,10); stroke(10,6,10,10)
                }
            }
            R.string.desk_folder_open -> {
                stroke(3,18,3,6); stroke(3,6,5,4); stroke(5,4,8,4); stroke(8,4,10,6)
                stroke(10,6,17,6); stroke(17,6,19,8); stroke(19,8,19,10)
                stroke(3,18,5,20); stroke(5,20,18,20); stroke(18,20,22,10)
                stroke(22,10,8,10); stroke(8,10,5,20)
            }
            R.string.desk_app_info -> {
                drawCircle(color, 9f * s, style = Stroke(line))
                drawCircle(color, 1.15f * s, point(12,8))
                stroke(12,12,12,16)
            }
            R.string.desk_multi -> {
                drawCircle(color, 9f * s, style = Stroke(line))
                stroke(7,12,11,16); stroke(11,16,17,9)
            }
            R.string.desk_larger -> {
                stroke(4,10,4,4); stroke(4,4,10,4); stroke(14,20,20,20); stroke(20,20,20,14)
                stroke(4,4,20,20)
            }
            R.string.desk_smaller -> {
                stroke(3,3,10,10); stroke(4,10,10,10); stroke(10,4,10,10)
                stroke(14,14,21,21); stroke(14,14,20,14); stroke(14,14,14,20)
            }
            R.string.desk_rename -> {
                stroke(4,16,16,4); stroke(4,16,4,20); stroke(4,20,8,20)
                stroke(8,20,20,8); stroke(16,4,20,8); stroke(13,7,17,11); stroke(14,20,21,20)
            }
            R.string.desk_dissolve -> { box(3,3,7); box(14,3,7); box(3,14,7); box(14,14,7) }
            else -> {
                stroke(11,4,5,4); stroke(5,4,4,5); stroke(4,5,4,19); stroke(4,19,5,20)
                stroke(5,20,19,20); stroke(19,20,20,19); stroke(20,19,20,13)
                stroke(11,13,20,4); stroke(14,4,20,4); stroke(20,4,20,10)
            }
        }
    }
}
