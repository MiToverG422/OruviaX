// Spacing and grouping from ONextBox ee2d691, SettingsComponents and SettingsPageSurface.
package com.mi.couiopen17

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mi.uifoundation.SettingsDataList
import com.mi.uifoundation.SettingsListGroup
import kotlin.math.abs

typealias CouiOpen17Slot = @Composable () -> Unit

@Composable
fun CouiOpen17NotesBody(text: String, modifier: Modifier) {
    Text(text, modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        style = CouiOpen17Theme.textStyles.body1, color = CouiOpen17Theme.secondary, fontSize = 13.sp, lineHeight = 20.sp)
}

@Composable
fun CouiOpen17CardDivider() {
    val thickness = with(LocalDensity.current) { preferenceDividerThicknessPx().toDp() }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = thickness,
        color = CouiOpen17Theme.colorScheme.dividerLine)
}

@Composable
fun CouiOpen17JumpItem(title: String, value: String, click: () -> Unit) {
    BasicComponent(
        title = title,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        assignment = true,
        endActions = {
            if (value.isNotEmpty()) PreferenceAssignment(value)
            CouiOpen17SettingsJumpArrow()
        },
        onClick = click,
    )
}

@Composable
fun CouiOpen17Group(title: String?, items: List<CouiOpen17Slot>, bottomPadding: Dp? = null) {
    if (title != null) CouiOpen17GroupTitle(text = title)
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            .padding(bottom = bottomPadding ?: 16.dp).couiOpen17ScrollEntrance(),
        cornerRadius = CouiOpen17Theme.corner,
        preferenceGroup = true,
    ) {
        val contacts = rememberRowContacts(items.size)
        items.forEachIndexed { index, item -> PreferenceRow(index, contacts, item) }
    }
}

@Composable
private fun rememberRowContacts(count: Int): List<MutableState<Boolean>> =
    remember(count) { List(count) { mutableStateOf(false) } }

@Composable
private fun PreferenceRow(index: Int, contacts: List<MutableState<Boolean>>, item: CouiOpen17Slot) {
    val line = if (index == 0) Modifier else
        Modifier.preferenceDivider(contacts[index - 1], contacts[index], CouiOpen17Theme.colorScheme.dividerLine)
    CompositionLocalProvider(
        LocalPreferenceEdges provides PreferenceEdges.at(index, contacts.lastIndex),
        LocalPreferenceContact provides contacts[index],
    ) {
        Column(Modifier.fillMaxWidth().then(line)) { item() }
    }
}

/** Long cards keep their end contours and divider feedback while only visible rows are composed. */
@Composable
fun CouiOpen17DataList(
    modifier: Modifier, padding: PaddingValues, groupSizes: List<Int>,
    standaloneGroups: Set<Int> = emptySet(), row: @Composable (Int, Int) -> Unit,
) = CouiOpen17DataList(modifier, padding, groupSizes.mapIndexed { group, count ->
    SettingsListGroup(count, standalone = group in standaloneGroups)
}, rememberLazyListState(), row)

@Composable
fun CouiOpen17DataList(
    modifier: Modifier, padding: PaddingValues, groups: List<SettingsListGroup>,
    state: LazyListState, row: @Composable (Int, Int) -> Unit,
) {
    val contacts = groups.map { rememberRowContacts(it.count) }
    // Only moving lists need an opaque equivalent of the translucent night surface:
    // the labels of a row passing underneath must not show through the lifted row.
    val card = CouiOpen17Theme.card
    val solid = card.compositeOver(CouiOpen17Theme.surface)
    val list = modifier.movingGroupSurface(state, groups, solid)
    SettingsDataList(list, padding, state, groups, 0.dp, { CouiOpen17GroupTitle(it) }) { group, index ->
        val section = groups[group]
        if (section.standalone) row(group, index)
        else {
            val edges = PreferenceEdges.at(index, section.count - 1)
            Column(Modifier.fillMaxWidth().dataRowSurface(edges, if (section.raisedKey == null) card else solid)) {
                PreferenceRow(index, contacts[group]) { row(group, index) }
            }
        }
    }
}

/** Keep the group filled while a spring opens a gap between two moving rows. */
@Composable
private fun Modifier.movingGroupSurface(
    state: LazyListState, groups: List<SettingsListGroup>, color: Color,
): Modifier {
    if (groups.none { it.raisedKey != null }) return this
    val shape = CouiOpen17Theme.cardShape
    return drawWithCache {
        val info = state.layoutInfo
        val inset = 16.dp.roundToPx().toFloat()
        val width = size.width - 2 * inset
        val outlines = groups.mapIndexedNotNull { group, section ->
            if (section.raisedKey == null || width <= 0f) return@mapIndexedNotNull null
            val first = info.visibleItemsInfo.firstOrNull { it.contentType == group } ?: return@mapIndexedNotNull null
            val last = info.visibleItemsInfo.last { it.contentType == group }
            val height = (last.offset + last.size - first.offset).toFloat()
            if (height <= 0f) return@mapIndexedNotNull null
            val top = (first.offset - info.viewportStartOffset).toFloat()
            top to shape.createOutline(Size(width, height), layoutDirection, this)
        }
        onDrawBehind {
            clipRect {
                for ((top, outline) in outlines) translate(inset, top) { drawOutline(outline, color) }
            }
        }
    }
}

