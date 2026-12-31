package com.mi.oruviax.ui.coui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mi.couiopen17.CouiOpen17Item
import com.mi.couiopen17.CouiOpen17Effects
import com.mi.couiopen17.LocalCouiOpen17Effects
import com.mi.couiopen17.LocalFlatControls
import com.mi.couiopen17.CouiOpen17Surfaces
import com.mi.couiopen17.CouiOpen17Theme
import com.mi.couiopen17.rememberCouiOpen17HapticToggle
import com.mi.oruviax.ui.Accent
import com.mi.oruviax.ui.NavigationItem
import com.mi.oruviax.ui.Slot
import com.mi.oruviax.ui.UiKit
import com.mi.oruviax.ui.UiStyle
import kotlin.math.abs

internal val OruviaSignal = Color(0xffff4938)
private val OruviaLight = CouiOpen17Surfaces(
    surface = Color(0xfff6f5f0), card = Color(0xfffffefa), onSurface = Color(0xff202022),
)
private val OruviaDark = CouiOpen17Surfaces(
    surface = Color(0xff202022), card = Color(0xff303032), onSurface = Color(0xfff7f5ed),
)

internal fun oruviaSurfaces(dark: Boolean) = if (dark) OruviaDark else OruviaLight

private val flatEffects = CouiOpen17Effects(
    backgroundBlur = false, outline = false, animationBlur = false, caustic = false, spotlight = false,
)

/** Reuse the layout and input contracts without subscribing to COUI's window materials. */
internal object OruviaKit : UiKit by CouiOpen17Kit {
    @Composable
    override fun Theme(dark: Boolean, accent: Accent, content: Slot) {
        CompositionLocalProvider(
            LocalFlatControls provides true,
            LocalCouiOpen17Effects provides flatEffects,
            LocalVisualEffectSettings provides null,
        ) {
            CouiOpen17Kit.AppTheme(dark, OruviaSignal, oruviaSurfaces(dark)) {
                OruviaSliders(content)
            }
        }
    }

    @Composable
    override fun TabBar(items: List<NavigationItem>, current: Int, select: (Int) -> Unit) =
        OruviaBottomBar(items, current, select)

    @Composable
    override fun StyleBar(current: UiStyle, select: (UiStyle) -> Unit) =
        super<UiKit>.StyleBar(current, select)

    @Composable
    override fun Dropdown(title: String, items: List<String>, selected: Int, enabled: Boolean,
                          showSwatch: Boolean, summary: String?, disabledItems: Set<Int>, select: (Int) -> Unit) =
        OruviaDropdown(title, items, selected, enabled, summary, disabledItems, select)

    @Composable
    override fun ActionMenu(show: Boolean, dismiss: () -> Unit, labels: List<String>, select: (Int) -> Unit) =
        OruviaActionMenu(show, dismiss, labels, select)

    @Composable
    override fun SwitchItem(
        title: String, checked: Boolean, summary: String?, enabled: Boolean, change: (Boolean) -> Unit,
    ) = OruviaSwitch(checked, enabled, change, title, summary)

    @Composable
    override fun Toggle(checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) =
        OruviaSwitch(checked, enabled, change)
}

@Composable
private fun OruviaSwitch(
    checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit,
    title: String? = null, summary: String? = null,
) {
    val source = remember { MutableInteractionSource() }
    val toggle = rememberCouiOpen17HapticToggle(change)
    val commit: (Boolean) -> Unit = { next ->
        if (enabled && next != checked) toggle(next)
    }
    // One toggle owns touch, keyboard and accessibility activation for the whole row.
    val input = Modifier.toggleable(
        value = checked, enabled = enabled, interactionSource = source, indication = null,
        role = Role.Switch, onValueChange = commit,
    )
    if (title != null) {
        CouiOpen17Item(title, input, summary, enabled = enabled,
            trailing = { DotSwitch(checked, enabled, source, commit) })
    } else {
        Box(input.size(52.dp, 48.dp), contentAlignment = Alignment.Center) {
            DotSwitch(checked, enabled, source, commit)
        }
    }
}

