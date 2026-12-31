package com.mi.oruviax.diagnostics

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import com.mi.oruviax.ui.ExpandableBody
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.mi.oruviax.R
import com.mi.oruviax.ui.PageColumn
import com.mi.oruviax.ui.Slot
import com.mi.oruviax.ui.UiKit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val PROMOTED_NOTIFICATIONS = "android.permission.POST_PROMOTED_NOTIFICATIONS"

private data class AppPermission(
    val name: String,
    val label: String,
    val granted: Boolean?,
    val runtime: Boolean,
) {
    val actionable get() = runtime || name == Manifest.permission.REQUEST_INSTALL_PACKAGES ||
        name == Manifest.permission.POST_NOTIFICATIONS || name == PROMOTED_NOTIFICATIONS
}

private fun Context.declaredPermissions(): List<AppPermission> {
    val pm = packageManager
    val flags = PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
    val info = pm.getPackageInfo(packageName, flags)
    val notifications = getSystemService(NotificationManager::class.java)
    val labels = mutableMapOf<String, Context>()
    return info.requestedPermissions.orEmpty().mapIndexedNotNull { index, name ->
        if (name == PROMOTED_NOTIFICATIONS && Build.VERSION.SDK_INT < 36) return@mapIndexedNotNull null
        val permission = runCatching { pm.getPermissionInfo(name, 0) }.getOrNull()
        val granted = runCatching {
            when (name) {
                Manifest.permission.REQUEST_INSTALL_PACKAGES -> pm.canRequestPackageInstalls()
                Manifest.permission.POST_NOTIFICATIONS -> checkNotNull(notifications).areNotificationsEnabled() &&
                    checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED
                PROMOTED_NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= 36) {
                    checkNotNull(notifications).canPostPromotedNotifications()
                } else null
                else -> info.requestedPermissionsFlags?.getOrNull(index)?.let {
                    it and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0
                }
            }
        }.getOrNull()
        val label = permission?.let {
            it.nonLocalizedLabel?.toString() ?: runCatching {
                labels.getOrPut(it.packageName) {
                    createPackageContext(it.packageName, 0).createConfigurationContext(resources.configuration)
                }.getString(it.labelRes)
            }.getOrNull() ?: runCatching { it.loadLabel(pm).toString() }.getOrNull()
        }
        AppPermission(name, label ?: name.substringAfterLast('.'), granted,
            permission?.protection == PermissionInfo.PROTECTION_DANGEROUS)
    }
}

