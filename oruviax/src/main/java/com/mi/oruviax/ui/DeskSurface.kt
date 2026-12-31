package com.mi.oruviax.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mi.couiopen17.CouiOpen17FloatingAction
import com.mi.couiopen17.CouiOpen17FloatingActions
import com.mi.couiopen17.CouiOpen17PageScroll
import com.mi.couiopen17.CouiOpen17Theme
import com.mi.oruviax.R
import com.mi.oruviax.ui.navigation.LocalFeatureOwner

// PopupBlurView uses ObjectAnimator's default accelerate/decelerate curve.
private val shortcutExposure = Easing { (.5 - .5 * kotlin.math.cos(kotlin.math.PI * it)).toFloat() }

@Composable
internal fun DeskSurface(
    active: Boolean, searching: Boolean, padding: PaddingValues, scroll: CouiOpen17PageScroll,
    onOpen: (FeatureTile) -> Unit, onScopeAction: (RestartTarget, ScopeAction) -> Unit,
    content: @Composable (DeskEditor) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val storage = LocalDeskStorage.current ?: remember(context) { DeskStorage(context) }
    val folderId = rememberSaveable { mutableStateOf<String?>(null) }
    val columns = LocalDeskStyle.current.columns
    val desk = remember(storage) { DeskEditor(storage.tiles.map { it.name }, storage, folderId, columns) }
    val owner = LocalFeatureOwner.current
    val host = owner?.host
    LaunchedEffect(active, searching) {
        if (searching || !active && host?.flight == null) {
            desk.done()
            desk.folder = null
        }
    }
    val folder = rememberDeskFolderPanel(desk)
    val enabled = active && !searching
    BackHandler(enabled && folder == null && desk.editing) { desk.done() }
    val motion = remember(folder?.id, desk.openGeneration) { DeskFolderMotion() }
    val returning = desk.previewReturn
    LaunchedEffect(returning, desk.editing, desk.drag) {
        if (returning != null) {
            if (!desk.editing && desk.drag == null) returning.slideHome()
            if (desk.previewReturn === returning) desk.previewReturn = null
        }
    }
    var rename by remember { mutableStateOf<String?>(null) }
    var dissolve by remember { mutableStateOf<String?>(null) }
    val focused = desk.shortcut(desk.focus)?.takeIf { enabled && desk.drag == null && desk.resize == null }
    val depth = LocalDeskDepth.current ?: remember { DeskDepth() }
    val density = LocalDensity.current.density
    SideEffect {
        depth.density = density
        depth.folderMotion = motion.takeIf { folder != null }
    }
    val manipulating = desk.drag != null || desk.resize != null
    val fastDismiss = manipulating || desk.multiple
    LaunchedEffect(focused?.id, fastDismiss, folder?.id) {
        if (focused != null) depth.id = focused.id
        val target = if (focused == null) 0f else 1f
        val duration = when {
            desk.resize != null || desk.multiple -> 100
            folder != null && focused == null && desk.drag == null -> 200
            else -> 330
        }
        // Separate the popup exposure from the pre-drag spring. On hand-off
        // the drag view already owns the current scale, never replay the lift.
        if (desk.drag != null) depth.lift = 0f
        coroutineScope {
            if (depth.progress != target) launch {
                animate(depth.progress, target, animationSpec = tween(duration, easing = shortcutExposure)) { value, _ ->
                    // MOVE can promote a drag before recomposition cancels this
                    // coroutine. Never publish another entering frame after handoff.
                    if (focused == null || desk.focus == focused.id) depth.progress = value
                }
            }
            if (depth.lift != target) launch {
                // Once the grip owns the pointer, let the lift settle at
                // the grip's spring period (0.25 s) to avoid opposing
                // the first drag with the long-press scale for half a second.
                val stiffness = if (desk.resize != null) 631.65f else 157.91367f
                animate(depth.lift, target, animationSpec = spring(dampingRatio = 1f,
                    stiffness = stiffness, visibilityThreshold = .001f)) { value, _ -> depth.lift = value }
            }
        }
        if (focused == null) depth.id = null
    }
    DisposableEffect(depth, desk) {
        depth.editor = desk
        desk.depth = depth
        onDispose {
            desk.depth = null
            if (depth.editor === desk) {
                depth.editor = null
                depth.folderMotion = null
                depth.id = null
                depth.progress = 0f
                depth.lift = 0f
            }
        }
    }
    dissolve?.let { id ->
        val title = stringResource(R.string.desk_dissolve)
        LocalAppearance.current.style.kit.Dialog(DialogSpec(title, title, { dissolve = null },
            summary = stringResource(R.string.desk_dissolve_detail), cancel = stringResource(R.string.cancel),
            confirm = {
                desk.commit(desk.layout.dissolve(id))
                dissolve = null
            }))
    }
    BoxWithConstraints(Modifier.fillMaxSize().testTag("deskSurface").onGloballyPositioned { desk.root = it }) {
        val bottom = padding.calculateBottomPadding()
        val density = LocalDensity.current
        val topPx = with(density) { padding.calculateTopPadding().toPx() }
        val bottomPx = with(density) { bottom.toPx() }
        val height = constraints.maxHeight.toFloat()
        SideEffect {
            desk.viewportTop = topPx
            desk.viewportBottom = height - bottomPx
        }
        Box(Modifier.fillMaxSize().deskInput(desk, enabled && (!motion.dismissing || motion.released || desk.drag != null), LocalHapticFeedback.current, bottomPx, owner)) {
            val showActions = desk.multiple && !manipulating && desk.folder == null && enabled
            DeskFloatingActions(
                visible = showActions, bottomInset = bottom,
                modifier = Modifier.testTag("deskActions").onGloballyPositioned { desk.toolbar = it },
                content = {
                    val retained = (desk.shortcut(depth.id) ?: desk.item(depth.id))?.takeIf { enabled }
                    val menuItem = focused ?: retained
                    val palette = LocalPalette.current
                    val surface = if (LocalAppearance.current.style == UiStyle.MD3E)
                        MaterialTheme.colorScheme.surfaceContainer else CouiOpen17Theme.surface
                    DeskWallpaper(palette.primary, deskIsDark, active, surface)
                    // The menu window receives taps. Only its shadow belongs behind the lifted item.
                    if (menuItem != null) key(menuItem.id) {
                        DeskMenu(desk, menuItem, padding, focused != null, fastDismiss,
                            onOpen = { tile ->
                                desk.done()
                                owner?.anchorFor(tile.destination)?.launch?.invoke() ?: onOpen(tile)
                            },
                            onScopeAction = onScopeAction,
                            onRename = { rename = menuItem.id; desk.openFolder(menuItem.id) },
                            onDissolve = { desk.done(); dissolve = menuItem.id })
                    }
                    // FolderAnimUtil applies MIRROR_BLUR to the wallpaper. The
                    // workspace itself returns with the 400 ms scale/alpha track.
                    Box(Modifier.fillMaxSize().graphicsLayer {
                        scaleX = motion.workspaceScale
                        scaleY = scaleX
                        alpha = (1f - motion.fade.value).coerceIn(0f, 1f)
                    }.onGloballyPositioned { desk.workspace = it }) { content(desk) }
                    if (folder != null) key(folder.id, desk.openGeneration) {
                        val shown = desk.candidate.items.firstOrNull { it.id == folder.id && desk.activeFolder != null } ?: folder
                        DeskOpenFolder(shown, Modifier.fillMaxSize(), desk = desk,
                            editing = desk.multiple, active = enabled && !manipulating && desk.focus == null,
                            onDismiss = {
                                if (desk.folder == folder.id) {
                                    desk.focus = null
                                    desk.folder = null
                                }
                                rename = null
                            },
                            onRename = { desk.commit(desk.layout.rename(folder.id, it)) },
                            onBounds = { desk.folderBounds = it },
                            sourceBounds = desk.metrics?.plate(folder), motion = motion, dragging = desk.drag != null,
                            renameOnOpen = rename == folder.id,
                            onOpen = onOpen,
                        )
                    }
                    desk.drag?.let { DeskDragArtwork(desk, it) }
                    BackHandler(enabled && folder != null && desk.focus != null) { desk.done() }
                    BackHandler(enabled && (desk.drag?.let { it.destination == null } == true || desk.resize != null)) {
                        desk.cancelGesture()
                    }
                },
            ) { DeskActions(desk, showActions) }
            desk.drag?.let { drag ->
                DeskEdgeScroll(desk, drag, scroll)
            }
        }
    }
}

