package com.mi.uifoundation

import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/** Standalone controls supply their own surface. Movable rows supply stable keys. */
class SettingsListGroup(
    val count: Int,
    val standalone: Boolean = false,
    val title: String? = null,
    val raisedKey: String? = null,
    val key: ((Int) -> String)? = null,
)

private val rowPlacement = spring<IntOffset>(dampingRatio = 1f, stiffness = 820f)

@Composable
fun SettingsDataList(
    modifier: Modifier, padding: PaddingValues, state: LazyListState,
    groups: List<SettingsListGroup>, rowSpacing: Dp,
    groupTitle: @Composable (String) -> Unit,
    row: @Composable (Int, Int) -> Unit,
) {
    LazyColumn(modifier, state, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(rowSpacing)) {
        groups.forEachIndexed { group, section ->
            val title = section.title
            if (title != null) {
                // Keep the heading separate from the first row. Selecting a new first
                // item must not move the heading or apply a second card margin.
                item(key = "heading:$group", contentType = "heading") {
                    Box(Modifier.fillMaxWidth().semantics { heading() }) { groupTitle(title) }
                }
            }
            items(section.count, key = section.key, contentType = { group }) { index ->
                if (title == null && group > 0 && index == 0) Spacer(Modifier.height(12.dp - rowSpacing))
                val placement = if (section.key == null) Modifier else {
                    val raised = section.raisedKey != null && section.key(index) == section.raisedKey
                    Modifier.zIndex(if (raised) 1f else 0f)
                        .animateItem(fadeInSpec = null, placementSpec = rowPlacement, fadeOutSpec = null)
                }
                Box(placement.fillMaxWidth().padding(horizontal = 16.dp)) { row(group, index) }
            }
        }
    }
}
