package com.mi.oruviax.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.navigationevent.NavigationEventTransitionState.InProgress
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The compose handler exposes only the latest sample by the time it recomposes.
 * Observe the dispatcher before that frame so a START and MOVE in the same
 * main-thread callback still have different Y coordinates. This observer does
 * not claim the gesture or change dispatcher priority.
 */
@Composable
internal fun TrackFeatureBackStart(flight: FeatureFlight?) {
    if (flight == null) return
    val dispatcher = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher ?: return
    val density = LocalDensity.current.density
    SideEffect { flight.gestureDensity = density }
    LaunchedEffect(dispatcher, flight) {
        withContext(Dispatchers.Main.immediate) {
            var edge: Int? = null
            dispatcher.transitionState.collect { transition ->
                val event = (transition as? InProgress)?.latestEvent
                if (event != null && edge != event.swipeEdge) flight.startSwipe(event)
                edge = event?.swipeEdge
            }
        }
    }
}
