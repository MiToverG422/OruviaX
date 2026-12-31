package com.mi.couiopen17

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = CouiOpen17Theme.textStyles.main,
    fontSize: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign = TextAlign.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    val ink = when {
        color.isSpecified -> color
        style.color.isSpecified || style.brush != null -> Color.Unspecified
        else -> CouiOpen17Theme.colorScheme.onBackground
    }
    val resolved = style.merge(
        fontWeight = fontWeight, lineHeight = lineHeight, fontSize = fontSize, color = ink, textAlign = textAlign,
    )
    BasicText(text, modifier, style = resolved, onTextLayout = onTextLayout, overflow = overflow, maxLines = maxLines)
}

@Composable
internal fun Icon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = CouiOpen17Theme.colorScheme.onBackground,
) = androidx.compose.material3.Icon(imageVector, contentDescription, modifier, tint)

@Composable
internal fun HorizontalDivider(
    modifier: Modifier = Modifier,
    thickness: Dp = .33.dp,
    color: Color = CouiOpen17Theme.colorScheme.dividerLine,
) = androidx.compose.material3.HorizontalDivider(modifier, thickness, color)

@Composable
fun CouiOpen17GroupTitle(text: String) {
    val category = LocalPreferenceTextStyles.current?.category
        ?: CouiOpen17Typography.subtitle.copy(fontSize = 12.sp)
    Box(
        Modifier.padding(horizontal = 32.dp, vertical = 8.dp).heightIn(min = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text, style = category, fontWeight = FontWeight.Medium, color = CouiOpen17Theme.colorScheme.onBackgroundVariant)
    }
}

@Composable
internal fun Modifier.couiCardSurface(color: Color, cornerRadius: Dp, preferenceGroup: Boolean): Modifier {
    val outline = CouiOpen17Theme.cardShape(cornerRadius, preferenceGroup)
    return clip(outline).background(color)
}

@Composable
internal fun Card(
    modifier: Modifier,
    cornerRadius: Dp,
    preferenceGroup: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    val surface = modifier.couiCardSurface(CouiOpen17Theme.card, cornerRadius, preferenceGroup)
    Column(surface.semantics { isTraversalGroup = true }, content = content)
}

@Composable
private fun Modifier.settingInput(
    enabled: Boolean,
    onClick: (() -> Unit)?,
    source: MutableInteractionSource,
    role: Role?,
    held: Boolean,
    anchor: DropdownAnchor?,
): Modifier {
    if (!enabled) return semantics { disabled() }
    if (onClick == null) return preferenceContact(true)
    return preferenceFeedback(source, held, anchor).clickable(source, indication = null, role = role, onClick = onClick)
}

@Composable
internal fun BasicComponent(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    startAction: CouiOpen17Slot? = null,
    endActions: @Composable RowScope.() -> Unit,
    bottomAction: CouiOpen17Slot? = null,
    insideMargin: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    onClick: (() -> Unit)? = null,
    role: Role? = null,
    holdDownState: Boolean = false,
    assignment: Boolean = false,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    dropdown: DropdownAnchor? = null,
) {
    val tokens = CouiOpen17Theme.colorScheme
    val metrics = LocalPreferenceTextStyles.current
    val options = LocalCouiOpen17Options.current
    val iconLines = if (startAction != null) remember { PreferenceIconLines() } else null
    val arrow = when {
        !assignment -> null
        role == Role.DropdownList -> 14.dp
        else -> 12.dp
    }
    val policy = remember(arrow, iconLines) { SettingPolicy(arrow, iconLines) }
    val row = modifier.fillMaxWidth()
        .settingInput(enabled, onClick, interactionSource, role, holdDownState, dropdown)
        .preferenceEdges().heightIn(min = 48.dp).padding(insideMargin)

    Column(row, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
        Layout(measurePolicy = policy, content = {
            if (startAction != null) Column(Modifier.layoutId(Part.Leading)) { startAction() }
            Text(
                title, Modifier.layoutId(Part.Title),
                color = if (enabled) tokens.onBackground else tokens.disabledOnSecondaryVariant,
                style = metrics?.title ?: CouiOpen17Theme.textStyles.headline1, fontWeight = FontWeight.Medium,
                onTextLayout = iconLines?.titleMeasured,
            )
            if (summary != null) {
                val ink = when {
                    !enabled -> tokens.disabledOnSecondaryVariant
                    options.monet -> tokens.onSurfaceVariantSummary
                    else -> tokens.onSurfaceSecondary
                }
                Text(
                    summary, Modifier.layoutId(Part.Summary), color = ink,
                    style = metrics?.summary ?: CouiOpen17Theme.textStyles.body2,
                    onTextLayout = iconLines?.summaryMeasured,
                )
            }
            Row(Modifier.layoutId(Part.Actions), verticalAlignment = Alignment.CenterVertically, content = endActions)
        })
        if (bottomAction != null) Column { bottomAction() }
    }
}

