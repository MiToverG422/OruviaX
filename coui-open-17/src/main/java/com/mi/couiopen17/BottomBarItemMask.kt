package com.mi.couiopen17

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** COUIBottomFloatingToolbarItemView itemStyle=1 strips state_pressed unconditionally.
 * COUIMaskRippleDrawable still draws hover, then focus, below the icon and text. Touch
 * is rendered by the parent light and deformation, not by a second child ripple.
 */
@Composable
internal fun Modifier.floatingItemMask(
    enabled: Boolean,
    showMask: Boolean,
    itemKey: String,
    dark: Boolean,
    focusColor: Color,
    onSelect: () -> Unit,
): Modifier {
    if (!enabled) return this
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    // Both StateEffectAnimator instances use response .3, bounce 0.
    val hover by animateFloatAsState(if (hovered) 1f else 0f, stateMaskSpring, label = "floatingItemHover")
    val focus by animateFloatAsState(if (focused) 1f else 0f, stateMaskSpring, label = "floatingItemFocus")
    var pressedKey by remember(itemKey) { mutableStateOf<Key?>(null) }
    val input = hoverable(source)
        .onFocusChanged { if (!it.isFocused) pressedKey = null }
        .onKeyEvent { event ->
            when (event.key) {
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Spacebar -> {
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                        pressedKey = event.key
                    } else if (event.type == KeyEventType.KeyUp && pressedKey == event.key) {
                        pressedKey = null
                        if (!event.nativeKeyEvent.isCanceled) onSelect()
                    }
                    true
                }
                else -> false
            }
        }
        .focusable(interactionSource = source)
    // Icon-only items disable the drawable but must still accept keyboard input.
    if (!showMask) return input
    return input.drawBehind {
        if (size.isEmpty() || (hover == 0f && focus == 0f)) return@drawBehind
        val outset = 8.dp.roundToPx().toFloat()
        val origin = Offset(-outset, 0f)
        val bounds = Size(size.width + outset * 2f, size.height)
        val radius = CornerRadius(size.height / 2f)
        if (hover > 0f) drawRoundRect(couiOpen17HoverColor(dark).maskAt(hover), origin, bounds, radius)
        if (focus > 0f) drawRoundRect(focusColor.maskAt(focus), origin, bounds, radius)
    }
}

internal fun FloatingBarMetrics.touchItem(
    position: Offset,
    top: Int,
    bottom: Int,
    count: Int,
    direction: LayoutDirection,
): Int? {
    if (position.y < top || position.y >= bottom) return null
    val x = if (direction == LayoutDirection.Ltr) position.x else width - position.x
    return itemAt(x, count)
}
