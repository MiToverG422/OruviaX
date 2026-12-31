package com.mi.oruviax.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*

@Composable
internal fun UiKit.DefaultSwitchItem(
    title: String, checked: Boolean, summary: String? = null, enabled: Boolean = true,
    change: (Boolean) -> Unit
) {
    val toggle = ToggleAction(change)
    Item(title, summary = summary, onClick = { toggle(!checked) }, enabled = enabled,
        modifier = Modifier.semantics(mergeDescendants = true) {
            role = Role.Switch
            toggleableState = androidx.compose.ui.state.ToggleableState(checked)
        },
        trailing = { Toggle(checked, enabled, toggle) })
}
