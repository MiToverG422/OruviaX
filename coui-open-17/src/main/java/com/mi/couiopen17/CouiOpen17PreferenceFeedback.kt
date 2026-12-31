package com.mi.couiopen17

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

// COUIRecyclerDividerManager uses a separate spring, response .15, bounce 0.
private val dividerSpring = spring<Float>(dampingRatio = 1f, stiffness = 1754.596f, visibilityThreshold = .001f)

/** One spring per row. A brief tap reverses on crossing 70%, a second down
 * revokes that pending exit. The animation is independent of the current palette. */
internal class PreferencePress(private val scope: CoroutineScope) {
    private val animation = AnimationState(0f)
    val progress get() = animation.value
    private var pointer = false
    private var control = false
    private var active = false
    private var job: Job? = null

    fun pointerDown(value: Boolean) {
        pointer = value
        update()
    }

    fun controlDown(value: Boolean) {
        control = value
        update()
    }

    private fun update() {
        val next = pointer || control
        if (next == active) return
        active = next
        if (!next && progress < .7f && job?.isActive == true) return
        job?.cancel()
        job = scope.launch {
            if (next) {
                animation.animateTo(1f, stateMaskSpring) {
                    if (!active && value >= .7f) cancelAnimation()
                }
            }
            if (!active) animation.animateTo(0f, stateMaskSpring)
        }
    }
}

internal val LocalPreferenceContact = compositionLocalOf<MutableState<Boolean>?> { null }

/** COUIMenuPreference locks the anchor's hover mask from DOWN through dismissal.
 * The popup owns window focus while expanded. Its host row must keep the same mask. */
internal enum class DropdownAnchor {
    Disabled, Collapsed, Expanded;

    fun showHover(windowFocused: Boolean, pointerDown: Boolean, hovered: Boolean, keyPressed: Boolean) =
        when (this) {
            Disabled -> false
            Collapsed -> windowFocused && (pointerDown || hovered || keyPressed)
            Expanded -> true
        }
}

internal fun Density.preferenceDividerThicknessPx() = .33.dp.roundToPx().coerceAtLeast(1)

@Composable
internal fun Modifier.preferenceDivider(above: State<Boolean>, below: State<Boolean>, color: Color): Modifier {
    val visibility by animateFloatAsState(
        targetValue = if (above.value || below.value) 0f else 1f,
        animationSpec = dividerSpring, label = "couiPreferenceDivider",
    )
    return drawWithContent {
        drawContent()
        if (visibility <= 0f) return@drawWithContent
        val inset = 16.dp.roundToPx().toFloat()
        val stroke = preferenceDividerThicknessPx().toFloat()
        drawRect(color, Offset(inset, 0f), Size((size.width - 2 * inset).coerceAtLeast(0f), stroke),
            alpha = visibility)
    }
}

/** Observe DOWN before clickable delays it in scrollable content. Do not claim
 * the gesture: the switch, slider, row and scroll host retain their own input. */
@Composable
internal fun Modifier.preferenceContact(enabled: Boolean, onContact: ((Boolean) -> Unit)? = null): Modifier {
    val contact = LocalPreferenceContact.current
    if (!enabled || (contact == null && onContact == null)) return this
    // Losing the window cancels the visual hold even when Android routes UP elsewhere.
    if (!LocalWindowInfo.current.isWindowFocused) return this
    return pointerInput(contact, onContact) {
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            val slop = viewConfiguration.touchSlop
            var origin = down
            try {
                contact?.value = true
                onContact?.invoke(true)
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    // COUIRecyclerDividerManager ignores POINTER_DOWN/POINTER_UP.
                    // Track contact separately from clickable's horizontal bounds
                    // and the controls' own multi-pointer cancellation rules.
                    val change = event.changes.firstOrNull { it.id == origin.id && it.pressed }
                        ?: event.changes.firstOrNull { it.pressed }?.also { origin = it }
                        ?: break
                    if (change.isConsumed) break
                    val p = change.position
                    if (abs(p.y.roundToInt() - origin.position.y.roundToInt()) > slop) {
                        contact?.value = false
                        // At Final the parent scrollable may have taken the gesture.
                        // A horizontal switch drag still belongs to the child's track.
                        val after = awaitPointerEvent(PointerEventPass.Final).changes
                            .firstOrNull { it.id == change.id } ?: break
                        if (after.isConsumed && abs(p.y - origin.position.y) > abs(p.x - origin.position.x)) break
                    }
                    if (p.y < -slop || p.y >= size.height + slop) break
                }
            } finally {
                contact?.value = false
                onContact?.invoke(false)
            }
        }
    }
}

@Composable
internal fun Modifier.preferenceFeedback(
    source: InteractionSource,
    controlHeld: Boolean,
    dropdown: DropdownAnchor? = null,
): Modifier {
    val scheme = CouiOpen17Theme.colorScheme
    val dark = LocalCouiOpen17Dark.current
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val hovered by source.collectIsHoveredAsState()
    val hasWindowFocus = LocalWindowInfo.current.isWindowFocused
    val press: PreferencePress?
    val showHover: Boolean
    val contact: Modifier
    if (dropdown != null) {
        // ListSelectedItemLayout skips the ordinary press spring entirely for menu rows.
        press = null
        val pointer = remember(source) { mutableStateOf(false) }
        showHover = dropdown.showHover(hasWindowFocus, pointer.value, hovered, focused && pressed)
        contact = preferenceContact(dropdown != DropdownAnchor.Disabled) { pointer.value = it }
    } else {
        val scope = rememberCoroutineScope()
        press = remember(source) { PreferencePress(scope) }
        // Keyboard activation and child-owned switch drags have no row click gesture.
        SideEffect { press.controlDown(hasWindowFocus && (controlHeld || (focused && pressed))) }
        showHover = hovered
        contact = preferenceContact(true, press::pointerDown)
    }
    val hover by animateFloatAsState(if (showHover) 1f else 0f, stateMaskSpring, label = "couiRowHover")
    val showFocus = focused && dropdown != DropdownAnchor.Disabled
    val focus by animateFloatAsState(if (showFocus) 1f else 0f, stateMaskSpring, label = "couiRowFocus")
    // The parent card already clips the group. Paint under children, in source-over order.
    return contact.drawBehind {
        if (hover > 0f) drawRect(couiOpen17HoverColor(dark).maskAt(hover))
        if (focus > 0f) drawRect(couiOpen17FocusColor(scheme.primary, dark).maskAt(focus))
        if (press != null && press.progress > 0f) drawRect(couiOpen17PressColor(dark).maskAt(press.progress))
    }
}
