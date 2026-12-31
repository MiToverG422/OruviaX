package com.mi.uifoundation

import androidx.compose.runtime.staticCompositionLocalOf

/** Read inside the floating bar's foreground layers so its material keeps sampling at full strength. */
val LocalBottomBarContentOpacity = staticCompositionLocalOf<() -> Float> { { 1f } }

/** A route host also handles scroll-to-bottom hiding without disposing the bar. */
val LocalBottomBarRouteManaged = staticCompositionLocalOf { false }
