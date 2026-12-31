package com.mi.couiopen17

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

internal fun searchContentOpacity(progress: Float, entering: Boolean): Float {
    val remaining = 1f - progress.coerceIn(0f, 1f)
    return if (entering) remaining * remaining * remaining else remaining
}

@Stable
internal class SearchHeaderMotion(
    val position: State<Float>,
    val progress: State<Float>,
    initialEditing: Boolean = false,
) {
    var response by mutableFloatStateOf(Attach)
    var editing by mutableStateOf(initialEditing)
        private set
    private var opacityScale by mutableFloatStateOf(1f)
    val contentAlpha: Float get() {
        val alpha = searchContentOpacity(progress.value, editing)
        return (if (editing) alpha * opacityScale else 1f - (1f - alpha) * opacityScale).coerceIn(0f, 1f)
    }

    fun changeMode(enter: Boolean) {
        // On a fast reversal, start the other curve at the current opacity.
        // Switching directly from (1-p)^3 to 1-p would flash the launcher.
        val previous = contentAlpha
        val p = progress.value
        opacityScale = when {
            p <= 0f || p >= 1f -> 1f
            enter -> previous / searchContentOpacity(p, true)
            else -> (1f - previous) / p
        }
        editing = enter
        response = Attach
    }

    companion object {
        const val Attach = .25f
    }
}

/** Keep the nested-scroll target separate from the two springs Settings uses to
 * follow the list and to hide the main page while the editor is active. */
@Composable
internal fun BindSearchAppBar(state: OpenBarState, editing: Boolean) = key(state) {
    val response = if (editing) SearchHeaderMotion.Attach else state.searchMotion?.response ?: SearchHeaderMotion.Attach
    val position = animateFloatAsState(
        if (editing || (state.expansionPx == 0 && state.restingOffset < 0)) 1f else state.collapsedFraction,
        spring(1f, springStiffness(response), visibilityThreshold = .0001f),
        label = "Settings search position",
    )
    val progress = animateFloatAsState(
        if (editing) 1f else 0f,
        spring(1f, springStiffness(.35f), visibilityThreshold = .000001f),
        label = "Settings search transition",
    )
    val motion = remember { SearchHeaderMotion(position, progress, editing) }
    DisposableEffect(motion) {
        state.searchMotion = motion
        onDispose { if (state.searchMotion === motion) state.searchMotion = null }
    }
    SideEffect { state.setSearchEditing(editing) }
}

/** The pinned field stays below the normal two-size title. Only editing
 * removes the last toolbar row. Insets belong to the two rows together. */
@Composable
internal fun CouiOpen17SearchAppBar(
    title: String,
    color: Color,
    state: OpenBarState,
    search: @Composable () -> Unit,
    actions: @Composable () -> Unit,
) {
    val sides = WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)
    val safe = sides.union(WindowInsets.systemBars.only(WindowInsetsSides.Top))
    Column(Modifier.fillMaxWidth().background(color).windowInsetsPadding(safe)) {
        CouiOpen17TopAppBar(title, color, settingsHeading = false,
            state = state, searchHeading = true, actions = actions)
        search()
    }
}
