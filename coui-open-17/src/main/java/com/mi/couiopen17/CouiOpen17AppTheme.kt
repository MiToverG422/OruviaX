// Adapted from MiToverG422/ONextBox (ee2d691), ui/common/ColorOs17AppTheme.kt
package com.mi.couiopen17

import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowInsetsControllerCompat

@Composable
internal fun CouiOpen17DialogSystemBars(darkTheme: Boolean, dimAmount: Float) {
    var ancestor = LocalView.current.parent
    while (ancestor != null && ancestor !is DialogWindowProvider) ancestor = ancestor.parent
    val window = (ancestor as? DialogWindowProvider)?.window ?: return
    val controller = remember(window) { WindowInsetsControllerCompat(window, window.decorView) }
    DisposableEffect(window) {
        val previousStatus = controller.isAppearanceLightStatusBars
        val previousNavigation = controller.isAppearanceLightNavigationBars
        val previousDim = window.attributes.dimAmount
        val previousDimBehind = window.attributes.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0
        onDispose {
            controller.isAppearanceLightStatusBars = previousStatus
            controller.isAppearanceLightNavigationBars = previousNavigation
            window.setDimAmount(previousDim)
            if (!previousDimBehind) window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
    }
    // Applying unchanged window flags can request another layout on Android 15.
    LaunchedEffect(window, darkTheme) {
        controller.isAppearanceLightStatusBars = !darkTheme
        controller.isAppearanceLightNavigationBars = !darkTheme
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    }
    LaunchedEffect(window, dimAmount) {
        val amount = dimAmount.coerceIn(0f, 1f)
        if (window.attributes.dimAmount != amount) window.setDimAmount(amount)
    }
}
