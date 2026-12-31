package com.mi.oruviax.ui.coui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.mi.couiopen17.CouiOpen17Item
import com.mi.couiopen17.CouiOpen17Theme
import com.mi.oruviax.R
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun OruviaDropdown(
    title: String, items: List<String>, selected: Int, enabled: Boolean,
    summary: String?, disabledItems: Set<Int>, select: (Int) -> Unit,
) {
    val active = enabled && items.isNotEmpty()
    var expanded by remember(active, title) { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val state = stringResource(if (expanded) R.string.expanded else R.string.collapsed)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val labelWidth = maxWidth * .42f
        CouiOpen17Item(
            title, Modifier.semantics(mergeDescendants = true) {
                role = Role.DropdownList
                stateDescription = state
            },
            summary = summary, enabled = active,
            onClick = {
                if (active) {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    expanded = !expanded
                }
            },
            trailing = {
                val ink = CouiOpen17Theme.secondary
                val open by animateFloatAsState(if (expanded) 1f else 0f, tween(185), label = "menuChevron")
                Row(Modifier.widthIn(max = labelWidth).alpha(if (active) 1f else .4f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(items.getOrNull(selected).orEmpty(), Modifier.weight(1f, fill = false),
                        style = TextStyle(ink, 13.sp, textAlign = TextAlign.End),
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Canvas(Modifier.size(16.dp)) {
                        val pitch = size.width / 5
                        for (x in -2..2) {
                            val y = (1 - abs(x)) * (1f - 2f * open)
                            drawCircle(lerp(ink, OruviaSignal, open), pitch * .39f, center + Offset(x * pitch, y * pitch))
                        }
                    }
                }
            },
        )
        OruviaMenu(expanded, { expanded = false }, items, title, selected, disabledItems) { index ->
            if (expanded && active && index in items.indices && index !in disabledItems) {
                expanded = false
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                select(index)
            }
        }
    }
}

@Composable
internal fun OruviaActionMenu(show: Boolean, dismiss: () -> Unit, labels: List<String>, select: (Int) -> Unit) {
    OruviaMenu(show, dismiss, labels, select = select)
}

/** Anchor at the trailing edge and open upwards when the lower half cannot fit the card. */
private class MenuPosition(val bounds: IntRect, val gap: Int) : PopupPositionProvider {
    var above by mutableStateOf(false)
        private set

    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
    ): IntOffset {
        val x = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - popupContentSize.width else anchorBounds.left
        val belowSpace = bounds.bottom - anchorBounds.bottom - gap
        above = popupContentSize.height > belowSpace && anchorBounds.top - gap - bounds.top > belowSpace
        val y = if (above) anchorBounds.top - gap - popupContentSize.height else anchorBounds.bottom + gap
        return IntOffset(
            x.coerceIn(bounds.left, maxOf(bounds.left, bounds.right - popupContentSize.width)),
            y.coerceIn(bounds.top, maxOf(bounds.top, bounds.bottom - popupContentSize.height)),
        )
    }
}

@Composable
private fun OruviaMenu(
    show: Boolean, dismiss: () -> Unit, labels: List<String>, title: String? = null,
    selected: Int = -1, disabledItems: Set<Int> = emptySet(), select: (Int) -> Unit,
) {
    var mounted by remember { mutableStateOf(false) }
    if ((!show && !mounted) || labels.isEmpty()) return
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(show) {
        mounted = true
        reveal.animateTo(if (show) 1f else 0f, tween(if (show) 205 else 125))
        if (!show) mounted = false
    }

    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val window = LocalWindowInfo.current.containerSize
    val safe = WindowInsets.safeDrawing
    val gap = with(density) { 8.dp.roundToPx() }
    val bounds = IntRect(
        safe.getLeft(density, direction) + gap, safe.getTop(density) + gap,
        window.width - safe.getRight(density, direction) - gap, window.height - safe.getBottom(density) - gap,
    )
    if (bounds.width <= 0 || bounds.height <= 0) return
    val position = remember(bounds, gap) { MenuPosition(bounds, gap) }
    val choice = title != null
    val availableWidth = with(density) { bounds.width.toDp() }
    // Measure the widest option including its dot indicator. Only wrap at the card/window limit.
    val width = if (choice) {
        Modifier.widthIn(min = minOf(152.dp, availableWidth), max = minOf(244.dp, availableWidth))
            .width(IntrinsicSize.Max)
    } else Modifier.width(minOf(210.dp, availableWidth))
    val inset = if (choice) 4.dp else 7.dp
    val rowHeight = if (choice) 40.dp else 48.dp
    val rowPadding = if (choice) PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        else PaddingValues(horizontal = 15.dp, vertical = 11.dp)
    val heightLimit = if (choice) rowHeight * 9 + inset * 2 else 420.dp
    val maxHeight = minOf(heightLimit, with(density) { bounds.height.toDp() })
    Popup(
        popupPositionProvider = position, onDismissRequest = dismiss,
        properties = PopupProperties(focusable = true),
    ) {
        val rowRadius = if (choice) 14.dp else 15.dp
        val shape = RoundedCornerShape(rowRadius + inset)
        val ink = CouiOpen17Theme.onSurface
        val paper = CouiOpen17Theme.card
        val scroll = rememberScrollState()
        var selectedCenter by remember(selected) { mutableIntStateOf(0) }
        // Use the measured rows so long translations and large fonts scroll to the correct option.
        LaunchedEffect(selectedCenter, scroll.viewportSize) {
            if (selectedCenter > 0 && scroll.viewportSize > 0) {
                scroll.scrollTo((selectedCenter - scroll.viewportSize / 2).coerceAtLeast(0))
            }
        }
        Column(
            width.heightIn(max = maxHeight)
                .testTag(if (choice) "oruviaDropdownSurface" else "oruviaActionMenuSurface")
                .graphicsLayer {
                    val t = reveal.value
                    transformOrigin = TransformOrigin(if (direction == LayoutDirection.Ltr) 1f else 0f,
                        if (position.above) 1f else 0f)
                    scaleX = .94f + .06f * t
                    scaleY = .83f + .17f * t
                    alpha = (t * 1.45f).coerceAtMost(1f)
                }
                .clip(shape).background(paper).border(1.dp, ink.copy(alpha = .16f), shape)
                .padding(inset).verticalScroll(scroll, enabled = scroll.maxValue > 0)
                .then(if (title != null) Modifier.selectableGroup().semantics { paneTitle = title } else Modifier),
            verticalArrangement = Arrangement.spacedBy(if (choice) 0.dp else 2.dp),
        ) {
            labels.forEachIndexed { index, label ->
                val checked = choice && selected == index
                val enabled = index !in disabledItems
                val source = remember { MutableInteractionSource() }
                val pressed by source.collectIsPressedAsState()
                val focused by source.collectIsFocusedAsState()
                val click: () -> Unit = { if (show && enabled) select(index) }
                val input = if (choice) Modifier.selectable(checked, source, null, enabled, Role.RadioButton, click)
                    else Modifier.clickable(source, null, enabled, role = Role.Button, onClick = click)
                val fill = if (checked) ink else paper
                val text = if (checked) paper else ink
                val down by animateFloatAsState(if (pressed || focused) 1f else 0f,
                    tween(if (pressed) 65 else 145), label = "menuPress")
                Row(
                    Modifier.fillMaxWidth().heightIn(min = rowHeight)
                        .then(if (checked) Modifier.onPlaced {
                            selectedCenter = it.positionInParent().y.roundToInt() + it.size.height / 2
                        } else Modifier)
                        .alpha(if (enabled) 1f else .38f)
                        .background(lerp(fill, text, down * .12f), RoundedCornerShape(rowRadius))
                        .then(input).padding(rowPadding),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(label, Modifier.weight(1f),
                        style = TextStyle(text, 15.sp, if (checked) FontWeight.SemiBold else FontWeight.Medium))
                    if (choice) Canvas(Modifier.size(18.dp)) {
                        if (checked) drawCircle(OruviaSignal)
                        val pitch = size.width / 5f
                        for (x in -1..1) for (y in -1..1) {
                            if (checked || x != 0 || y != 0) {
                                drawCircle(if (checked) Color.White else ink.copy(alpha = .32f), pitch * .32f,
                                    center + Offset(x * pitch, y * pitch))
                            }
                        }
                    }
                }
            }
        }
    }
}