@Composable
internal fun PermissionPage(kit: UiKit, back: () -> Unit) {
    val context = LocalContext.current
    var revision by remember { mutableIntStateOf(0) }
    var permissions by remember { mutableStateOf(emptyList<AppPermission>()) }
    var busy by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { revision++ }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { revision++ }
    LaunchedEffect(context, LocalConfiguration.current, revision) {
        if (revision == 0) return@LaunchedEffect
        busy = true
        val result = withContext(Dispatchers.IO) { runCatching { context.declaredPermissions() } }
        failed = result.isFailure
        permissions = result.getOrNull().orEmpty()
        busy = false
    }

    fun settings(action: String = Settings.ACTION_APPLICATION_DETAILS_SETTINGS, notification: Boolean = false) {
        val pkg = Uri.fromParts("package", context.packageName, null)
        val intent = Intent(action).apply {
            if (notification) putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName) else data = pkg
        }
        runCatching { context.startActivity(intent) }.recoverCatching {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg))
        }.onFailure { Toast.makeText(context, R.string.dev_permission_error, Toast.LENGTH_SHORT).show() }
    }
    fun open(item: AppPermission) {
        when (item.name) {
            Manifest.permission.REQUEST_INSTALL_PACKAGES -> settings(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
            Manifest.permission.POST_NOTIFICATIONS -> settings(Settings.ACTION_APP_NOTIFICATION_SETTINGS, true)
            PROMOTED_NOTIFICATIONS -> settings("android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS", true)
            else -> if (item.runtime && item.granted == false) {
                runCatching { request.launch(item.name) }.onFailure { settings() }
            } else settings()
        }
    }

    val title = stringResource(R.string.dev_permissions)
    kit.Frame(title, back, action = {
        DiagnosticToolbarRefresh(kit, busy) { revision++ }
    }, bottom = {}) { padding ->
        kit.PageColumn(padding) {
            kit.Group(null, listOf<Slot>(
                {
                    val status = when {
                        busy && permissions.isEmpty() -> stringResource(R.string.diagnostics_loading)
                        failed -> stringResource(R.string.dev_permission_error)
                        else -> stringResource(R.string.dev_permission_count,
                            permissions.count { it.granted == true }, permissions.size)
                    }
                    Crossfade(status, animationSpec = tween(180), label = "permissionCount") { kit.Item(it) }
                },
                { kit.JumpItem(stringResource(R.string.dev_permission_settings), "") { settings() } },
                {
                    kit.JumpItem(stringResource(R.string.dev_notifications), "") {
                        settings(Settings.ACTION_APP_NOTIFICATION_SETTINGS, true)
                    }
                },
            ))
            ExpandableBody(permissions.isNotEmpty()) {
                kit.Group(null, permissions.map<AppPermission, Slot> { item -> {
                    val status = stringResource(when (item.granted) {
                        true -> R.string.dev_granted
                        false -> R.string.dev_denied
                        null -> R.string.home_info_unknown
                    })
                    kit.Item(
                        title = item.label,
                        summary = "$status\n${item.name}",
                        onClick = if (item.actionable) ({ open(item) }) else null,
                        trailing = { if (item.actionable) kit.Chevron() },
                    )
                } })
            }
        }
    }
}

private suspend fun writeDiagnosticBundle(context: Context, destination: Uri) = withContext(Dispatchers.IO) {
    val events = try {
        DiagnosticData.events(context).joinToString("\n") { it.line() }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        "unavailable"
    }
    val stream = checkNotNull(context.contentResolver.openOutputStream(destination, "wt"))
    ZipOutputStream(stream.buffered()).use { zip ->
        fun entry(path: String, value: String) {
            zip.putNextEntry(ZipEntry(path))
            zip.write(DiagnosticData.redact(value).toByteArray())
            zip.closeEntry()
        }
        entry("README.txt", "OruviaX · ${Instant.now()}\n" + context.getString(R.string.dev_bundle_notice))
        entry("environment.txt", DiagnosticData.environment(context))
        entry("framework.txt", frameworkSnapshot())
        entry("app-log.txt", DiagnosticData.recentLog())
        entry("configuration.json", ConfigTools.export(context))
        entry("hook-events.txt", events)
        CrashReports.reports(context).forEachIndexed { index, file ->
            entry("crashes/report-$index.txt", runCatching { CrashReports.details(file) }.getOrDefault("unavailable"))
        }
    }
}

@Composable
internal fun ExportPage(kit: UiKit, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableIntStateOf(0) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null && !busy) {
            busy = true
            message = 0
            scope.launch {
                try {
                    writeDiagnosticBundle(context.applicationContext, uri)
                    message = R.string.dev_bundle_done
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    message = R.string.dev_bundle_error
                } finally {
                    busy = false
                }
            }
        }
    }
    kit.Frame(stringResource(R.string.dev_bundle), back, action = {}, bottom = {}) { padding ->
        kit.PageColumn(padding) {
            kit.ContentCard { kit.NotesBody(stringResource(R.string.dev_bundle_notice), Modifier) }
            kit.Group(null, listOf<Slot>({
                kit.Item(
                    title = stringResource(if (busy) R.string.dev_bundle_busy else R.string.dev_export_zip),
                    summary = if (message == 0) null else stringResource(message),
                    enabled = !busy,
                    onClick = {
                        if (!busy) runCatching { export.launch("OruviaX-diagnostics-${System.currentTimeMillis()}.zip") }
                            .onFailure { message = R.string.dev_bundle_error }
                    },
                )
            }))
        }
    }
}
