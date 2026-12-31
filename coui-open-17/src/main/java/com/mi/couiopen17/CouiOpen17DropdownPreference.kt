// Adapted from MiToverG422/ONextBox (ee2d691), ui/settings/ColorOsDropdownPreference.kt
package com.mi.couiopen17

import android.graphics.RectF
import android.view.ViewConfiguration
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal data class CouiOpen17Menu(val items: List<CouiOpen17MenuItem>)

internal data class CouiOpen17MenuItem(
    val text: String,
    val enabled: Boolean = true,
    val selected: Boolean = false,
    val destructive: Boolean = false,
)

// COUIMaskEffectDrawable uses a 0..10000 press fraction. A vertical
// COUITouchRecyclerView uses a separate, scalar distance spring for travel.
private val MenuPressSpring = spring<Float>(1f, 438.6491f, .0001f) // response .30
private val MenuTravelSpring = spring<Float>(1f, 1_754.5963f, 1f) // response .15
private val MixedMenuTravelSpring = spring<Float>(1f, 986.9604f, 1f) // response .20

internal data class PopupRowBounds(
    val top: Float,
    val height: Float,
    val radius: Float = height / 2f,
    val weight: Float = 1f,
    val leftInset: Float = 0f,
    val rightInset: Float = 0f,
) {
    val centerY get() = top + height * .5f

    // Interpolate both rectangle edges from the same bounded progress.
    fun toward(target: PopupRowBounds, progress: Float): PopupRowBounds {
        val t = progress.coerceIn(0f, 1f)
        fun mix(a: Float, b: Float) = a + (b - a) * t
        val y = mix(top, target.top).roundToInt()
        val bottom = mix(top + height, target.top + target.height).roundToInt()
        return PopupRowBounds(y.toFloat(), (bottom - y).toFloat(),
            mix(radius, target.radius), mix(weight, target.weight),
            mix(leftInset, target.leftInset), mix(rightInset, target.rightInset))
    }

    // NEW_G2 weights 1..2 transition from a capsule to a circular corner.
    // Interpolate the corner size here, reserving the Lp path for weights > 2.
    fun roundRadius(limit: Float): Float {
        val t = (2f - weight).coerceIn(0f, 1f)
        val corner = radius.coerceIn(0f, limit)
        return corner + (limit - corner) * t * t * (3f - 2f * t)
    }
}

internal fun popupMultilineRadius(profile: MaterialContour): Dp =
    if (profile == MaterialContour.ReducedMenu) 20.dp else 28.dp

/** Child heights include the item's own padding, but not the list's 8 dp end caps. */
internal class PopupRows(count: Int, choiceCount: Int = 0) {
    private val heights = IntArray(count)
    val multiline = BooleanArray(count)
    // Horizontal choices share the same drag target as text rows. Use measured
    // rectangles so mirrored layouts and unevenly rounded weights also match.
    val choices = Array(choiceCount) { IntRect.Zero }

    fun choiceAt(x: Float, y: Float, scroll: Int): Int {
        val index = choices.indexOfFirst {
            x >= it.left && x < it.right && y + scroll >= it.top && y + scroll < it.bottom
        }
        return if (index < 0) -1 else heights.size + index
    }

    fun choiceBounds(index: Int, scroll: Int, width: Int, inset: Int, radius: Float): PopupRowBounds {
        val rect = choices[index - heights.size]
        return PopupRowBounds((rect.top - scroll).toFloat(), rect.height.toFloat(), radius, 3f,
            (rect.left - inset).toFloat(), (width - rect.right - inset).toFloat())
    }

    fun measure(index: Int, height: Int) {
        heights[index] = height
    }

    fun indexAt(y: Float, scroll: Int): Int {
        val contentY = y + scroll
        if (contentY < 0f) return -1
        var bottom = 0
        for (index in heights.indices) {
            bottom += heights[index]
            if (contentY < bottom) return index
        }
        return -1
    }

    fun bounds(index: Int, scroll: Int, multilineRadius: Float): PopupRowBounds {
        var top = -scroll
        for (i in 0 until index) top += heights[i]
        val height = heights[index].toFloat()
        return if (multiline[index]) PopupRowBounds(top.toFloat(), height, multilineRadius, MaterialContour.Panel.weight)
        else PopupRowBounds(top.toFloat(), height)
    }
}

