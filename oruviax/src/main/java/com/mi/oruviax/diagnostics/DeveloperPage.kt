package com.mi.oruviax.diagnostics

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.mi.oruviax.R
import com.mi.oruviax.access.activation
import com.mi.oruviax.launcher.LAUNCHER_PACKAGE
import com.mi.oruviax.scopes.Hosts
import com.mi.oruviax.ui.DialogSpec
import com.mi.oruviax.ui.PageColumn
import com.mi.oruviax.ui.Slot
import com.mi.oruviax.ui.UiKit
import com.mi.oruviax.ui.intro.IntroActivity
import com.mi.oruviax.ui.navigation.Page
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun DeveloperPage(kit: UiKit, open: (Page) -> Unit, back: () -> Unit) {
    val controls = rememberControls()
    val app = LocalContext.current.applicationContext
    val prefs = remember { app.getSharedPreferences(CONTROL_GROUP, Context.MODE_PRIVATE) }
    var fps by remember { mutableStateOf(prefs.getBoolean(FPS, false)) }
    fun link(id: Int, page: Page): Slot = { kit.JumpItem(stringResource(id), "") { open(page) } }

    kit.Frame(stringResource(R.string.dev_options), back, action = {}, bottom = {}) { padding ->
        kit.PageColumn(padding) {
            ActivationGroup(kit)
            SafeGroup(kit, controls)
            kit.Group(stringResource(R.string.dev_debug_group), listOf<Slot>({
                kit.SwitchItem(stringResource(R.string.dev_debug), controls.state.debug,
                    stringResource(R.string.dev_debug_summary), controls.online) { controls.toggle(DEBUG_LOGS, it) }
            }, link(R.string.dev_cache, Page.DexCache), link(R.string.dev_hooks, Page.Injection),
                link(R.string.dev_permissions, Page.AppPermissions)))
            kit.Group(stringResource(R.string.dev_tools), listOf(
                link(R.string.dev_bundle, Page.DiagnosticsZip), link(R.string.dev_details, Page.HookDetails),
                link(R.string.config_sync, Page.ConfigSync), link(R.string.config_snapshots, Page.Snapshots),
                link(R.string.dev_timings, Page.Measurements), link(R.string.dev_trace, Page.TraceLog)))
            CrashControls(kit)
            kit.Group(stringResource(R.string.dev_display), listOf<Slot>({
                kit.SwitchItem(stringResource(R.string.dev_fps), fps) {
                    prefs.edit().putBoolean(FPS, it).apply()
                    fps = it
                }
            }))
            // This switch is a disabled preview in ONextBox as well.
            kit.Group(stringResource(R.string.dev_other), listOf<Slot>({
                kit.SwitchItem(stringResource(R.string.dev_follow), false,
                    stringResource(R.string.dev_follow_summary), enabled = false) {}
            }))
        }
    }
}

@Composable
private fun ActivationGroup(kit: UiKit) {
    val context = LocalContext.current
    var confirm by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.dev_activate)
    kit.Group(stringResource(R.string.dev_test), listOf<Slot>({
        kit.Item(title, summary = stringResource(R.string.dev_activate_summary), enabled = !busy,
            onClick = { confirm = true }, trailing = { kit.Chevron() })
    }))
    kit.Dialog(if (!confirm) null else DialogSpec(
        title, stringResource(android.R.string.ok), { confirm = false },
        summary = stringResource(R.string.dev_activate_confirm), cancel = stringResource(android.R.string.cancel),
        confirm = {
            confirm = false
            if (!busy) scope.launch {
                busy = true
                val cleared = withContext(Dispatchers.IO) { runCatching { context.activation.resetForSetup() }.getOrDefault(false) }
                if (cleared) {
                    context.startActivity(Intent(context, IntroActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                } else Toast.makeText(context, R.string.dev_activate_failed, Toast.LENGTH_SHORT).show()
                busy = false
            }
        }))
}

private val protectedScopes = listOf(Hosts.Ui to R.string.dev_systemui, Hosts.Telephony to R.string.dev_phone,
    LAUNCHER_PACKAGE to R.string.dev_home, Hosts.System to R.string.dev_framework)

internal fun protectionStatus(detail: String?) = when {
    detail == null -> R.string.dev_none
    detail.startsWith("Protection unavailable") -> R.string.dev_failed
    "blocked=true" in detail || "protection active" in detail -> R.string.dev_blocked
    detail.startsWith("count=") -> R.string.dev_counting
    else -> R.string.dev_ready
}

@Composable
private fun SafeGroup(kit: UiKit, controls: DeveloperControls) {
    val context = LocalContext.current
    var records by remember { mutableStateOf(emptyMap<String, String>()) }
    var refresh by remember { mutableIntStateOf(0) }
    var reading by remember { mutableStateOf(false) }
    val state = controls.state
    val permission by context.activation.access.snapshot.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.automatic, refresh, permission.root) {
        if (state.automatic) {
            reading = true
            try {
                records = DiagnosticData.events(context).filter { it.kind == "safe_mode" }
                    .associate { it.name to it.detail }
            } finally { reading = false }
        }
    }
    kit.Group(stringResource(R.string.dev_safety), listOf<Slot>({
        kit.SwitchItem(stringResource(R.string.dev_safety), state.manual,
            stringResource(R.string.dev_safety_summary), controls.online) { controls.toggle(MANUAL, it) }
    }, {
        kit.ExpandableRow(state.automatic, header = {
            kit.SwitchItem(stringResource(R.string.dev_auto), state.automatic,
                stringResource(R.string.dev_auto_summary), controls.online) { controls.toggle(AUTO, it) }
        }, body = {
            kit.ExpandableRow(expanded, header = {
                kit.Item(stringResource(R.string.dev_records), onClick = { expanded = !expanded },
                    trailing = { kit.ExpandArrow(expanded) })
            }, body = {
                kit.GroupContent {
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        protectedScopes.forEach { (process, name) ->
                            val detail = records[process] ?: if (process == LAUNCHER_PACKAGE)
                                records.entries.firstOrNull {
                                    it.key.endsWith(".launcher") || it.key.endsWith(".launcher3")
                                }?.value else null
                            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                BasicText(stringResource(name), Modifier.weight(1f),
                                    style = kit.bodyMedium.copy(color = kit.palette.foreground))
                                Crossfade(protectionStatus(detail), animationSpec = tween(160), label = "guardState") {
                                    BasicText(stringResource(it), style = kit.bodyMedium.copy(color = kit.palette.secondary))
                                }
                            }
                        }
                        DiagnosticRefresh(kit, reading, Modifier.align(Alignment.End)) { refresh++ }
                    }
                }
            })
        })
    }))
}

@Composable
internal fun DeveloperTool(kit: UiKit, page: Page, back: () -> Unit) {
    when (page) {
        Page.AppPermissions -> PermissionPage(kit, back)
        Page.DiagnosticsZip -> ExportPage(kit, back)
        Page.ConfigSync, Page.Snapshots -> ConfigToolsPage(kit, page == Page.Snapshots, back)
        Page.DexCache -> CachePage(kit, back)
        Page.TraceLog -> TracePage(kit, back)
        Page.Injection -> InjectionPage(kit, back)
        Page.HookDetails, Page.Measurements -> EventPage(kit, page == Page.Measurements, back)
        else -> error("Not a developer tool")
    }
}