@Composable
private fun DotSwitch(
    checked: Boolean, enabled: Boolean, source: MutableInteractionSource, commit: (Boolean) -> Unit,
) {
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val dark = CouiOpen17Theme.isDark
    val track = CouiOpen17Theme.primary
    val inactiveTrack = if (dark) OruviaDark.surface else Color(0xffe6e4de)
    val inactiveInk = CouiOpen17Theme.onSurface
    // Warm white remains clear on signal red. Brighter tints need the dark glyph.
    val activeInk = if (track.luminance() > .27f) OruviaLight.onSurface else OruviaDark.onSurface
    val release by rememberUpdatedState(commit)
    var drag by remember(checked, enabled, rtl) { mutableStateOf<Float?>(null) }
    val stop = if (checked) 1f else 0f
    val progress by animateFloatAsState(drag ?: stop,
        animationSpec = if (drag != null) snap() else spring(.72f, 520f, .002f), label = "switchTravel")
    val pressure by animateFloatAsState(if (pressed || drag != null) 1f else 0f,
        spring(.8f, 900f), label = "switchPress")

    val slide = if (!enabled) Modifier else Modifier.pointerInput(checked, rtl) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val travel = (size.width - size.height).coerceAtLeast(1) * if (rtl) -1f else 1f
            try {
                while (true) {
                    val event = awaitPointerEvent().changes.singleOrNull() ?: break
                    if (event.id != down.id || event.isConsumed) break
                    val delta = event.position - down.position
                    if (drag == null) {
                        if (!event.pressed) break
                        if (delta.getDistance() <= viewConfiguration.touchSlop) continue
                        if (abs(delta.y) > abs(delta.x)) break
                    }
                    // Only a horizontal drag takes ownership from the row and its scroll parent.
                    event.consume()
                    val position = (stop + delta.x / travel).coerceIn(0f, 1f)
                    drag = position
                    if (!event.pressed) {
                        release(position >= .5f)
                        break
                    }
                }
            } finally {
                drag = null
            }
        }
    }
    Canvas(Modifier.size(52.dp, 28.dp).then(slide).alpha(if (enabled) 1f else .36f)) {
        val p = progress.coerceIn(0f, 1f)
        val end = size.height / 2f
        val radius = CornerRadius(end)
        drawRoundRect(lerp(inactiveTrack, track, p), cornerRadius = radius)
        drawRoundRect(inactiveInk, cornerRadius = radius, alpha = if (focused) 1f else .24f * (1f - p),
            style = Stroke(if (focused) 2.dp.toPx() else 1.dp.toPx()))
        scale(if (rtl) -1f else 1f, 1f) {
            // A 5 × 5 LED ring and a single column stay fixed. The thumb uncovers each mark.
            val pitch = 3.dp.toPx()
            for (y in -2..2) {
                val row = center.y + y * pitch
                val lag = abs(y) * .07f
                val on = ((p - .32f - lag) * 2f).coerceIn(0f, 1f)
                val off = ((.68f - p - lag) * 2f).coerceIn(0f, 1f)
                drawCircle(activeInk, 1.15.dp.toPx(), Offset(end, row), alpha = on)
                for (x in -2..2) if (x * x + y * y in 4..5) {
                    drawCircle(inactiveInk, 1.dp.toPx(), Offset(size.width - end + x * pitch, row), alpha = .72f * off)
                }
            }
            val thumbX = end + (size.width - size.height) * progress.coerceIn(-.04f, 1.04f)
            val halfHeight = 10.dp.toPx()
            val stretch = 1.4.dp.toPx() * (pressure + 4f * p * (1f - p))
            val halfWidth = halfHeight + stretch
            drawRoundRect(lerp(inactiveInk, activeInk, p), topLeft = Offset(thumbX - halfWidth, center.y - halfHeight),
                size = Size(halfWidth * 2, halfHeight * 2), cornerRadius = CornerRadius(halfHeight))
        }
    }
}
