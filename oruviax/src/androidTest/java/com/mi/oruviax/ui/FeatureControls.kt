package com.mi.oruviax.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mi.couiopen17.*
import com.mi.oruviax.R
import com.mi.oruviax.test.R as TestR
import com.mi.oruviax.ui.navigation.Page
import kotlinx.coroutines.delay

/** Gallery samples only. No package inventory, monitoring or preference writes. */
@Composable
internal fun FeatureControls(kit: UiKit, open: (Page) -> Unit, showMode: () -> Unit) {
    val search = rememberTextFieldState()
    val edit = rememberTextFieldState()
    val focus = LocalFocusManager.current
    val clear = stringResource(R.string.feature_clear)
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var check by rememberSaveable { mutableStateOf(ToggleableState.Indeterminate) }
    var swatch by rememberSaveable { mutableStateOf<Int?>(null) }
    var draft by rememberSaveable { mutableStateOf<Int?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    val sample = swatch?.let { Color(it) } ?: kit.palette.primary
    val titles = FeatureTile.shortcuts.associateWith { stringResource(it.title) }
    fun results(query: String) = titles.filterValues { it.contains(query.trim(), ignoreCase = true) }.keys.toList()
    val tiles = results(search.text.toString())
    val launch: (FeatureTile) -> Unit = { tile ->
        focus.clearFocus()
        open(tile.destination)
    }
    Spacer(Modifier.height(24.dp))
    CouiOpen17SearchBar(search, stringResource(R.string.feature_search_hint), clear,
        Modifier.testTag("featureSearch"), onSearch = { results(it).singleOrNull()?.let(launch) })
    if (tiles.isEmpty()) {
        Box(Modifier.fillMaxWidth().heightIn(min = 112.dp), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.feature_search_empty), color = kit.palette.secondary, fontSize = 14.sp)
        }
    } else {
        FeatureLauncherGrid(tiles, launch)
    }
    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CouiOpen17Button(
            text = galleryString(TestR.string.feature_color), primary = true,
            modifier = Modifier.weight(1f), buttonModifier = Modifier.testTag("feature-Color"),
            onClick = {
                focus.clearFocus()
                draft = sample.toArgb()
            },
        )
        kit.Button(galleryString(TestR.string.feature_mode), false, Modifier.weight(1f), showMode)
    }
    CouiOpen17SegmentedControl(
        labels = galleryOptions(TestR.array.feature_filter), selectedIndex = filter,
        onSelect = { filter = it },
        modifier = Modifier.testTag("featureFilter").padding(horizontal = 16.dp, vertical = 2.dp),
    )
    LaunchedEffect(refreshing) {
        if (refreshing) {
            delay(1200)
            refreshing = false
        }
    }
    kit.Group(galleryString(TestR.string.feature_controls), listOf<Slot>(
        {
            val label = galleryString(TestR.string.feature_check)
            kit.Item(label, modifier = Modifier.testTag("featureCheck").semantics(mergeDescendants = true) {
                role = Role.Checkbox
                toggleableState = check
            }, onClick = {
                check = if (check == ToggleableState.On) ToggleableState.Off else ToggleableState.On
            }, trailing = { CouiOpen17Checkbox(check, null) })
        },
        {
            CouiOpen17Input(edit, galleryString(TestR.string.feature_edit_hint), clear, Modifier.testTag("featureInput"))
        },
        {
            val label = galleryString(if (refreshing) TestR.string.feature_loading else TestR.string.feature_refresh)
            kit.Item(label, trailing = {
                CouiOpen17RefreshButton(refreshing, label, { refreshing = true }, Modifier.testTag("featureRefresh"))
            })
        },
    ))
    CouiOpen17RecommendedLinks(galleryString(TestR.string.feature_recommended), listOf(
        CouiOpen17Recommendation(galleryString(TestR.string.feature_link_display)) { launch(FeatureTile.Display) },
        CouiOpen17Recommendation(galleryString(TestR.string.feature_link_updates)) { launch(FeatureTile.Update) },
    ))
    // Draft changes stay inside the picker until confirmation. The dialog host
    // retains its last content for the closing transition.
    val dismiss = { draft = null }
    kit.Dialog(if (draft == null) null else DialogSpec(
        title = galleryString(TestR.string.feature_color), accept = stringResource(R.string.confirm),
        cancel = stringResource(R.string.cancel), dismiss = dismiss,
        confirm = { swatch = draft; dismiss() },
        content = {
            CouiOpen17ColorPicker(Color(draft ?: sample.toArgb()), { draft = it.toArgb() },
                galleryOptions(TestR.array.feature_color_channels),
                Modifier.padding(vertical = 12.dp).testTag("featureColor"))
        },
    ))
}