@Composable
private fun Modifier.dataRowSurface(edges: PreferenceEdges, color: Color): Modifier {
    if (edges == PreferenceEdges.Middle) return background(color)
    val shape = CouiOpen17Theme.cardShape
    if (edges == PreferenceEdges.Only) return background(color, shape)
    // Draw the exposed half of the actual card contour. The joining edge stays square
    // for both smooth corners and the native OPlus path.
    return drawWithCache {
        val outline = shape.createOutline(Size(size.width, size.height * 2), layoutDirection, this)
        val top = if (edges.top) 0f else -size.height
        onDrawBehind {
            clipRect { translate(top = top) { drawOutline(outline, color) } }
        }
    }
}

@Composable
fun CouiOpen17Item(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    trailing: CouiOpen17Slot = {},
    leading: CouiOpen17Slot? = null,
    below: CouiOpen17Slot? = null,
) {
    BasicComponent(
        modifier = modifier, title = title, summary = summary, startAction = leading,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        onClick = onClick, enabled = enabled, endActions = { trailing() }, bottomAction = below,
    )
}

/** Information and settings rows share the same title and summary metrics in C17. */
@Composable
fun CouiOpen17DataItem(
    title: String, summary: String, modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null, trailing: CouiOpen17Slot = {},
) {
    CouiOpen17Item(title, modifier, summary, onClick, trailing = trailing)
}

@Composable
fun CouiOpen17Toggle(checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    CouiOpen17Switch(checked = checked, onCheckedChange = change, enabled = enabled,
        modifier = Modifier.clearAndSetSemantics { })
}

// Hold the row's indication while its switch owns a press or horizontal drag.
@Composable
fun CouiOpen17SwitchPreference(
    title: String,
    checked: Boolean,
    summary: String? = null,
    enabled: Boolean = true,
    change: (Boolean) -> Unit,
) = SwitchPreferenceRow(title, checked, summary, enabled, loading = null, change = change)

/**
 * Tap-only asynchronous switch. Keep [checked] unchanged while [loading] and
 * publish the new value with loading=false only after the request succeeds.
 */
@Composable
fun CouiOpen17LoadingSwitchPreference(
    title: String,
    checked: Boolean,
    loading: Boolean,
    summary: String? = null,
    enabled: Boolean = true,
    onRequest: (Boolean) -> Unit,
) = SwitchPreferenceRow(title, checked, summary, enabled, loading, onRequest)

@Composable
private fun SwitchPreferenceRow(
    title: String,
    checked: Boolean,
    summary: String?,
    enabled: Boolean,
    loading: Boolean?,
    change: (Boolean) -> Unit,
) {
    var switchPressed by remember { mutableStateOf(false) }
    val toggle = rememberCouiOpen17HapticToggle(change)
    val busy = loading == true
    val status = if (busy) stringResource(R.string.coui_open_17_switch_loading) else null
    BasicComponent(
        modifier = Modifier.semantics(mergeDescendants = true) {
            role = Role.Switch
            toggleableState = ToggleableState(checked)
            if (!enabled || busy) disabled()
            if (status != null) {
                stateDescription = status
                liveRegion = LiveRegionMode.Polite
            }
        },
        title = title,
        summary = summary?.takeIf { it.isNotBlank() },
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        endActions = {
            CouiOpen17Switch(
                checked = checked,
                enabled = enabled,
                loading = loading,
                modifier = Modifier.clearAndSetSemantics { },
                onCheckedChange = toggle.takeIf { enabled && !busy },
                onPressStateChange = { switchPressed = it },
            )
        },
        onClick = if (busy || !enabled) null else ({ toggle(!checked) }),
        role = Role.Switch,
        holdDownState = switchPressed,
        enabled = enabled,
    )
}

@Composable
fun CouiOpen17ActionMenu(show: Boolean, dismiss: () -> Unit, labels: List<String>, select: (Int) -> Unit) {
    // Like ONextBox's LogsTopBarActions, one gesture spans all rows of this popup.
    val actions = remember(labels) { CouiOpen17Menu(labels.map { CouiOpen17MenuItem(text = it) }) }
    CouiOpen17DropdownPopup(
        show = show, entry = actions, selectionMenu = false,
        onDismissRequest = dismiss, onItemClick = select,
    )
}

@Composable
fun CouiOpen17DropdownPreference(
    title: String,
    items: List<String>,
    selected: Int,
    enabled: Boolean = true,
    summary: String? = null,
    disabledItems: Set<Int> = emptySet(),
    select: (Int) -> Unit,
) {
    CouiOpen17WindowDropdownPreference(
        title = title, items = items, selectedIndex = selected, enabled = enabled,
        summary = summary, disabledItems = disabledItems, onSelectedIndexChange = select,
    )
}

/** Normalized 0..1 with one haptic tick per changed percentage. */
@Composable
fun CouiOpen17PercentSlider(
    value: Float,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    change: (Float) -> Unit,
) {
    val hapticTick = rememberCouiOpen17HapticTick()
    CouiOpen17SettingsSlider(
        value = value,
        enabled = enabled,
        modifier = modifier.fillMaxWidth(),
        steps = 99,
        onValueChange = { next ->
            if (enabled && abs(next - value) > .0001f) {
                hapticTick()
                change(next)
            }
        },
    )
}
