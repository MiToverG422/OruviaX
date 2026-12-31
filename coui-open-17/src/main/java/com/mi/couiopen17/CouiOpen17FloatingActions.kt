package com.mi.couiopen17

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A contextual bar above a workspace. Keep its sampling layer separate from
 * the host navigation bar, which can already contain the entire workspace. */
@Composable
fun CouiOpen17FloatingActions(
    visible: Boolean,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
    val state = remember { MutableTransitionState(false) }
    state.targetState = visible
    val mounted = visible || state.currentState || !state.isIdle
    val flat = LocalFlatControls.current
    OverlayLayers(
        enabled = mounted && !flat,
        captureNative = mounted && !state.isIdle && LocalCouiOpen17Effects.current.caustic,
        content = { source -> Box(Modifier.fillMaxSize().then(source), content = content) },
    ) {
        AnimatedVisibility(
            visibleState = state, enter = EnterTransition.None, exit = ExitTransition.None,
            modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp)
                .padding(bottom = bottomInset + 12.dp),
        ) {
            val shown = transition.animateFloat({
                if (targetState == EnterExitState.Visible) spring(.86f, 400f) else tween(160)
            }, label = "Floating actions lift") { if (it == EnterExitState.Visible) 1f else 0f }
            val opacity = transition.animateFloat({
                tween(if (targetState == EnterExitState.Visible) 180 else 140)
            }, label = "Floating actions opacity") { if (it == EnterExitState.Visible) 1f else 0f }
            val dark = LocalCouiOpen17Dark.current
            val contact = remember { ChromeSpotlightHolder() }
            DisposableEffect(contact) { onDispose { contact.bind(null) } }
            Box(Modifier.graphicsLayer {
                // Keep window glass on the enclosing surface during fades.
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = opacity.value
                transformOrigin = TransformOrigin(.5f, 1f)
                translationY = size.height * .65f * (1f - shown.value)
                scaleX = .9f + .1f * shown.value
                scaleY = scaleX
            }.then(modifier).actionLight(contact, visible && !flat)) {
                if (flat) {
                    Spacer(Modifier.matchParentSize().background(CouiOpen17Theme.card, CircleShape)
                        .border(1.dp, CouiOpen17Theme.onSurface.copy(alpha = .14f), CircleShape))
                } else CompositionLocalProvider(LocalCouiOpen17ChromeShadowProgress provides { opacity.value }) {
                    FloatingBarMaterial(dark, contact, Modifier.matchParentSize(), Modifier.matchParentSize())
                }
                Row(Modifier.padding(5.dp).horizontalScroll(rememberScrollState(), enabled = visible),
                    verticalAlignment = Alignment.CenterVertically, content = actions)
            }
        }
    }
}

// Observe only. The child buttons, the scrolling row and the page must retain
// their normal gesture arbitration, including scroll cancellation of a click.
private fun Modifier.actionLight(contact: ChromeSpotlightHolder, enabled: Boolean) =
    pointerInput(contact, enabled) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var point = down.position
            contact.down(point)
            try {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                    if (change.id != down.id) break
                    point = change.position
                    if (!change.pressed || change.isConsumed) break
                    contact.move(point)
                }
            } finally {
                contact.release(point)
            }
        }
    }

@Composable
fun CouiOpen17FloatingAction(
    text: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = CouiOpen17Theme.colorScheme
    val feedback = rememberHapticClick()
    CouiOpen17PressSurface(
        onClick = { feedback(); onClick() }, enabled = enabled, modifier = modifier, minHeight = 44.dp,
    ) { tint ->
        BasicText(text, Modifier.drawBehind {
            // Keep the framed action concentric with the outer capsule.
            val radius = CornerRadius(size.minDimension / 2f)
            if (primary) drawRoundRect(colors.primary, cornerRadius = radius)
            val overlay = tint()
            if (overlay.alpha > 0f) drawRoundRect(overlay, cornerRadius = radius)
        }.padding(horizontal = 15.dp, vertical = 10.dp).wrapContentHeight(),
            style = CouiOpen17Typography.body2.copy(fontWeight = FontWeight.Medium,
                color = if (primary) colors.onPrimary else colors.onSurface),
            maxLines = 1, softWrap = false)
    }
}
