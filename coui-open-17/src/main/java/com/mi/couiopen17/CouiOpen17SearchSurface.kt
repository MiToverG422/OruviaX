// Reworked from the search capsule gesture in MiToverG422/ONextBox.
package com.mi.couiopen17

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Null denotes the function button. Both capsules own their touch light and animation. */
@Composable
internal fun SearchCapsule(
    modifier: Modifier,
    editorEmpty: Boolean?,
    searchSlot: SearchMaterialLink.Slot?,
    shadowProgress: State<Float>,
    material: CouiOpen17ToolbarMaterial,
    searchRadius: State<Float>?,
    editProgress: State<Float>? = null,
    content: @Composable () -> Unit,
) {
    val host = LocalView.current
    val density = LocalDensity.current.density
    val motion = remember(density) { SearchMotion(density) }
    val dark = LocalCouiOpen17Dark.current
    val effects = LocalCouiOpen17Effects.current
    val flat = LocalFlatControls.current
    val showSpot = effects.spotlight
    val redraw = remember { mutableIntStateOf(0) }
    val contact = remember { ChromeSpotlightHolder() }
    val light = if (flat) null else remember(host) {
        CouiOpen17SpotlightRenderer(host, CouiOpen17SpotlightRenderer.Style.SearchBar, dark) {
            redraw.intValue++
        }
    }
    SideEffect {
        light?.updateAppearance(darkTheme = dark)
        contact.bind(if (showSpot) light else null)
    }
    DisposableEffect(motion, light) {
        onDispose {
            motion.dispose()
            contact.bind(null)
        }
    }
    val empty by rememberUpdatedState(editorEmpty)
    val direction = LocalLayoutDirection.current
    // Input remains in resting coordinates. The material, text and feedback
    // share a single visual transform, even as the editor changes width.
    Box(
        modifier.pointerInput(motion, light, direction) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val start = down.position
                val actionWidth = if (empty == false) 44.dp.toPx() else 0f
                val inClear = if (direction == LayoutDirection.Rtl) start.x < actionWidth
                    else start.x >= size.width - actionWidth
                val velocity = VelocityTracker()
                velocity.addPosition(down.uptimeMillis, start)
                var last = start
                var decided = false
                var drag = false
                var following = false
                var normalUp = false
                motion.down(size)
                contact.down(motion.local(start, size))
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        last = change.position
                        velocity.addPosition(change.uptimeMillis, last)
                        if (event.changes.any { it.id != down.id && (it.pressed || it.previousPressed) }) {
                            event.changes.forEach { it.consume() }
                            break
                        }
                        if (!change.pressed) {
                            normalUp = true
                            if (drag) change.consume()
                            break
                        }
                        contact.move(motion.local(last, size))
                        val delta = last - start
                        if (!decided) {
                            val early = change.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis
                            // Reserve horizontal selection and long-press handles for
                            // BasicTextField. Never turn a clear tap into an edit.
                            val canDrag = !inClear && (empty == null || early &&
                                (empty == true || abs(delta.y) > abs(delta.x)))
                            // Keep the capsule's early visual response independent
                            // of the system threshold for cancelling a tap.
                            if (delta.getDistance() > viewConfiguration.touchSlop) {
                                decided = true
                                drag = canDrag
                            }
                            following = canDrag && (following || drag || abs(delta.x) > 5f || abs(delta.y) > 5f)
                        }
                        if (drag) change.consume()
                        if (following) motion.move(delta, size)
                    }
                } finally {
                    val speed = if (normalUp && following) velocity.calculateVelocity().let { Offset(it.x, it.y) }
                        else Offset.Zero
                    contact.release(motion.local(last, size))
                    motion.up(size, speed)
                }
            }
        },
        propagateMinConstraints = true,
    ) {
        Box(
            Modifier.graphicsLayer {
                scaleX = motion.scaleX
                scaleY = motion.scaleY
                translationX = motion.x
                translationY = motion.y
            },
            contentAlignment = Alignment.Center,
            propagateMinConstraints = true,
        ) {
            if (flat) {
                FlatToolSurface(Modifier.matchParentSize(), press = { 0f },
                    edit = editProgress?.let { { it.value } }, cancel = editorEmpty == null)
            } else ChromeGlassSurface(
                ChromeSurface.SearchCapsule, dark, Modifier.matchParentSize(),
                toolbar = material, searchSlot = searchSlot,
                shadowProgress = shadowProgress.value,
                searchRadiusPx = searchRadius?.value,
            )
            // The function button is a TextView. Its onDraw paints the
            // light over its label. The editor is a ViewGroup whose children
            // (caret, selection and icons) are drawn after the light.
            if (editorEmpty == null) content()
            if (light != null) Canvas(Modifier.matchParentSize().clip(CircleShape).onSizeChanged {
                light.onSizeChanged(it.width, it.height)
            }) {
                redraw.intValue
                if (showSpot) light.draw(drawContext.canvas.nativeCanvas)
            }
            if (editorEmpty != null) content()
        }
    }
}