/** Pointer input supplies a relative anchor. Keyboard and accessibility use the centre.
 * Keep the anchor stable through the exit animation and recompute it after a resize. */
private class SelectionAnchor {
    var bounds by mutableStateOf(androidx.compose.ui.geometry.Rect.Zero)
    private var pending: Float? = null
    private var fraction by mutableStateOf(.5f)
    val x get() = bounds.left + fraction * bounds.width

    fun down(x: Float, width: Int) {
        pending = if (width > 0) (x / width).coerceIn(0f, 1f) else null
    }

    fun open() {
        fraction = pending ?: .5f
        pending = null
    }
}

@Composable
internal fun CouiOpen17WindowDropdownPreference(
    title: String,
    summary: String?,
    items: List<String>,
    selectedIndex: Int,
    enabled: Boolean,
    onSelectedIndexChange: (Int) -> Unit,
    interactionEnabled: Boolean = true,
    disabledItems: Set<Int> = emptySet(),
) {
    val entry = remember(items, selectedIndex, disabledItems) {
        CouiOpen17Menu(items.mapIndexed { i, label ->
            CouiOpen17MenuItem(label, enabled = i !in disabledItems, selected = i == selectedIndex)
        })
    }
    val actualEnabled = enabled && items.isNotEmpty()
    val canOpen = actualEnabled && interactionEnabled
    var expanded by remember(canOpen) { mutableStateOf(false) }
    val anchor = remember { SelectionAnchor() }
    val hapticFeedback = LocalHapticFeedback.current
    val actionColor = when {
        actualEnabled -> CouiOpen17Theme.colorScheme.onSurfaceVariantActions
        LocalCouiOpen17Dark.current -> Color(0x26FFFFFF)
        else -> Color(0x14000000)
    }
    BasicComponent(
        modifier = Modifier.settingsInteractionGate(interactionEnabled)
            .then(if (actualEnabled) Modifier else Modifier.semantics(mergeDescendants = true) {
                role = Role.DropdownList
                disabled()
            })
            .onGloballyPositioned { anchor.bounds = it.boundsInWindow() }
            .pointerInput(canOpen) {
                if (canOpen) awaitEachGesture {
                    val down = awaitFirstDown(false, PointerEventPass.Initial)
                    anchor.down(down.position.x, size.width)
                }
            },
        dropdown = when {
            !actualEnabled || !interactionEnabled -> DropdownAnchor.Disabled
            expanded -> DropdownAnchor.Expanded
            else -> DropdownAnchor.Collapsed
        },
        assignment = true,
        title = title,
        summary = summary,
        endActions = {
            val selectedText = items.getOrNull(selectedIndex)
            if (!selectedText.isNullOrEmpty()) {
                PreferenceAssignment(selectedText, actualEnabled)
            }
            CouiOpen17SettingsPopupArrow(tint = actionColor)
            CouiOpen17DropdownPopup(
                show = expanded,
                entry = entry,
                anchorCenterX = anchor.x,
                onDismissRequest = { expanded = false },
                onItemClick = { index ->
                    if (canOpen && expanded && entry.items.getOrNull(index)?.enabled == true) {
                        expanded = false
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                        onSelectedIndexChange(index)
                    }
                },
            )
        },
        onClick = {
            if (canOpen) {
                if (!expanded) {
                    anchor.open()
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                }
                expanded = !expanded
            }
        },
        role = Role.DropdownList,
        enabled = actualEnabled,
    )
}

// Launcher passes the same fixed width to both popup measurement limits.
val CouiOpen17ShortcutWidth = 216.dp
private val ChoiceHeight = 40.dp
private val ChoiceDividerHeight = 12.dp
private val ChoiceRadius get() = if (systemMenuContour == MaterialContour.ReducedMenu) 12.dp else 17.dp

@Composable
private fun popupBody() = CouiOpen17Theme.textStyles.body1.copy(
    fontSize = couiOpen17G5(15.sp), lineHeight = 1.1321.em, fontWeight = FontWeight.Normal,
)

