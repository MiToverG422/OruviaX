// Adapted from MiToverG422/ONextBox (ee2d691), ui/common/HapticFeedback.kt
package com.mi.couiopen17

import android.view.HapticFeedbackConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView

@Composable
internal fun rememberHapticClick(): () -> Unit {
    val view = LocalView.current
    return remember(view) {
        {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }
}

@Composable
fun rememberCouiOpen17HapticToggle(onCheckedChange: (Boolean) -> Unit): (Boolean) -> Unit {
    val view = LocalView.current
    val hapticsEnabled by rememberUpdatedState(LocalCouiOpen17Options.current.switchHaptics)
    val currentOnChange by rememberUpdatedState(onCheckedChange)
    return remember(view) {
        { checked ->
            currentOnChange(checked)
            if (hapticsEnabled()) {
                val effect = if (checked) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF
                view.performHapticFeedback(effect)
            }
        }
    }
}

@Composable
internal fun rememberCouiOpen17HapticTick(): () -> Unit {
    val view = LocalView.current
    return remember(view) {
        {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }
}
