package com.mi.oruviax.diagnostics

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mi.oruviax.R
import com.mi.oruviax.access.RootState
import com.mi.oruviax.access.activation
import com.mi.oruviax.ui.Slot
import com.mi.oruviax.ui.UiKit
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class RecordMode(val title: Int, vararg val kinds: String) {
    Cache(R.string.dev_cache, "dex"),
    Performance(R.string.dev_timings, "startup", "initialization", "dex", "timing"),
    Hooks(R.string.dev_details, "installed", "failure", "initialization", "log", "feature_init"),
}

@Composable
internal fun EventPage(kit: UiKit, performance: Boolean, back: () -> Unit) {
    RecordPage(kit, if (performance) RecordMode.Performance else RecordMode.Hooks, back)
}

private data class EventRow(val name: String, val records: List<DiagEvent>) {
    val last = records.last()
    val peak = records.maxOf { it.ms }
    // Keep method rows scannable. The expanded record still exposes the complete name for copying.
    val title = if (last.kind == "installed") name.split('.').takeLast(2).joinToString(".") else name
}

private class Records(all: List<DiagEvent>, mode: RecordMode) {
    val latest = all.latestProcesses()
    val groups = latest.filter { it.kind in mode.kinds }.groupBy { it.process }.mapValues { (_, items) ->
        items.groupBy { it.name }.map { (name, values) -> EventRow(name, values) }
            .sortedByDescending { it.last.time }.chunked(8)
    }
    val processes = groups.keys.sorted()
}

@Composable
internal fun RecordPage(
    kit: UiKit, mode: RecordMode, back: () -> Unit, onRefresh: () -> Unit = {}, header: Slot? = null,
) {
    val context = LocalContext.current.applicationContext
    val access by context.activation.access.snapshot.collectAsStateWithLifecycle()
    val root = access.root == RootState.Granted
    var request by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var snapshot by remember(mode, root) { mutableStateOf<Records?>(null) }
    var chosen by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM) }
    LaunchedEffect(mode, request, root) {
        loading = true
        try {
            snapshot = withContext(Dispatchers.Default) { Records(DiagnosticData.events(context), mode) }
        } finally { loading = false }
    }
    val data = snapshot
    val processes = data?.processes.orEmpty()
    val process = chosen.takeIf { it in processes } ?: processes.firstOrNull()
    val cards = data?.groups?.get(process).orEmpty()
    kit.Frame(stringResource(mode.title), back, action = {
        DiagnosticToolbarRefresh(kit, loading) { onRefresh(); request++ }
    }, bottom = {}) { padding ->
        Box(Modifier.fillMaxSize().consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = kit.maxPageWidth).fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .padding(bottom = padding.calculateBottomPadding()),
                contentPadding = PaddingValues(top = padding.calculateTopPadding() + 12.dp, bottom = 12.dp),
            ) {
                if (header != null) item("header") { header() }
                if (mode == RecordMode.Hooks) item("receipts") { FeatureReceipts(kit, data?.latest.orEmpty()) }
                item("process") {
                    kit.Group(null, listOf<Slot>({
                        val local = if (!root) stringResource(R.string.dev_no_root) else null
                        if (process == null) {
                            kit.Item(stringResource(if (loading) R.string.diagnostics_loading else R.string.dev_none),
                                summary = local)
                        } else {
                            val names = processes.map { processLabel(it) }
                            val labels = names.mapIndexed { index, name ->
                                if (names.count { it == name } > 1) processes[index] else name
                            }
                            val index = processes.indexOf(process)
                            val subtitle = listOfNotNull(process.takeUnless { labels[index] == it }, local)
                                .joinToString(" · ").ifBlank { null }
                            kit.Dropdown(stringResource(R.string.dev_process), labels, index,
                                summary = subtitle) {
                                chosen = processes[it]
                                expanded = null
                            }
                        }
                    }))
                }
                // Lazy native cards bound composition work even for several thousand method records.
                itemsIndexed(cards, key = { index, _ -> "events:$process:$index" }) { _, card ->
                    Column(Modifier.animateItem(fadeInSpec = tween(200), fadeOutSpec = tween(120))) {
                        kit.Group(null, card.map<EventRow, Slot> { row ->
                            {
                                val id = "$process:${row.name}"
                                val open = expanded == id
                                key(id) {
                                    RuntimeRow(kit, row.title, row.summary(mode, format), open,
                                        toggle = { expanded = if (open) null else id }) {
                                        EventHistory(kit, row, format)
                                    }
                                }
                            }
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun EventRow.summary(mode: RecordMode, format: DateFormat): String {
    if (mode == RecordMode.Performance) return stringResource(R.string.dev_timing, last.ms, peak)
    val status = when (last.kind) {
        "installed" -> R.string.dev_installed
        "feature_init" -> when (last.detail) {
            "bound" -> R.string.config_bound
            "failed" -> R.string.config_failed
            "unmatched" -> R.string.config_unmatched
            else -> R.string.dev_log
        }
        "failure" -> R.string.dev_failure
        "initialization" -> R.string.dev_initialized
        "dex" -> when {
            last.detail.startsWith("descriptor cache hit") -> R.string.runtime_cache_hit
            last.detail.startsWith("descriptor cache miss") -> R.string.runtime_cache_miss
            else -> R.string.dev_log
        }
        else -> R.string.dev_log
    }
    return stringResource(status) + " · " + format.format(Date(last.time))
}

@Composable
internal fun RuntimeRow(
    kit: UiKit, title: String, summary: String, open: Boolean, toggle: () -> Unit, detail: Slot,
) {
    kit.ExpandableRow(expanded = open, header = {
        kit.Item(title, summary = summary, onClick = toggle, trailing = { kit.ExpandArrow(open) })
    }, body = detail)
}

@Composable
internal fun RuntimeDetail(kit: UiKit, heading: String, text: String) {
    kit.GroupContent {
        SelectionContainer {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BasicText(heading, style = kit.bodyMedium.copy(color = kit.palette.primary))
                if (text.isNotBlank()) BasicText(text, style = kit.bodyMedium.copy(color = kit.palette.foreground))
            }
        }
    }
}

@Composable
private fun EventHistory(kit: UiKit, row: EventRow, format: DateFormat) {
    val pages = remember(row.records) { row.records.asReversed().chunked(10) }
    var selected by remember(row.records) { mutableIntStateOf(0) }
    kit.JoinedRows(buildList<Slot> {
        if (row.title != row.name) add { RuntimeDetail(kit, row.name, "") }
        if (pages.size > 1) add {
            val ranges = remember(pages) {
                pages.indices.map { "${it * 10 + 1}–${it * 10 + pages[it].size} / ${row.records.size}" }
            }
            kit.Dropdown(stringResource(R.string.runtime_history), ranges, selected) { selected = it }
        }
        add {
            AnimatedContent(selected, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
                label = "eventHistory") { page ->
                kit.JoinedRows(pages.getOrNull(page).orEmpty().map<DiagEvent, Slot> { event -> {
                    RuntimeDetail(kit, "${format.format(Date(event.time))} · ${event.kind} · ${event.ms} ms", event.detail)
                } })
            }
        }
    })
}
