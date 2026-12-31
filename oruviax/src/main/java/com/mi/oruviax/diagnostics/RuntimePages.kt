package com.mi.oruviax.diagnostics

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.highcapable.yukihookapi.YukiHook
import com.mi.oruviax.BuildConfig
import com.mi.oruviax.R
import com.mi.oruviax.scopes.Hosts
import com.mi.oruviax.scopes.Target
import com.mi.oruviax.ui.DialogSpec
import com.mi.oruviax.ui.ONextBoxFeature
import com.mi.oruviax.ui.PageColumn
import com.mi.oruviax.ui.Slot
import com.mi.oruviax.ui.UiKit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun CachePage(kit: UiKit, back: () -> Unit) {
    val controls = rememberControls()
    var confirm by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.dev_reset)
    val description = stringResource(R.string.dev_cache_summary)
    RecordPage(kit, RecordMode.Cache, back, onRefresh = controls::refresh) {
        kit.Group(null, listOf<Slot>({
            AnimatedContent(controls.state.cache, label = "cacheGeneration") { generation ->
                kit.DataItem(stringResource(R.string.dev_generation, generation), description)
            }
        }, {
            kit.Item(title, enabled = controls.enabled, onClick = { confirm = true })
        }))
    }
    kit.Dialog(if (!confirm) null else DialogSpec(title, stringResource(android.R.string.ok),
        { confirm = false }, summary = description, cancel = stringResource(android.R.string.cancel), confirm = {
            confirm = false
            controls.write(CACHE_REVISION, (controls.state.cache + 1).coerceAtLeast(0))
        }))
}

private val packageTitles = buildMap {
    ONextBoxFeature.entries.forEach { feature -> feature.packages.forEach { put(it, feature.title) } }
    put(Hosts.System, R.string.dev_framework)
    put(Hosts.Telephony, R.string.dev_phone)
    put(Hosts.SharedPower, R.string.onextbox_battery_page_title)
    put(Hosts.SystemFiles, R.string.runtime_system_files)
    put(BuildConfig.APPLICATION_ID, R.string.app_name)
}

@Composable
internal fun processLabel(name: String): String {
    val title = packageTitles[name.substringBefore(':')] ?: return name
    val suffix = if (':' in name) " · " + name.substringAfter(':') else ""
    return stringResource(title) + suffix
}

private data class Injected(val process: String, val pid: Int, val version: Long, val status: Int)
private data class Injection(val packages: List<String>?, val targets: List<Injected>?)

private fun inspectInjection(): Injection {
    val packages = runCatching {
        val scope = YukiHook.Module.scope
        check(scope.isAvailable)
        scope.packages.sorted()
    }.getOrNull()
    val targets = runCatching {
        val service = YukiHook.Module.reload
        check(service.isAvailable)
        service.targets.map {
            val status = when (it.state.name) {
                "UP_TO_DATE" -> R.string.dev_loaded
                "FAILED" -> R.string.dev_load_failed
                "RELOADING" -> R.string.runtime_reloading
                else -> R.string.dev_old
            }
            Injected(it.processName, it.pid, it.loadedVersionCode, status)
        }.sortedBy { it.process }
    }.getOrNull()
    return Injection(packages, targets)
}

@Composable
internal fun InjectionPage(kit: UiKit, back: () -> Unit) {
    var data by remember { mutableStateOf<Injection?>(null) }
    var request by remember { mutableIntStateOf(0) }
    var reading by remember { mutableStateOf(true) }
    var scopes by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    var resumed by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (resumed && !reading) request++
        resumed = true
    }
    LaunchedEffect(request) {
        reading = true
        try { data = withContext(Dispatchers.IO) { inspectInjection() } } finally { reading = false }
    }
    kit.Frame(stringResource(R.string.dev_hooks), back, action = {
        DiagnosticToolbarRefresh(kit, reading) { request++ }
    }, bottom = {}) { padding ->
        kit.PageColumn(padding) {
            val snapshot = data
            val packages = snapshot?.packages.orEmpty()
            val targets = snapshot?.targets
            val available = packages.isNotEmpty()
            kit.ExpandableRowGroup(header = {
                val summary = when {
                    snapshot == null -> stringResource(R.string.diagnostics_loading)
                    snapshot.packages == null -> stringResource(R.string.config_unavailable)
                    else -> stringResource(R.string.runtime_scope_count, packages.size)
                }
                kit.Item(stringResource(R.string.dev_scopes), summary = summary,
                    onClick = if (available) ({ scopes = !scopes }) else null,
                    trailing = { if (available) kit.ExpandArrow(scopes) })
            }, body = {
                kit.JoinedRows(packages.map<String, Slot> { pkg -> {
                    val label = processLabel(pkg)
                    kit.Item(label, summary = pkg.takeUnless { it == label })
                } })
            }, expanded = available && scopes)
            kit.Group(stringResource(R.string.dev_process), buildList<Slot> {
                if (targets.isNullOrEmpty()) add {
                    kit.Item(stringResource(when {
                        snapshot == null -> R.string.diagnostics_loading
                        targets == null -> R.string.dev_unavailable
                        else -> R.string.dev_none
                    }))
                }
                targets?.forEach { entry ->
                    add {
                        val id = "${entry.process}:${entry.pid}"
                        val open = expanded == id
                        RuntimeRow(kit, processLabel(entry.process), stringResource(entry.status), open,
                            toggle = { expanded = if (open) null else id }) {
                            RuntimeDetail(kit, entry.process, stringResource(R.string.runtime_process_info, entry.version, entry.pid))
                        }
                    }
                }
            })
        }
    }
}

