package com.mi.oruviax.ui.device

import android.content.Context
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.mi.oruviax.R
import com.mi.oruviax.ui.PageColumn
import com.mi.oruviax.ui.Slot
import com.mi.oruviax.ui.UiKit
import com.mi.oruviax.ui.navigation.Page
import com.mi.uifoundation.SettingsListGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date

private enum class DeviceCategory(
    val page: Page,
    val title: Int,
    val summary: Int,
    val read: (Context) -> List<HardwareSection>,
) {
    Battery(Page.DeviceBattery, R.string.device_battery, R.string.device_battery_summary, ::readBatteryInfo),
    Memory(Page.DeviceMemory, R.string.device_memory, R.string.device_memory_summary, ::readMemoryInfo),
    Screen(Page.DeviceScreen, R.string.device_screen, R.string.device_screen_summary, ::readScreenInfo),
}

@Composable
internal fun DeviceDetailsPage(kit: UiKit, open: (Page) -> Unit, back: () -> Unit) {
    kit.Frame(stringResource(R.string.feature_updates_device), back, action = {}, bottom = {}) { padding ->
        kit.PageColumn(padding) {
            Column(Modifier.testTag("deviceDetails")) {
                val links: List<Slot> = DeviceCategory.entries.map { category ->
                    @Composable {
                        kit.DataItem(
                            title = stringResource(category.title),
                            summary = stringResource(category.summary),
                            onClick = { open(category.page) },
                            trailing = { kit.Chevron() },
                        )
                    }
                }
                kit.Group(null, links, bottomPadding = 0.dp)
            }
        }
    }
}

@Composable
internal fun DeviceCategoryPage(kit: UiKit, page: Page, back: () -> Unit) {
    val category = DeviceCategory.entries.first { it.page == page }
    val battery = category == DeviceCategory.Battery
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val locale = LocalConfiguration.current.locales[0]
    var sections by remember(category) { mutableStateOf(emptyList<HardwareSection>()) }
    var revision by remember(category) { mutableIntStateOf(0) }
    var reading by remember(category) { mutableStateOf(true) }
    var timestamp by remember(category) { mutableStateOf<String?>(null) }

    LaunchedEffect(owner, context, category, locale, revision) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            reading = true
            do {
                sections = withContext(Dispatchers.IO) { category.read(context) }
                timestamp = SimpleDateFormat("HH:mm:ss", locale).format(Date())
                reading = false
                if (!battery) break
                delay(30_000L)
            } while (isActive)
        }
    }

    val loading = stringResource(R.string.diagnostics_loading)
    kit.Frame(stringResource(category.title), back, action = {
        val status = timestamp?.let {
            stringResource(if (battery) R.string.device_battery_updated else R.string.device_updated, it)
        }
        kit.RefreshTool(
            reading, stringResource(R.string.device_refresh),
            Modifier.testTag("deviceRefresh").semantics { stateDescription = if (reading) loading else status.orEmpty() },
        ) {
            if (!reading) {
                reading = true
                revision++
            }
        }
    }, bottom = {}) { padding ->
        // Mount the list with its full item count so restoration never clamps the saved scroll position.
        val snapshot = sections
        if (snapshot.isNotEmpty()) {
            Box(Modifier.fillMaxSize().consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter) {
                kit.DataList(
                    modifier = Modifier.widthIn(max = kit.maxPageWidth).fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .padding(bottom = padding.calculateBottomPadding()).testTag("deviceData"),
                    padding = PaddingValues(top = padding.calculateTopPadding() + 12.dp, bottom = 12.dp),
                    groups = snapshot.map { SettingsListGroup(it.itemCount) },
                ) { group, index ->
                    val section = snapshot[group]
                    if (index == 0 && section.title != null) {
                        kit.Item(stringResource(section.title))
                    } else {
                        val (label, value) = section.rows[if (section.title == null) index else index - 1]
                        SelectionContainer { DataRow(kit, label, value) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DataRow(kit: UiKit, label: String, value: String) {
    AnimatedContent(
        targetState = value,
        transitionSpec = {
            (fadeIn(tween(180, delayMillis = 60)) togetherWith fadeOut(tween(120)))
                .using(SizeTransform { _, _ -> tween(280) })
        },
        label = "deviceData",
    ) { shown ->
        kit.DataItem(label, summary = shown, modifier = if (shown == value) Modifier else Modifier.clearAndSetSemantics {})
    }
}
