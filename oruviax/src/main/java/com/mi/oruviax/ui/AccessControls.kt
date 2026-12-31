package com.mi.oruviax.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mi.oruviax.R
import com.mi.oruviax.access.AccessSnapshot
import com.mi.oruviax.access.FrameworkState
import com.mi.oruviax.access.RootState
import com.mi.oruviax.access.deviceAccess

internal data class AccessControls(
    val status: AccessSnapshot,
    val rootLabel: String,
    val frameworkLabel: String,
    val frameworkDetail: String,
    val showRoot: () -> Unit,
    val showFramework: () -> Unit,
)

private enum class AccessDialog { Root, Framework }

private fun String.knownValue() = trim().takeUnless { it.isBlank() || it.equals("unknown", true) }

internal fun FrameworkState.Connected.versionWithBuild(): String? {
    val value = version.knownValue()
    val build = versionCode?.takeIf { it > 0 } ?: return value
    if (value == null) return build.toString()
    return if (value == build.toString() || value.endsWith("($build)")) value else "$value ($build)"
}

internal val LocalAccess = staticCompositionLocalOf { deviceAccess }

@Composable
internal fun accessControls(kit: UiKit): AccessControls {
    val access = LocalAccess.current
    val status by access.snapshot.collectAsStateWithLifecycle()
    LifecycleResumeEffect(access) {
        access.refreshFramework()
        onPauseOrDispose {}
    }
    var dialog by remember { mutableStateOf<AccessDialog?>(null) }
    val dismiss = { dialog = null }
    val root = stringResource(when (status.root) {
        RootState.Unchecked -> R.string.access_root_unchecked
        RootState.Checking -> R.string.lsp_status_checking
        RootState.Granted -> R.string.home_status_root_granted
        RootState.Denied -> R.string.access_root_denied
        RootState.Unavailable -> R.string.access_root_unavailable
        RootState.TimedOut -> R.string.access_root_timeout
        RootState.Unknown -> R.string.access_root_unknown
    })
    val framework = status.framework
    val label = when (framework) {
        FrameworkState.Checking -> stringResource(R.string.lsp_status_checking)
        FrameworkState.Unbound -> stringResource(R.string.access_lsp_unbound)
        FrameworkState.Unknown -> stringResource(R.string.lsp_status_unknown)
        is FrameworkState.Incompatible -> stringResource(R.string.access_lsp_old) + " · API ${framework.api}"
        is FrameworkState.Connected -> stringResource(R.string.access_lsp_connected, framework.api)
    }
    val detail = if (framework is FrameworkState.Connected) {
        framework.versionWithBuild()?.let { version ->
            stringResource(R.string.access_lsp_detail, framework.name.knownValue().orEmpty(), version, framework.api)
                .trimStart()
        } ?: label
    } else label
    kit.Dialog(when (dialog) {
        null -> null
        AccessDialog.Root -> DialogSpec(
            title = stringResource(R.string.access_root_check),
            summary = stringResource(R.string.intro_root_summary),
            cancel = stringResource(R.string.cancel),
            accept = stringResource(if (status.root == RootState.Granted) R.string.access_recheck else R.string.access_verify),
            dismiss = dismiss,
            confirm = {
                dismiss()
                access.verifyRoot()
            },
        )
        AccessDialog.Framework -> {
            val explanation = if (framework is FrameworkState.Connected || framework is FrameworkState.Incompatible)
                R.string.access_lsp_explain else R.string.intro_lsp_summary
            DialogSpec(
                title = stringResource(R.string.intro_lsp_title),
                summary = detail + "\n\n" + stringResource(explanation),
                cancel = stringResource(R.string.cancel),
                accept = stringResource(R.string.access_refresh),
                dismiss = dismiss,
                confirm = {
                    dismiss()
                    access.refreshFramework()
                },
            )
        }
    })
    return AccessControls(status, root, label, detail,
        showRoot = { if (status.root != RootState.Checking) dialog = AccessDialog.Root },
        showFramework = { dialog = AccessDialog.Framework })
}
