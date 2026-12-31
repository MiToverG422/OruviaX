package com.mi.couiopen17

import android.os.SystemClock
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

/** Settings 17 uses its own header above a two-row COUIChipGroup. Terms are unique, newest first. */
@Composable
fun CouiOpen17SearchHistory(
    terms: List<String>,
    title: String,
    clearLabel: String,
    expandLabel: String,
    collapseLabel: String,
    removeLabel: (String) -> String,
    onSelect: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    onCollapse: () -> Unit = {},
) {
    if (terms.isEmpty()) return
    val dark = LocalCouiOpen17Dark.current
    val flat = LocalFlatControls.current
    val secondary = if (flat) CouiOpen17Theme.onSurfaceSecondary else if (dark) Color(0x8AFFFFFF) else Color(0x8A000000)
    var lastClick by remember { mutableLongStateOf(-500L) }
    Column(modifier.fillMaxWidth().testTag("featureSearchHistory").padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f).heightIn(min = 32.dp).testTag("featureHistoryTitle"), Alignment.CenterStart) {
                Text(title, color = secondary, style = TextStyle(
                    fontSize = 16.sp, fontWeight = FontWeight.Medium, lineHeight = 22.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ))
            }
            Icon(
                painterResource(R.drawable.coui_open_17_history_delete), clearLabel,
                tint = if (flat) CouiOpen17Theme.accentText else secondary,
                modifier = Modifier.size(18.dp).testTag("featureHistoryClear").clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = false, radius = 16.dp, color = secondary),
                    role = Role.Button, onClick = onClear,
                ),
            )
        }
        Spacer(Modifier.height(12.dp))
        HistoryChips(terms, expandLabel, collapseLabel, removeLabel, onRemove, onCollapse) { term ->
            val now = SystemClock.elapsedRealtime()
            if (now - lastClick >= 500L) {
                lastClick = now
                onSelect(term)
            }
        }
    }
}

private data class HistoryCell(
    val position: IntOffset, val width: Int,
    val term: String? = null, val index: Int = -1, val close: Boolean = false,
    val collapse: Boolean = false, val textWidth: Int = 0,
) {
    // The two arrows fade independently. A term keeps its motion even when its index changes.
    val id: Any get() = term ?: collapse
}

private fun Density.historyChipWidth(textWidth: Int, end: Int, available: Int): Int =
    (textWidth.coerceAtMost(200.dp.roundToPx()) + 12.dp.roundToPx() + end)
        .coerceIn(52.dp.roundToPx(), 300.dp.roundToPx()).coerceAtMost(available)

private val chipStyle = TextStyle(
    fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

@Composable
private fun HistoryChips(
    terms: List<String>, expandLabel: String, collapseLabel: String,
    removeLabel: (String) -> String, onRemove: (String) -> Unit, onCollapse: () -> Unit,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val closing = remember { mutableStateListOf<String>() }
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 40)
    val textWidths = remember(terms, measurer) {
        terms.map { measurer.measure(historyLabel(it), chipStyle, maxLines = 1, softWrap = false).size.width }
    }
    BoxWithConstraints(Modifier.widthIn(max = 328.dp).fillMaxWidth()) {
        val width = constraints.maxWidth
        val size = with(density) { 28.dp.roundToPx() }
        val cells = remember(terms, textWidths, density, width, expanded, closing.toList()) {
            with(density) {
                val widths = terms.mapIndexed { i, term ->
                    val end = if (term in closing) 28.dp else 12.dp
                    historyChipWidth(textWidths[i], end.roundToPx(), width)
                }
                val layout = historyLayout(widths, width, size, 8.dp.roundToPx(), expanded)
                val visible = buildList {
                    layout.positions.forEachIndexed { index, position ->
                        val term = terms[index]
                        add(HistoryCell(position, widths[index], term, index, term in closing, textWidth = textWidths[index]))
                    }
                    layout.toggle?.let { add(HistoryCell(it, size, collapse = expanded)) }
                }
                layout.height.toDp() to visible.associateBy { it.id }
            }
        }
        val (height, visible) = cells
        // Remove from the flow immediately. Retain just the old bounds during the outgoing fade.
        val retained = remember { mutableStateMapOf<Any, HistoryCell>() }
        SideEffect { retained.putAll(visible) }
        Box(Modifier.fillMaxWidth().animateContentSize(spring(1f, springStiffness(.35f))).height(height)) {
            for ((id, cell) in retained + visible) key(id) {
                val active = id in visible
                val term = cell.term
                HistoryChip(
                    cell, active, initial = retained.isEmpty(), available = width,
                    label = when {
                        term != null -> removeLabel(term)
                        cell.collapse -> collapseLabel
                        else -> expandLabel
                    },
                    onClick = {
                        if (term == null) {
                            expanded = !cell.collapse
                            if (cell.collapse) onCollapse()
                        } else onSelect(term)
                    },
                    onHold = if (term == null) null else ({
                        if (!closing.remove(term)) closing.add(term)
                    }),
                    onRemove = {
                        if (term != null) {
                            closing.remove(term)
                            onRemove(term)
                        }
                    },
                    onHidden = { retained.remove(id) },
                )
            }
        }
    }
}