private val minutes = listOf(5, 10, 15)

@Composable
internal fun TracePage(kit: UiKit, back: () -> Unit) {
    val controls = rememberControls()
    var duration by rememberSaveable { mutableIntStateOf(0) }
    var selection by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    val tags = selection?.toSet() ?: controls.state.tags.ifEmpty { setOf("*") }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val until = controls.state.until
    var active by remember(until) { mutableStateOf(until - System.currentTimeMillis() in 1..900_000L) }
    val choices = remember {
        listOf("*", "App", "Hooks", "DexKit", "Config") +
            Target.entries.flatMap { it.names.toList() }.distinct().sorted()
    }
    kit.Frame(stringResource(R.string.dev_trace), back, action = {}, bottom = {}) { padding ->
        kit.PageColumn(padding) {
            kit.Group(null, listOf<Slot>({
                TraceStatus(kit, until, active) { active = false }
            }, {
                kit.Dropdown(stringResource(R.string.dev_duration),
                    minutes.map { stringResource(R.string.dev_minutes, it) }, duration) { duration = it }
            }))
            kit.ExpandableRowGroup(header = {
                kit.Item(stringResource(R.string.dev_tags),
                    summary = if ("*" in tags) stringResource(R.string.dev_all)
                        else stringResource(R.string.runtime_selected, tags.size),
                    onClick = { expanded = !expanded }, trailing = { kit.ExpandArrow(expanded) })
            }, body = {
                kit.JoinedRows(choices.map<String, Slot> { tag -> {
                    val label = if (tag == "*") stringResource(R.string.dev_all) else processLabel(tag)
                    kit.SwitchItem(label, tag in tags, summary = tag.takeIf { label != it && it != "*" }) { checked ->
                        val current = selection?.toSet() ?: tags
                        selection = ArrayList(when {
                            !checked -> current - tag
                            tag == "*" -> setOf("*")
                            else -> current - "*" + tag
                        })
                    }
                } })
            }, expanded = expanded)
            kit.Group(null, listOf<Slot>({
                kit.Item(stringResource(R.string.dev_start), enabled = controls.enabled && tags.isNotEmpty(),
                    onClick = { controls.trace(System.currentTimeMillis() + minutes[duration] * 60_000L, tags) })
            }, {
                kit.Item(stringResource(R.string.dev_stop), enabled = controls.enabled && active,
                    onClick = { controls.trace(0L, controls.state.tags) })
            }))
        }
    }
}

// Keep the countdown out of the expanded switch list's recomposition scope.
@Composable
private fun TraceStatus(kit: UiKit, until: Long, active: Boolean, expired: () -> Unit) {
    var remaining by remember(until) { mutableLongStateOf(until - System.currentTimeMillis()) }
    LaunchedEffect(until, active) {
        if (active) {
            while (remaining in 1..900_000L) {
                delay(remaining.coerceAtMost(1_000L))
                remaining = until - System.currentTimeMillis()
            }
            expired()
        }
    }
    AnimatedContent(active, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
        label = "traceStatus") { running ->
        kit.DataItem(stringResource(R.string.dev_trace_status), if (running)
            stringResource(R.string.dev_trace_remaining, (remaining.coerceAtLeast(0) + 999) / 1000)
            else stringResource(R.string.dev_stopped))
    }
}
