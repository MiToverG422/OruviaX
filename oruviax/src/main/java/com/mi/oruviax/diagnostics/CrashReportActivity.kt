package com.mi.oruviax.diagnostics

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.PersistableBundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.mi.oruviax.MainActivity
import com.mi.oruviax.configureWideGamutSurface
import com.mi.oruviax.supportsWideGamutSurface
import com.mi.oruviax.R
import com.mi.oruviax.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Only an uncaught exception starts this variant in the independent report process. */
internal class CrashReportActivity : CrashHistoryActivity()

internal open class CrashHistoryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        fun readAppearance() = runCatching {
            AppearanceStore(getSharedPreferences("appearance", MODE_PRIVATE)).read()
        }.getOrDefault(Appearance())
        val name = intent.getStringExtra(CrashReports.REPORT)
        setContent {
            var appearance by remember { mutableStateOf(readAppearance()) }
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { appearance = readAppearance() }
            val dark = when (appearance.mode) {
                Mode.System -> isSystemInDarkTheme()
                Mode.Light -> false
                Mode.Dark -> true
            }
            SideEffect {
                WindowInsetsControllerCompat(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            val kit = appearance.style.kit
            val density = appearance.style.pageDensity(LocalDensity.current)
            CompositionLocalProvider(LocalAppearance provides appearance, LocalDensity provides density) {
                kit.Theme(dark, appearance.accent) {
                    CompositionLocalProvider(LocalPalette provides kit.palette) {
                        if (name == null) CrashHistory(kit, ::finish)
                        else CrashDetails(kit, name, ::finish)
                    }
                }
            }
        }
        if (supportsWideGamutSurface) configureWideGamutSurface()
    }
}

@Composable
private fun CrashHistory(kit: UiKit, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf(emptyList<File>()) }
    var revision by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    var clear by remember { mutableStateOf(false) }
    LaunchedEffect(revision) {
        busy = true
        context.reportAction { files = withContext(Dispatchers.IO) { CrashReports.reports(context) } }
        busy = false
    }
    kit.Frame(stringResource(R.string.crash_reports), back, action = {
        DiagnosticToolbarRefresh(kit, busy) { revision++ }
    }, bottom = {}) { padding ->
        kit.PageColumn(padding) {
            AnimatedContent(files, label = "reportHistory", transitionSpec = {
                (fadeIn(tween(175)) + slideInVertically(tween(230)) { it / 28 }) togetherWith fadeOut(tween(115))
            }) { list ->
                Column {
                    if (list.isEmpty()) {
                        kit.Group(null, listOf<Slot>({
                            kit.Item(stringResource(if (busy) R.string.diagnostics_loading else R.string.crash_no_report))
                        }))
                    } else {
                        kit.Group(null, list.map<File, Slot> { file -> {
                            val stamp = file.name.substringBefore('-').toLongOrNull() ?: file.lastModified()
                            val id = file.name.substringAfter('-').substringBefore('-').substringBefore('.')
                            val label = if (file.name.endsWith("-demo.txt")) stringResource(R.string.crash_demo) + " · " else ""
                            kit.Item(
                                title = DateFormat.getDateTimeInstance().format(Date(stamp)),
                                summary = label + id, enabled = !clear,
                                onClick = { context.viewCrashReport(file.name) },
                                trailing = { kit.Chevron() },
                            )
                        } })
                        kit.Group(null, listOf<Slot>({
                            kit.Item(stringResource(R.string.crash_delete_reports), enabled = !busy, onClick = { clear = true })
                        }))
                    }
                }
            }
        }
    }
    kit.Dialog(if (!clear) null else DialogSpec(
        title = stringResource(R.string.crash_delete_reports),
        summary = stringResource(R.string.crash_delete_confirm),
        cancel = stringResource(R.string.cancel),
        accept = stringResource(R.string.confirm),
        dismiss = { clear = false },
        confirm = {
            if (clear && !busy) {
                clear = false
                busy = true
                val selected = files
                scope.launch {
                    context.reportAction {
                        withContext(Dispatchers.IO) {
                            check(selected.count { it.exists() && !it.delete() } == 0)
                        }
                    }
                    revision++
                }
            }
        },
    ))
}

private fun Context.readReport(name: String): String = CrashReports.reports(this)
    .firstOrNull { it.name == name }?.let(CrashReports::details).orEmpty()

@Composable
private fun CrashDetails(kit: UiKit, name: String, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.crash_report)
    var report by remember(name) { mutableStateOf<String?>(null) }
    var sections by remember(name) { mutableStateOf<List<CrashSection>?>(null) }
    LaunchedEffect(name) {
        context.reportAction {
            val (text, cards) = withContext(Dispatchers.IO) {
                val text = context.readReport(name)
                text to CrashText.sections(text)
            }
            report = text
            sections = cards
        }
        if (sections == null) sections = emptyList()
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            context.reportAction {
                val text = report
                withContext(Dispatchers.IO) {
                    // A system picker can outlive the Activity and return before the detail view loads.
                    val data = text ?: context.readReport(name)
                    check(data.isNotEmpty())
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt"))
                        .bufferedWriter().use { it.write(data) }
                }
            }
        }
    }
    kit.Frame(title, back, action = {}, bottom = {}) { padding ->
        kit.PageColumn(padding) {
            AnimatedContent(sections, label = "reportCards", transitionSpec = {
                (fadeIn(tween(180)) + slideInVertically(tween(240)) { minOf(it / 16, 48) }) togetherWith
                    fadeOut(tween(100))
            }) { cards ->
                Column {
                    if (cards.isNullOrEmpty()) {
                        kit.Group(null, listOf<Slot>({
                            kit.Item(stringResource(if (cards == null) R.string.diagnostics_loading else R.string.crash_no_report))
                        }))
                    } else {
                        cards.forEach { section ->
                            key(section.kind) { ReportCard(kit, section) }
                        }
                    }
                    kit.Group(null, listOf<Slot>(
                        {
                            kit.Item(stringResource(R.string.crash_copy), enabled = !report.isNullOrEmpty(), onClick = {
                                context.reportAction {
                                    val clip = ClipData.newPlainText(title, report.orEmpty())
                                    clip.description.extras = PersistableBundle().apply {
                                        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                                    }
                                    checkNotNull(context.getSystemService(ClipboardManager::class.java)).setPrimaryClip(clip)
                                }
                            })
                        },
                        {
                            kit.Item(stringResource(R.string.crash_export), enabled = !report.isNullOrEmpty(), onClick = {
                                context.reportAction { export.launch("OruviaX-${name.substringBeforeLast('.')}.txt") }
                            })
                        },
                        {
                            kit.Item(stringResource(R.string.crash_restart), onClick = {
                                context.reportAction {
                                    context.startActivity(Intent(context, MainActivity::class.java)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                                    back()
                                }
                            })
                        },
                    ))
                }
            }
        }
    }
}