@Composable
internal fun RowScope.PreferenceAssignment(text: String, enabled: Boolean = true) {
    val style = LocalPreferenceTextStyles.current?.summary ?: CouiOpen17Typography.preferenceBody
    val scheme = CouiOpen17Theme.colorScheme
    val ink = if (enabled) scheme.onSurfaceSecondary else scheme.disabledOnSecondaryVariant
    Text(
        text, Modifier.weight(1f, fill = false).padding(end = 4.dp), ink, style,
        maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End,
    )
}

private enum class Part { Leading, Title, Summary, Actions }

/** C17 PreferenceContent uses two independently measured labels. A long
 * summary may wrap without changing the title's outside font padding. */
private class SettingPolicy(
    val arrow: Dp?,
    val iconLines: PreferenceIconLines?,
) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        fun part(slot: Part) = measurables.firstOrNull { it.layoutId == slot }
        val title = requireNotNull(part(Part.Title))
        val summary = part(Part.Summary)
        val actions = requireNotNull(part(Part.Actions))
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val gap = 16.dp.roundToPx()
        val icon = part(Part.Leading)?.measure(loose)
        fun occupied(width: Int) = if (width > 0) width + gap else 0
        val indent = occupied(icon?.width ?: 0)
        val free = (loose.maxWidth - indent).coerceAtLeast(0)
        val budget = (free - gap).coerceAtLeast(0)
        val actionLimit = when {
            !loose.hasBoundedWidth -> Constraints.Infinity
            arrow == null -> minOf(actions.maxIntrinsicWidth(loose.maxHeight), budget)
            else -> {
                fun natural(node: Measurable?) = node?.maxIntrinsicWidth(loose.maxHeight) ?: 0
                assignmentWidthPx(
                    budget, maxOf(natural(title), natural(summary)), natural(actions),
                    80.dp.roundToPx(), arrow.roundToPx() + 4.dp.roundToPx(),
                )
            }
        }
        val end = actions.measure(loose.copy(maxWidth = actionLimit))
        val tail = occupied(end.width)
        val textBounds = if (loose.hasBoundedWidth) loose.copy(maxWidth = (free - tail).coerceAtLeast(0)) else loose
        val heading = title.measure(textBounds)
        val note = summary?.measure(textBounds)
        val textHeight = heading.height + (note?.height ?: 0)
        val textWidth = maxOf(heading.width, note?.width ?: 0)
        val placement = if (icon == null || icon.height == 0) null else iconLines?.placement(this, icon.height, note != null)
        val leadingHeight = placement?.minHeight ?: icon?.height ?: 0
        val height = constraints.constrainHeight(maxOf(textHeight, end.height, leadingHeight))
        val width = if (loose.hasBoundedWidth) loose.maxWidth else maxOf(constraints.minWidth, indent + textWidth + tail)
        return layout(width, height) {
            val top = (height - textHeight) / 2
            heading.placeRelative(indent, top)
            note?.placeRelative(indent, top + heading.height)
            icon?.placeRelative(0, placement?.top ?: (height - icon.height) / 2)
            end.placeRelative(width - end.width, (height - end.height) / 2)
        }
    }
}
