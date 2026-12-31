// Adapted from MiToverG422/ONextBox (ee2d691), ui/common/ColorOsTopBarButton.kt
package com.mi.couiopen17

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** ColorOS 17 toolbar button: one 40dp circle shared by material, state and motion. */
@Composable
fun CouiOpen17TopBarButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    feedbackProgress: () -> Float = { 1f },
    background: (@Composable BoxScope.() -> Unit)? = null,
    contentAlignment: Alignment = Alignment.Center,
    material: CouiOpen17ToolbarMaterial = CouiOpen17ToolbarMaterial.Default,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val density = LocalDensity.current.density
    val motion = remember(density) { CouiOpen17TopBarMotion(density) }
    val darkTheme = LocalCouiOpen17Dark.current
    val effects = LocalCouiOpen17Effects.current
    val flat = LocalFlatControls.current
    val showSpot = effects.spotlight
    val maskColor = if (darkTheme) {
        androidx.compose.ui.graphics.Color(0x33FFFFFF)
    } else {
        androidx.compose.ui.graphics.Color(0x1F000000)
    }
    val host = LocalView.current
    val redraw = remember { mutableIntStateOf(0) }
    val spotlight = if (flat) null else remember(host) {
        CouiOpen17SpotlightRenderer(host, CouiOpen17SpotlightRenderer.Style.TopBarButton, darkTheme) {
            redraw.intValue++
        }
    }
    val contact = remember { ChromeSpotlightHolder() }
    SideEffect {
        spotlight?.updateAppearance(darkTheme = darkTheme)
        contact.bind(if (showSpot && enabled) spotlight else null)
    }
    DisposableEffect(motion, spotlight) {
        onDispose {
            motion.dispose()
            contact.bind(null)
        }
    }

    // Input stays in a fixed hit box; only the visual subtree follows the finger.
    Box(
        modifier = modifier
            .size(40.dp)
            .then(if (enabled) Modifier
            .pointerInput(motion, spotlight) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var lastPosition = down.position
                    var dragged = false
                    var releasedNormally = false
                    motion.begin(size)
                    contact.down(motion.localPosition(lastPosition, size))
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            lastPosition = change.position
                            tracker.addPosition(change.uptimeMillis, lastPosition)
                            val singlePointer = event.changes.none {
                                it.id != down.id && (it.pressed || it.previousPressed)
                            }
                            if (!singlePointer) {
                                event.changes.forEach { it.consume() }
                                break
                            }
                            if (!change.pressed) {
                                releasedNormally = true
                                if (dragged) change.consume()
                                break
                            }
                            val delta = lastPosition - down.position
                            if (delta.getDistance() > viewConfiguration.touchSlop) dragged = true
                            if (dragged) change.consume()
                            motion.move(delta, size)
                            contact.move(motion.localPosition(lastPosition, size))
                            if (!dragged) {
                                val finalChange = awaitPointerEvent(PointerEventPass.Final).changes
                                    .firstOrNull { it.id == down.id }
                                if (finalChange == null || finalChange.isConsumed) break
                            }
                        }
                    } finally {
                        val velocity = if (releasedNormally) tracker.calculateVelocity() else null
                        motion.release(size, velocity?.let { Offset(it.x, it.y) } ?: Offset.Zero)
                        contact.release(motion.localPosition(lastPosition, size))
                    }
                }
            }
            .then(if (onLongClick == null) {
                Modifier.clickable(interactionSource, indication = null, role = Role.Button, onClick = onClick)
            } else {
                Modifier.combinedClickable(
                    interactionSource = interactionSource, indication = null, role = Role.Button,
                    onClick = onClick, onLongClick = onLongClick, onLongClickLabel = onLongClickLabel,
                )
            }) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.fillMaxSize().graphicsLayer {
                val feedback = feedbackProgress().coerceIn(0f, 1f)
                scaleX = 1f + (motion.scaleX - 1f) * feedback
                scaleY = 1f + (motion.scaleY - 1f) * feedback
                translationX = motion.translationX * feedback
                translationY = motion.translationY * feedback
                clip = false
            },
            contentAlignment = contentAlignment,
        ) {
            when {
                // A side-collapsing bar borrows the button's gesture handler only.
                background != null -> background()
                flat -> FlatToolSurface(Modifier.fillMaxSize(), press = { motion.maskProgress * feedbackProgress() })
                else -> ChromeGlassSurface(ChromeSurface.ToolbarButton, darkTheme, Modifier.fillMaxSize(), material)
            }
            if (!flat) Canvas(modifier = Modifier.fillMaxSize()) {
                if (motion.maskProgress > 0.001f) {
                    drawCircle(
                        color = maskColor.copy(alpha = maskColor.alpha * motion.maskProgress * feedbackProgress().coerceIn(0f, 1f)),
                        radius = size.minDimension / 2f,
                    )
                }
            }
            content()
            // Draw-only overlay preserves the spotlight without adding an Android touch target.
            if (spotlight != null) Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = feedbackProgress().coerceIn(0f, 1f) }
                .clip(CircleShape).onSizeChanged {
                spotlight.onSizeChanged(it.width, it.height)
            }) {
                redraw.intValue
                if (showSpot) spotlight.draw(drawContext.canvas.nativeCanvas)
            }
        }
    }
}

/** Keep the same contact while the light is disabled or replaced during a gesture. */
internal class ChromeSpotlightHolder {
    private var light: CouiOpen17SpotlightRenderer? = null
    private var held: Offset? = null

    fun bind(next: CouiOpen17SpotlightRenderer?) {
        if (next === light) return
        light?.cancel()
        light = next
        // The material can be disabled and re-enabled without lifting the finger.
        held?.let { next?.onDown(it.x, it.y) }
    }

    fun down(position: Offset) {
        held = position
        light?.onDown(position.x, position.y)
    }

    fun move(position: Offset) {
        held = position
        light?.onMove(position.x, position.y)
    }

    fun release(position: Offset) {
        // Both UP and CANCEL use extinguish() on COUISpotLightEffectDrawable.
        held = null
        light?.onUp(position.x, position.y)
    }
}
