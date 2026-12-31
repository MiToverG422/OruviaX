package com.mi.oruviax.diagnostics

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.mi.oruviax.R
import com.mi.oruviax.ui.DialogSpec
import com.mi.oruviax.ui.Slot
import com.mi.oruviax.ui.UiKit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal inline fun Context.reportAction(action: () -> Unit) {
    try {
        action()
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        Toast.makeText(this, R.string.crash_failed, Toast.LENGTH_SHORT).show()
    }
}

internal fun Context.viewCrashReport(name: String? = null) = startActivity(
    Intent(this, CrashHistoryActivity::class.java).putExtra(CrashReports.REPORT, name)
)

@Composable
internal fun CrashControls(kit: UiKit) {
    val context = LocalContext.current
    val prefs = remember(context) { CrashReports.preferences(context) }
    var confirm by remember { mutableStateOf(false) }
    var generating by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    @Composable
    fun toggle(key: String, title: Int, summary: Int) {
        var enabled by remember(prefs, key) { mutableStateOf(prefs.getBoolean(key, true)) }
        kit.SwitchItem(stringResource(title), enabled, stringResource(summary)) {
            enabled = it
            prefs.edit().putBoolean(key, it).apply()
        }
    }
    kit.Group(stringResource(R.string.crash_section), listOf<Slot>(
        { toggle(CrashReports.INTERCEPT, R.string.crash_intercept, R.string.crash_intercept_summary) },
        { toggle(CrashReports.COLLECT, R.string.crash_collect, R.string.crash_collect_summary) },
        { kit.JumpItem(stringResource(R.string.crash_reports), "") { context.viewCrashReport() } },
        {
            kit.Item(
                stringResource(R.string.crash_demo),
                summary = stringResource(R.string.crash_demo_summary),
                enabled = !generating,
                onClick = {
                    if (!generating) {
                        generating = true
                        scope.launch {
                            try {
                                context.reportAction {
                                    val file = withContext(Dispatchers.IO) { CrashReports.demo(context) }
                                    context.viewCrashReport(file.name)
                                }
                            } finally {
                                generating = false
                            }
                        }
                    }
                },
            )
        },
        { kit.Item(stringResource(R.string.crash_test), onClick = { confirm = true }) },
    ))
    kit.Dialog(if (!confirm) null else DialogSpec(
        title = stringResource(R.string.crash_test),
        summary = stringResource(R.string.crash_test_confirm),
        cancel = stringResource(R.string.cancel),
        accept = stringResource(R.string.confirm),
        dismiss = { confirm = false },
        confirm = {
            if (confirm) {
                confirm = false
                Handler(Looper.getMainLooper()).post { throw IllegalStateException("OruviaX developer crash test") }
            }
        },
    ))
}
