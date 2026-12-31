package com.mi.couiopen17

import android.animation.ArgbEvaluator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// Settings 17 StateEffectAnimator uses a 300 ms response with zero bounce.
// Each interaction has its own mask and its own clock.
internal val stateMaskSpring = spring<Float>(
    stiffness = springStiffness(.30f), dampingRatio = 1f, visibilityThreshold = .001f,
)

internal fun couiOpen17HoverColor(dark: Boolean) = Color(if (dark) 0x26FFFFFF else 0x14000000)
internal fun couiOpen17PressColor(dark: Boolean) = Color(if (dark) 0x33FFFFFF else 0x1F000000)
internal fun couiOpen17FocusColor(primary: Color, dark: Boolean) =
    primary.copy(alpha = couiOpen17PressColor(dark).alpha)

// Match the platform evaluator, including its interpolation of RGB from black.
private val maskColors by lazy { ArgbEvaluator() }

internal fun Color.maskAt(fraction: Float): Color {
    if (fraction <= 0f) return Color.Transparent
    if (fraction >= 1f) return this
    return Color(maskColors.evaluate(fraction, Color.Transparent.toArgb(), toArgb()) as Int)
}

/** Pair releases with their original gesture. A second pointer, hover or
 * keyboard focus must not cancel a press that's still being held. */
internal class ControlContacts {
    private val fingers = mutableSetOf<PressInteraction.Press>()
    private val pointers = mutableSetOf<HoverInteraction.Enter>()
    private val keys = mutableSetOf<FocusInteraction.Focus>()
    val pressed get() = fingers.isNotEmpty()
    val hovered get() = pointers.isNotEmpty()
    val focused get() = keys.isNotEmpty()

    fun update(event: Interaction) {
        when (event) {
            is PressInteraction.Press -> fingers.add(event)
            is PressInteraction.Release -> fingers.remove(event.press)
            is PressInteraction.Cancel -> fingers.remove(event.press)
            is HoverInteraction.Enter -> pointers.add(event)
            is HoverInteraction.Exit -> pointers.remove(event.enter)
            is FocusInteraction.Focus -> keys.add(event)
            is FocusInteraction.Unfocus -> keys.remove(event.focus)
        }
    }
}

@Composable
internal fun rememberCouiOpen17Indication(): IndicationNodeFactory {
    val night = LocalCouiOpen17Dark.current
    val accent = MaterialTheme.colorScheme.primary
    return remember(night, accent) { StateOverlay(night, accent) }
}

private data class StateOverlay(val night: Boolean, val accent: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        OverlayNode(interactionSource, this)
}

private class OverlayNode(
    private val events: InteractionSource,
    private val colors: StateOverlay,
) : Modifier.Node(), DrawModifierNode {
    private class Masks(scope: CoroutineScope) {
        val press = PreferencePress(scope)
        val hover = Animatable(0f)
        val focus = Animatable(0f)
    }

    private var masks: Masks? = null

    override fun onAttach() {
        val current = Masks(coroutineScope)
        masks = current
        coroutineScope.launch {
            val contacts = ControlContacts()
            events.interactions.collect { interaction ->
                val hovered = contacts.hovered
                val focused = contacts.focused
                contacts.update(interaction)
                current.press.pointerDown(contacts.pressed)
                if (hovered != contacts.hovered) launch {
                    current.hover.animateTo(if (contacts.hovered) 1f else 0f, stateMaskSpring)
                }
                if (focused != contacts.focused) launch {
                    current.focus.animateTo(if (contacts.focused) 1f else 0f, stateMaskSpring)
                }
            }
        }
    }

    override fun onDetach() {
        masks = null
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val state = masks ?: return
        if (state.hover.value > 0f) drawRect(couiOpen17HoverColor(colors.night).maskAt(state.hover.value))
        if (state.focus.value > 0f) drawRect(couiOpen17FocusColor(colors.accent, colors.night).maskAt(state.focus.value))
        if (state.press.progress > 0f) drawRect(couiOpen17PressColor(colors.night).maskAt(state.press.progress))
    }
}

@Composable
internal fun CouiOpen17PressSurface(
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    minHeight: Dp = 44.dp,
    dark: Boolean = LocalCouiOpen17Dark.current,
    drawPressTint: Boolean = true,
    content: @Composable (pressTint: () -> Color) -> Unit,
) {
    val events = remember { MutableInteractionSource() }
    val scope = rememberCoroutineScope()
    val pulse = remember(enabled, scope) { PreferencePress(scope) }
    // Collect raw interactions so a press/release within one frame still
    // reaches the same 70% minimum pulse as settings rows.
    LaunchedEffect(events, pulse) {
        if (enabled) {
            val contacts = ControlContacts()
            events.interactions.collect {
                contacts.update(it)
                pulse.pointerDown(contacts.pressed)
            }
        }
    }
    val tone = couiOpen17PressColor(dark)
    val surface = modifier.graphicsLayer {
        val down = segmentPressScale(size.width, size.height, density)
        val factor = lerp(1f, down, pulse.progress)
        scaleX = factor
        scaleY = factor
    }.squircleClip(1000.dp).clickable(
        interactionSource = events, indication = null, role = Role.Button, enabled = enabled, onClick = onClick,
    ).defaultMinSize(minHeight = minHeight)

    Box(surface, Alignment.Center, propagateMinConstraints = true) {
        // The material view composes this mask below the label and spotlight.
        content { if (drawPressTint) tone.maskAt(pulse.progress) else Color.Transparent }
    }
}