@Composable
private fun DeskFloatingActions(
    visible: Boolean, bottomInset: Dp, modifier: Modifier,
    content: @Composable BoxScope.() -> Unit, actions: @Composable RowScope.() -> Unit,
) {
    if (LocalAppearance.current.style.isCoui) {
        CouiOpen17FloatingActions(visible, bottomInset, modifier, content, actions)
        return
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize(), content = content)
        AnimatedVisibility(
            visible, modifier = Modifier.align(Alignment.BottomCenter)
                .padding(horizontal = 12.dp).padding(bottom = bottomInset + 12.dp),
        ) {
            Surface(modifier, shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    .horizontalScroll(rememberScrollState(), enabled = visible),
                    verticalAlignment = Alignment.CenterVertically, content = actions)
            }
        }
    }
}

@Composable
private fun DeskActionButton(
    text: String, enabled: Boolean, modifier: Modifier, primary: Boolean = false, onClick: () -> Unit,
) {
    if (LocalAppearance.current.style.isCoui) {
        CouiOpen17FloatingAction(text, enabled, modifier, primary, onClick)
    } else if (primary) {
        Button(onClick, modifier, enabled) { Text(text) }
    } else {
        TextButton(onClick, modifier, enabled) { Text(text) }
    }
}

@Composable
private fun RowScope.DeskActions(desk: DeskEditor, enabled: Boolean) {
    // Closing multi-select clears the model immediately. Keep the last visible
    // actions and count until the (already disabled) row has finished sliding out.
    val last = remember(desk) { mutableStateOf(desk.selected to desk.layout) }
    val model = if (enabled) desk.selected to desk.layout else last.value
    if (enabled) SideEffect { last.value = model }
    val (choices, layout) = model
    val visible = layout.items.filterNot { it.folder }.map { it.id }
    val all = choices.isNotEmpty() && choices.containsAll(visible)
    if (visible.isNotEmpty() || choices.isNotEmpty()) {
        val label = stringResource(if (all) R.string.desk_none else R.string.desk_all)
        DeskActionButton("$label  ${choices.size}", enabled,
            Modifier.testTag("deskAll").animateContentSize(tween(200), Alignment.Center)) {
            desk.selected = if (all) emptyList() else (choices + visible).distinct()
        }
    }
    val groupable = choices.size >= 2
    AnimatedVisibility(
        visible = groupable,
        enter = expandHorizontally(tween(220), expandFrom = Alignment.CenterHorizontally) + fadeIn(tween(160)),
        exit = shrinkHorizontally(tween(200), shrinkTowards = Alignment.CenterHorizontally) + fadeOut(tween(110)),
    ) {
        DeskActionButton(stringResource(R.string.desk_group), enabled && groupable,
            Modifier.testTag("deskGroup")) {
            val first = choices.first()
            // Materialize a selected folder child before using it as the group anchor.
            val base = if (desk.item(first) != null) desk.layout else desk.layout.move(listOf(first), 0, 0)
            val result = base?.merge(choices.drop(1), first)
            if (result != null) {
                desk.commit(result)
                desk.done()
                desk.focus = result.items.firstOrNull { first in it.members }?.id
            }
        }
    }
    DeskActionButton(stringResource(R.string.desk_done), enabled,
        Modifier.testTag("deskDone"), primary = true) { desk.done() }
}