/** Account for wrapping before choosing which side of the icon to open on. */
@Composable
fun couiOpen17ShortcutHeightPx(labels: List<String>, width: Int, hasChoices: Boolean): Int {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val style = popupBody()
    val density = LocalDensity.current
    return remember(labels, width, hasChoices, density, measurer, style) {
        with(density) {
            val padding = 8.dp.roundToPx() * 2
            val available = width - 3 * 20.dp.roundToPx() - 12.dp.roundToPx()
            val constraints = Constraints(maxWidth = available.coerceAtLeast(1))
            val header = if (hasChoices) ChoiceHeight.roundToPx() + ChoiceDividerHeight.roundToPx() else 0
            padding + header + labels.sumOf { label ->
                val height = measurer.measure(label, style, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    constraints = constraints).size.height
                maxOf(40.dp.roundToPx(), padding + height)
            }
        }
    }
}

class CouiOpen17ShortcutChoices(
    val groupLabel: String,
    val descriptions: List<String>,
    val selectedIndex: Int,
    val onSelect: (Int) -> Unit,
    val modifier: (Int) -> Modifier = { Modifier },
    val icon: @Composable (Int, Color) -> Unit,
)

@Composable
private fun ShortcutChoices(choices: CouiOpen17ShortcutChoices, rows: PopupRows, enabled: Boolean) {
    val dark = CouiOpen17Theme.isDark
    val ink = (if (dark) Color.White else Color.Black).copy(alpha = .9f)
    val tint = CouiOpen17Theme.primary.copy(alpha = if (dark) .20f else .12f)
    val shape = if (systemMenuContour == MaterialContour.ReducedMenu) RoundedCornerShape(ChoiceRadius)
        else CouiOpen17Theme.cardShape(ChoiceRadius, preferenceGroup = false)
    Column(Modifier.fillMaxWidth().onSizeChanged { rows.measure(0, it.height) }) {
        Row(Modifier.fillMaxWidth().selectableGroup().semantics { contentDescription = choices.groupLabel }) {
            Spacer(Modifier.width(12.dp))
            choices.descriptions.forEachIndexed { index, title ->
                if (index > 0) Spacer(Modifier.width(8.dp))
                val checked = index == choices.selectedIndex
                Box(Modifier.weight(1f).height(ChoiceHeight).onPlaced {
                    val x = it.positionInParent().x.roundToInt()
                    rows.choices[index] = IntRect(x, 0, x + it.size.width, it.size.height)
                }.background(if (checked) tint else Color.Transparent, shape)
                    .then(choices.modifier(index)).semantics {
                        selected = checked
                        role = Role.RadioButton
                        contentDescription = title
                        if (enabled) onClick { choices.onSelect(index); true } else disabled()
                    }.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                    choices.icon(index, ink)
                }
            }
            Spacer(Modifier.width(12.dp))
        }
        Box(Modifier.fillMaxWidth().height(ChoiceDividerHeight).padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center) {
            Spacer(Modifier.fillMaxWidth().height(.5.dp)
                .background(if (dark) Color(0x33FFFFFF) else Color(0x1F000000)))
        }
    }
}

/** The launcher adds a leading glyph and an optional folder-mode row to the
 * same moving selection mask and popup window that preferences use. */
@Composable
fun CouiOpen17ShortcutMenu(
    show: Boolean,
    anchor: CouiOpen17ShortcutAnchor,
    labels: List<String>,
    onDismissRequest: () -> Unit,
    onItemClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    rowModifier: (Int) -> Modifier = { Modifier },
    leading: @Composable (Int, Color) -> Unit,
    destructiveIndex: Int = -1,
    choices: CouiOpen17ShortcutChoices? = null,
) {
    val extra = if (choices == null) 0 else 1
    val entry = CouiOpen17Menu(buildList {
        if (choices != null) add(CouiOpen17MenuItem("", enabled = false))
        labels.forEachIndexed { index, label -> add(CouiOpen17MenuItem(label, destructive = index == destructiveIndex)) }
    })
    CouiOpen17DropdownPopup(show, entry, maxHeight = anchor.height, selectionMenu = false,
        shortcut = anchor, modifier = modifier, choices = choices,
        rowModifier = { rowModifier(it - extra) }, leading = { i, color -> leading(i - extra, color) },
        onDismissRequest = onDismissRequest, onItemClick = {
            if (it >= entry.items.size) choices?.onSelect(it - entry.items.size)
            else onItemClick(it - extra)
        })
}

