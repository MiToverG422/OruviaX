package com.mi.oruviax.scopes

import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.provider.OpenableColumns
import android.util.Log
import com.mi.oruviax.launcher.icons.field
import com.mi.oruviax.launcher.icons.slot
import java.util.concurrent.atomic.AtomicBoolean

private const val INSTALLER_REDIRECT_TAG = "OruviaX-InstallerRedirect"
private val installerAppObserved = AtomicBoolean()

internal fun AppHost.installerSystemRouting() {
    group("installer activity routing", Option.InstallerRedirect) {
        val starter = require("com.android.server.wm.ActivityStarter")
        val requestField = starter.slot("mRequest")
        val execute = starter.getDeclaredMethod("execute").apply { isAccessible = true }
        around(execute) { call ->
            if (prefs.installer.enabled) {
                runCatching {
                    val request = requestField.get(call.thisObject) ?: return@runCatching
                    val requestType = request.javaClass
                    val intentField = requestType.slot("intent")
                    val original = intentField.get(request) as? Intent ?: return@runCatching
                    val resolvedType = requestType.slot("resolvedType")
                    val candidate = redirectInstallerIntent(
                        config = prefs.installer,
                        original = original,
                        resolvedType = resolvedType.get(request) as? String,
                    ) ?: return@runCatching
                    // Clear cached resolution so ActivityStarter resolves the replacement cleanly.
                    val activityInfo = requestType.slot("activityInfo")
                    val resolveInfo = requestType.slot("resolveInfo")
                    val intentGrants = requestType.field("intentGrants")
                    intentField.set(request, candidate)
                    resolvedType.set(request, candidate.type)
                    activityInfo.set(request, null)
                    resolveInfo.set(request, null)
                    intentGrants?.set(request, null)
                }.onFailure { Log.w(INSTALLER_REDIRECT_TAG, "System installer redirect skipped", it) }
            }
            call.proceed()
        }

        val policyClass = type("com.android.server.pm.OplusDefaultAppPolicyManager")
        policyClass?.declaredMethods?.filter {
            !it.isBridge && it.name == "isDefaultAppEnabled" && it.returnType == BOOL
        }?.forEach { method ->
            around(method) { call ->
                val cfg = prefs.installer
                if (cfg.enabled && cfg.removeDefaultPolicy) false else call.proceed()
            }
        }
    }
}

internal fun AppHost.installerAppRouting() {
    if (!prefs.installer.enabled) return
    if (!installerAppObserved.compareAndSet(false, true)) return
    group("calling-app installer routing", Option.InstallerRedirect) {
        val methods = Instrumentation::class.java.declaredMethods.filter {
            !it.isBridge && it.name == "execStartActivity" && Intent::class.java in it.parameterTypes
        }
        for (method in methods) {
            val intentIndex = method.parameterTypes.indexOf(Intent::class.java)
            around(method) { call ->
                val cfg = prefs.installer
                if (!cfg.enabled) return@around call.proceed()
                val candidate = runCatching {
                    val original = call.args.getOrNull(intentIndex) as? Intent ?: return@runCatching null
                    redirectInstallerIntent(
                        config = cfg,
                        original = original,
                        context = call.args.firstOrNull() as? Context,
                    )
                }.onFailure { Log.w(INSTALLER_REDIRECT_TAG, "App installer redirect skipped", it) }.getOrNull()
                if (candidate == null) {
                    call.proceed()
                } else {
                    val args = call.args.toTypedArray()
                    args[intentIndex] = candidate
                    call.proceed(args)
                }
            }
        }
    }
}

private fun redirectInstallerIntent(
    config: InstallerConfig,
    original: Intent,
    resolvedType: String? = null,
    context: Context? = null,
): Intent? {
    if (!config.enabled) return null
    val target = config.targetPackage
    if (target.isBlank() || !InstallerRoutingPolicy.validPackage(target) ||
        original.component?.packageName == target || original.`package` == target
    ) return null
    fun accepts(displayName: String? = null) = InstallerRoutingPolicy.shouldRedirect(
        action = original.action,
        type = original.type ?: resolvedType,
        uri = original.dataString,
        componentPackage = original.component?.packageName,
        uninstallEnabled = config.uninstall,
        sessionEnabled = config.session,
        systemInstaller = config.systemPackage,
        interceptSystem = config.interceptSystem,
        displayName = displayName,
    )
    if (!accepts()) {
        if (context == null || original.action != Intent.ACTION_VIEW || original.data?.scheme != "content" ||
            (original.component != null && (!config.interceptSystem || original.component?.packageName != config.systemPackage))
        ) return null
        val displayName = runCatching {
            context.contentResolver.query(original.data!!, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                val column = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (column >= 0 && it.moveToFirst()) it.getString(column) else null
            }
        }.getOrNull()
        if (!accepts(displayName)) return null
    }
    return Intent(original).apply {
        selector = null
        component = null
        `package` = target
        if (type == null && resolvedType != null) setDataAndType(data, resolvedType)
        if (action == InstallerRoutingPolicy.INSTALL) action = Intent.ACTION_VIEW
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (!InstallerRoutingPolicy.isUninstall(action)) addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
