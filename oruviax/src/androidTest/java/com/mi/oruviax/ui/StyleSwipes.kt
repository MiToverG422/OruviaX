package com.mi.oruviax.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp

// When the gallery bar is hidden, keep a direct way to change its preview style.
@Composable
internal fun Modifier.styleSwipes(enabled: Boolean, current: UiStyle, select: (UiStyle) -> Unit): Modifier {
    if (!enabled) return this
    val onSelect by rememberUpdatedState(select)
    return pointerInput(current) {
        val threshold = 72.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var dx = 0f
            val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, overSlop ->
                // A child slider or switch gets the first chance to claim a horizontal drag.
                dx = overSlop
                change.consume()
            } ?: return@awaitEachGesture
            while (true) {
                val moves = awaitPointerEvent().changes
                val change = moves.singleOrNull { it.id == drag.id } ?: break
                if (moves.size > 1 || change.isConsumed) break
                if (!change.pressed) {
                    val direction = when {
                        dx > threshold -> -1
                        dx < -threshold -> 1
                        else -> break
                    }
                    change.consume()
                    onSelect(UiStyle.entries[(current.ordinal + direction).mod(UiStyle.entries.size)])
                    break
                }
                dx += change.positionChange().x
                change.consume()
            }
        }
    }
}