@Composable
internal fun CouiOpen17DropdownPopup(
    show: Boolean,
    entry: CouiOpen17Menu,
    maxHeight: Dp? = null,
    anchorCenterX: Float? = null,
    selectionMenu: Boolean = true,
    shortcut: CouiOpen17ShortcutAnchor? = null,
    modifier: Modifier = Modifier,
    rowModifier: (Int) -> Modifier = { Modifier },
    leading: (@Composable (Int, Color) -> Unit)? = null,
    choices: CouiOpen17ShortcutChoices? = null,
    onDismissRequest: () -> Unit,
    onItemClick: (Int) -> Unit,
) {
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val viewConfiguration = LocalViewConfiguration.current
    val dragHaptic = LocalHapticFeedback.current
    val maskAnimationScope = rememberCoroutineScope()
    val gestureItems = entry.items
    var pressedIndex by remember(gestureItems) { mutableIntStateOf(-1) }
    var maskAnimationJob by remember(gestureItems) { mutableStateOf<Job?>(null) }
    val choiceCount = choices?.descriptions?.size ?: 0
    val rows = remember(entry.items.size, choiceCount) { PopupRows(entry.items.size, choiceCount) }
    var menuMask by remember(gestureItems) { mutableStateOf(PopupRowBounds(0f, 0f)) }
    val currentOnItemClick by rememberUpdatedState(onItemClick)
    val currentGestureItems by rememberUpdatedState(gestureItems)
    val currentShow by rememberUpdatedState(show)
    val maskProfile = systemMenuContour
    val multilineRadius = with(density) { popupMultilineRadius(maskProfile).roundToPx().toFloat() }
    val itemStyle = popupBody()
    val rowSize = Modifier.heightIn(min = 40.dp).padding(vertical = 8.dp)
    val pressProgress by animateFloatAsState(
        targetValue = if (pressedIndex >= 0) 1f else 0f,
        animationSpec = MenuPressSpring,
        label = "couiOpen17PopupSharedMaskPress",
    )
    val darkTheme = LocalCouiOpen17Dark.current
    val pressColor = couiOpen17HoverColor(darkTheme)

    val session = LocalCouiOpen17Render.current
    val maskPath = remember { android.graphics.Path() }
    val maskRect = remember { RectF() }

    CouiOpen17Popup(
        show = show,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        shortcut = shortcut,
        minWidth = shortcut?.width ?: 168.dp,
        maxWidth = shortcut?.width ?: 256.dp,
        maxHeight = maxHeight,
        anchorCenterX = anchorCenterX,
    ) {
        Box(
            modifier = Modifier
                .menuScrollIndicator(scrollState, darkTheme)
                .padding(vertical = 8.dp)
                .clipToBounds()
                .drawWithContent {
                    fun drawSharedMask() {
                        // One moving mask, following both edges of differently sized rows.
                        val bounds = menuMask
                        val inset = 8.dp.roundToPx().toFloat()
                        val left = inset + bounds.leftInset
                        val right = size.width - inset - bounds.rightInset
                        val width = right - left
                        if (width <= 0 || bounds.height <= 0f || pressProgress <= 0f) return
                        val color = pressColor.copy(alpha = pressColor.alpha * pressProgress)
                        val limit = minOf(width, bounds.height) / 2f
                        val weight = bounds.weight.coerceIn(1f, MaterialContour.Panel.weight)
                        val smooth = maskProfile != MaterialContour.ReducedMenu
                        val native = smooth && session.native
                        val radius = bounds.radius.coerceIn(0f, limit)
                        if (smooth && (native || weight > 2f)) {
                            maskRect.set(left, bounds.top, right, bounds.top + bounds.height)
                            maskPath.rewind()
                            if (!native || !addOplusSmoothRoundRect(maskPath, maskRect, radius, weight)) {
                                if (native) session.fail(RenderCapability.PATH, "menu mask unavailable")
                                maskPath.rewind()
                                if (weight > 2f) {
                                    MaterialContour.Panel.addTo(maskPath, maskRect, radius, weight)
                                } else {
                                    val r = bounds.roundRadius(limit)
                                    maskPath.addRoundRect(maskRect, r, r, android.graphics.Path.Direction.CW)
                                }
                            }
                            drawPath(maskPath.asComposePath(), color)
                        } else {
                            drawRoundRect(
                                color, Offset(left, bounds.top), Size(width, bounds.height),
                                CornerRadius(if (smooth) bounds.roundRadius(limit) else radius),
                            )
                        }
                    }
                    // COUITouchRecyclerView.dispatchDraw paints the shared mask last.
                    drawContent()
                    drawSharedMask()
                },
        ) {
            val stopLight = LocalCancelMenuLight.current
            Column(
                modifier = Modifier
                    .pointerInput(show, gestureItems, scrollState, rows, stopLight, multilineRadius) {
                        if (!show) return@pointerInput
                        awaitEachGesture {
                            fun enabledIndexAt(position: Offset): Int {
                                if (position.x < 0f || position.x >= size.width ||
                                    position.y < 0f || position.y >= size.height
                                ) return -1
                                val index = rows.indexAt(position.y, scrollState.value)
                                if (index == 0 && choices != null) {
                                    return rows.choiceAt(position.x, position.y, scrollState.value)
                                }
                                return index
                                    .takeIf { it in entry.items.indices && entry.items[it].enabled }
                                    ?: -1
                            }

                            fun targetBounds(index: Int): PopupRowBounds =
                                if (index < gestureItems.size) rows.bounds(index, scrollState.value, multilineRadius)
                                else rows.choiceBounds(index, scrollState.value, size.width, 8.dp.roundToPx(), ChoiceRadius.toPx())

                            try {
                                val down = awaitFirstDown(
                                    requireUnconsumed = false,
                                    pass = PointerEventPass.Main,
                                )
                                if (down.isConsumed) return@awaitEachGesture
                                val downIndex = enabledIndexAt(down.position)
                                if (choices != null && downIndex < 0) return@awaitEachGesture
                                val downScroll = scrollState.value
                                val scrollable = scrollState.maxValue > 0
                                var trackedIndex = downIndex
                                if (trackedIndex >= 0) {
                                    maskAnimationJob?.cancel()
                                    menuMask = targetBounds(trackedIndex)
                                    pressedIndex = trackedIndex
                                } else {
                                    pressedIndex = -1
                                }
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                    if (change == null || event.changes.size > 1 || change.isConsumed ||
                                        !currentShow || currentGestureItems != gestureItems
                                    ) {
                                        stopLight()
                                        return@awaitEachGesture
                                    }
                                    if (scrollable && (
                                        (change.position - down.position).getDistance() > viewConfiguration.touchSlop ||
                                            scrollState.value != downScroll || scrollState.isScrollInProgress
                                        )
                                    ) {
                                        stopLight()
                                        return@awaitEachGesture
                                    }

                                    val nextIndex = enabledIndexAt(change.position)
                                    if (change.changedToUpIgnoreConsumed()) {
                                        if (nextIndex >= 0 && (!scrollable || nextIndex == downIndex)) {
                                            change.consume()
                                            currentOnItemClick(nextIndex)
                                        }
                                        return@awaitEachGesture
                                    }

                                    if (!change.pressed) return@awaitEachGesture

                                    if (!scrollable) {
                                        // A gutter is not a new selection. Keep the current press there
                                        // while dragging, but do not activate anything on release.
                                        if (choices != null && nextIndex < 0 && change.position.x >= 0f &&
                                            change.position.x < size.width && change.position.y >= 0f &&
                                            rows.indexAt(change.position.y, scrollState.value) == 0) continue
                                        if (nextIndex != trackedIndex) {
                                            val reentering = trackedIndex < 0
                                            trackedIndex = nextIndex
                                            pressedIndex = nextIndex
                                            if (nextIndex >= 0) {
                                                val target = targetBounds(nextIndex)
                                                maskAnimationJob?.cancel()
                                                val start = menuMask
                                                val distance = kotlin.math.hypot(target.centerY - start.centerY,
                                                    target.leftInset - start.leftInset)
                                                val travel = if (choices != null) MixedMenuTravelSpring else MenuTravelSpring
                                                maskAnimationJob = maskAnimationScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                                    when {
                                                        reentering || distance == 0f -> menuMask = target
                                                        else -> animate(0f, distance, animationSpec = travel) { value, _ ->
                                                            menuMask = start.toward(target, value / distance)
                                                        }
                                                    }
                                                }
                                                dragHaptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                            }
                                        }
                                    }
                                }
                            } finally {
                                // clearSharedMask(true) fades out without freezing an
                                // in-flight move. A subsequent DOWN replaces it.
                                pressedIndex = -1
                            }
                        }
                    }
                    .verticalScroll(scrollState, enabled = scrollState.maxValue > 0),
            ) {
                entry.items.forEachIndexed { index, item ->
                    if (index == 0 && choices != null) {
                        ShortcutChoices(choices, rows, show)
                        return@forEachIndexed
                    }
                    val selected = item.selected
                    val titleColor = if (item.destructive && item.enabled) {
                        if (darkTheme) Color(0xFFFF6C61) else Color(0xFFDB382C)
                    } else if (!selectionMenu && item.enabled) {
                        CouiOpen17Theme.colorScheme.onSurface
                    } else if (darkTheme) {
                        if (item.enabled) Color(0xE6FFFFFF) else Color(0x4DFFFFFF)
                    } else {
                        if (item.enabled) Color(0xE6000000) else Color(0x42000000)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { rows.measure(index, it.height) }
                            .then(rowModifier(index))
                            .semantics(mergeDescendants = true) {
                                role = if (selectionMenu) Role.RadioButton else Role.Button
                                if (selectionMenu) this.selected = selected
                                if (item.enabled && show) {
                                    onClick {
                                        currentOnItemClick(index)
                                        true
                                    }
                                } else {
                                    disabled()
                                }
                            }
                            .then(rowSize),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (leading != null) {
                                leading(index, titleColor)
                                Spacer(Modifier.width(12.dp))
                            }
                            BasicText(
                                text = item.text,
                                style = itemStyle.copy(color = titleColor, fontWeight = FontWeight.Normal),
                                maxLines = 3,
                                onTextLayout = { rows.multiline[index] = it.lineCount > 1 },
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (selectionMenu && selected) {
                                Spacer(Modifier.width(8.dp))
                                CouiOpen17PopupCheck(
                                    tint = if (darkTheme) Color(0xE6FFFFFF) else Color(0xE6000000),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** COUITouchRecyclerView reserves the top and bottom of the whole panel, including end caps. */
@Composable
private fun Modifier.menuScrollIndicator(scroll: ScrollState, dark: Boolean): Modifier {
    val moving = scroll.isScrollInProgress
    val opacity by animateFloatAsState(
        targetValue = if (moving) 1f else 0f,
        animationSpec = if (moving) tween(0) else tween(
            durationMillis = ViewConfiguration.getScrollBarFadeDuration(),
            delayMillis = ViewConfiguration.getScrollDefaultDelay(),
        ),
        label = "couiOpen17PopupScrollIndicator",
    )
    return drawWithContent {
        drawContent()
        val range = scroll.maxValue
        if (range <= 0 || opacity <= 0f) return@drawWithContent
        val margin = 18.dp.toPx()
        val track = size.height - margin * 2f
        if (track <= 0f) return@drawWithContent
        val visible = scroll.viewportSize.toFloat()
        val height = (track * visible / (visible + range)).coerceIn(minOf(48.dp.toPx(), track), track)
        val top = margin + (track - height) * scroll.value / range
        val inset = 5.5.dp.toPx()
        val width = 14.dp.toPx() - 2f * inset
        val left = if (layoutDirection == LayoutDirection.Rtl) inset else size.width - inset - width
        val color = if (dark) Color(0x40FFFFFF) else Color(0x29000000)
        drawRoundRect(color, Offset(left, top), Size(width, height), CornerRadius(width / 2f), alpha = opacity)
    }
}

@Composable
private fun CouiOpen17PopupCheck(tint: Color) {
    Canvas(modifier = Modifier.size(24.dp)) {
        val scaleX = size.width / 24f
        val scaleY = size.height / 24f
        val path = Path().apply {
            moveTo(9f * scaleX, 12.435f * scaleY)
            lineTo(13.388f * scaleX, 17f * scaleY)
            lineTo(23f * scaleX, 7f * scaleY)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(
                width = 1.6.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}