@Composable
private fun HistoryChip(
    cell: HistoryCell, active: Boolean, initial: Boolean, available: Int, label: String,
    onClick: () -> Unit, onHold: (() -> Unit)?, onRemove: () -> Unit, onHidden: () -> Unit,
) {
    val density = LocalDensity.current
    val dark = LocalCouiOpen17Dark.current
    val flat = LocalFlatControls.current
    val fg = if (flat) CouiOpen17Theme.onSurface else if (dark) Color(0xE6FFFFFF) else Color(0xE6000000)
    val bg = when {
        flat || cell.term == null -> CouiOpen17Theme.card
        dark -> Color(0x1AFFFFFF)
        else -> Color(0x0A000000)
    }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val height = with(density) { 28.dp.toPx() }
    val wide = cell.width > height * 2
    val press = animateFloatAsState(
        if (pressed) couiOpen17PressedScale(cell.width.toFloat(), height, density.density) else 1f,
        if (pressed) spring(1f, springStiffness(if (wide) .30f else .25f), .001f)
        else spring(if (wide) .5f else .4f, springStiffness(.50f), .001f), label = "Chip press",
    )
    val position = animateIntOffsetAsState(cell.position, spring(1f, springStiffness(.30f)), label = "Chip position")
    val close = animateFloatAsState(if (cell.close) 1f else 0f, stateMaskSpring, label = "Chip close")
    // Use the same rounded inset for the chip and the label on every frame. Independent
    // springs can disagree by a pixel, enough for Text to ellipsize an otherwise exact fit.
    val end = with(density) { (12.dp + 16.dp * close.value).roundToPx() }
    val width = if (cell.term == null) cell.width else with(density) {
        historyChipWidth(cell.textWidth, end, available)
    }
    val opacity = remember { Animatable(if (initial) 1f else 0f) }
    LaunchedEffect(active) {
        opacity.animateTo(if (active) 1f else 0f, spring(1f, springStiffness(.20f), .001f))
        if (!active) onHidden()
    }
    val term = cell.term
    val semantics = when {
        !active -> Modifier.clearAndSetSemantics { }
        term == null -> Modifier.testTag(if (cell.collapse) "featureHistoryCollapse" else "featureHistoryExpand")
            .semantics { contentDescription = label }
        else -> Modifier.testTag("featureHistoryChip-${cell.index}").semantics { contentDescription = term }
    }
    Box(
        Modifier.offset { position.value }.size(with(density) { width.toDp() }, 28.dp)
            .graphicsLayer {
                alpha = opacity.value
                scaleX = press.value * if (active) .8f + .2f * alpha else 1f
                scaleY = scaleX
            }.clip(if (flat) RoundedCornerShape(10.dp) else CircleShape).background(bg).then(semantics)
            .combinedClickable(
                enabled = active, interactionSource = source, indication = rememberCouiOpen17Indication(),
                role = Role.Button, onLongClick = onHold, onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (term == null) {
            Canvas(Modifier.size(16.dp)) {
                val y = if (cell.collapse) -2.dp.toPx() else 2.dp.toPx()
                for (x in listOf(-4.dp.toPx(), 4.dp.toPx())) {
                    drawLine(fg, center + Offset(x, -y), center + Offset(0f, y), .93333.dp.toPx(), StrokeCap.Round)
                }
            }
        } else {
            Text(
                historyLabel(term), color = fg, style = chipStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 12.dp, end = with(density) { end.toDp() }),
            )
            if (cell.close || close.value > 0f) {
                Box(
                    Modifier.align(Alignment.CenterEnd).size(28.dp)
                        .testTag("featureHistoryRemove").semantics { contentDescription = label }
                        .clickable(
                            enabled = active && cell.close, role = Role.Button, onClick = onRemove,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(radius = 12.dp, bounded = false),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(12.dp).graphicsLayer {
                        alpha = close.value
                        scaleX = .3f + .7f * alpha
                        scaleY = scaleX
                    }) {
                        val arm = 4.3.dp.toPx()
                        for (x in listOf(arm, -arm)) {
                            drawLine(fg, center - Offset(x, arm), center + Offset(x, arm), 1.dp.toPx(), StrokeCap.Round)
                        }
                    }
                }
            }
        }
    }
}
