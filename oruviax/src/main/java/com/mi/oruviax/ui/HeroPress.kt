package com.mi.oruviax.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

// A scrollable delays clickable's press indication. Observe contact immediately without consuming
// events, so the tap handler and the scrolling parent still decide whether to open the page.
internal fun Modifier.observeHeroPress(source: MutableInteractionSource, onHold: (() -> Unit)? = null) =
    pointerInput(source, onHold) {
        val pass = if (onHold == null) PointerEventPass.Initial else PointerEventPass.Main
        awaitEachGesture {
            val press = PressInteraction.Press(awaitFirstDown(pass = pass).position)
            source.tryEmit(press)
            var released = false
            try {
                if (onHold == null) {
                    released = waitForUpOrCancellation(pass) != null
                } else {
                    // Scrolling cancels the hold.
                    val ended = withTimeoutOrNull(800L) { waitForUpOrCancellation(pass) != null }
                    released = if (ended == null) {
                        onHold()
                        waitForUpOrCancellation(pass) != null
                    } else ended
                }
            } finally {
                source.tryEmit(if (released) PressInteraction.Release(press) else PressInteraction.Cancel(press))
            }
        }
    }
