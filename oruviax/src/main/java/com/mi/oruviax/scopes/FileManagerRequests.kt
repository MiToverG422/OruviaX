package com.mi.oruviax.scopes

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.UserHandle
import com.mi.oruviax.launcher.icons.method
import com.mi.oruviax.launcher.icons.slot

private val browserActions = setOf(
    "oplus.intent.action.filemanager.FILE_APK_VIEW", "oppo.intent.action.FILE_COMPRESS_VIEW",
    "oplus.intent.action.filemanager.FILE_DOCUMENT_VIEW", "oplus.intent.action.filemanager.FILE_MEDIA_VIEW",
    "oplus.intent.action.filemanager.BROWSER_FILE",
)
private val directoryTypes = setOf("resource/folder", "vnd.android.document/directory")

private fun Intent.innerPicker(): Intent? =
    getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)?.takeIf { filePickerAction(it.action) && it.selector == null }

private fun Intent.isFilesRequest(): Boolean {
    if (selector != null) return false
    val target = component?.packageName ?: `package`
    if (target != null && !stockFilePackage(target)) return false
    return when (action) {
        Intent.ACTION_CHOOSER -> innerPicker()?.isFilesRequest() == true
        Intent.ACTION_MAIN, null -> stockFilePackage(target) || hasCategory(Intent.CATEGORY_APP_FILES)
        Intent.ACTION_VIEW -> type in directoryTypes
        else -> filePickerAction(action) || action in browserActions
    }
}

@Suppress("DEPRECATION")
private fun PackageManager.toMt(intent: Intent, mime: String?, caller: String?): Intent? {
    val target = intent.component?.packageName ?: intent.`package`
    if (target != null && target == caller) return null
    if (intent.action == Intent.ACTION_CHOOSER) {
        val original = intent.innerPicker() ?: return null
        val picker = toMt(original, original.type, caller) ?: return null
        // Retain every other chooser target, exclusion, result callback and URI grant.
        return Intent(intent).putExtra(Intent.EXTRA_INTENT, picker)
    }
    if (intent.action == Intent.ACTION_MAIN || intent.action == null) {
        val explicit = intent.component
        if (!intent.hasCategory(Intent.CATEGORY_APP_FILES) && (explicit == null ||
            listOf(Intent.CATEGORY_INFO, Intent.CATEGORY_LAUNCHER).none { category ->
                val launch = Intent(Intent.ACTION_MAIN).addCategory(category).setPackage(explicit.packageName)
                queryIntentActivities(launch, 0).any { it.activityInfo?.let { info ->
                    info.name == explicit.className || info.targetActivity == explicit.className
                } == true }
            })) return null
    } else {
        val probe = Intent(intent).apply {
            component = null
            setPackage(MT_FILES)
            if (type == null && mime != null) setDataAndType(data, mime)
        }
        val handler = queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY).firstOrNull {
            it.activityInfo?.let { info -> info.packageName == MT_FILES && info.availablePicker() } == true
        }?.activityInfo
        if (handler != null) return probe.setComponent(ComponentName(MT_FILES, handler.name))
        if (intent.action !in browserActions) return null
    }
    val launch = getLaunchIntentForPackage(MT_FILES) ?: return null
    val entry = launch.component ?: return null
    if (!getActivityInfo(entry, 0).availablePicker()) return null
    // A vendor browse action that MT does not declare opens the app normally. Do not
    // forward the originating file, extras, ClipData or permission grant flags.
    return launch.addFlags(intent.flags and (Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
}

internal fun AppHost.mtRequests() {
    val starter = require("com.android.server.wm.ActivityStarter")
    val request = require(starter.name + "\$Request")
    val supervisor = require("com.android.server.wm.ActivityTaskSupervisor")
    val resolve = checkNotNull(request.declares("resolveActivity", UNIT, supervisor))
    val execute = checkNotNull(starter.declares("execute", INT))
    val current = starter.slot("mRequest")
    val service = starter.slot("mService")
    val supervisorService = supervisor.slot("mService")
    val serviceContext = service.type.slot("mContext")
    val intent = request.slot("intent")
    val user = request.slot("userId")
    val mime = request.slot("resolvedType")
    val caller = request.slot("callingPackage")
    val activity = request.slot("activityInfo")
    val resolved = request.slot("resolveInfo")
    val grants = request.slot("intentGrants")
    val asUser = checkNotNull(Context::class.java.method("createContextAsUser", UserHandle::class.java, INT))

    fun select(value: Any, host: Any) {
        val original = intent.get(value) as? Intent ?: return
        if (!original.isFilesRequest()) return
        val callingPackage = caller.get(value) as? String
        if (callingPackage == MT_FILES) return
        val profile = user.getInt(value)
        if (profile !in 0..21_474) return
        val context = serviceContext.get(host) as Context
        val identity = Binder.clearCallingIdentity()
        val replacement = try {
            val forUser = asUser.invoke(context, UserHandle.getUserHandleForUid(profile * 100_000), 0) as Context
            forUser.packageManager.toMt(original, mime.get(value) as? String, callingPackage)
        } finally {
            Binder.restoreCallingIdentity(identity)
        } ?: return
        // The normal ActivityStarter pipeline resolves the new target and rechecks URI
        // permissions in the original caller's identity, including pre-resolved launches.
        intent.set(value, replacement)
        mime.set(value, replacement.type)
        activity.set(value, null)
        resolved.set(value, null)
        grants.set(value, null)
    }
    guarded(resolve, Option.MtManager) { call ->
        bind("resolve file request") {
            val value = call.thisObject ?: return@bind
            supervisorService.get(call.getArg(0))?.let { select(value, it) }
        }
        call.proceed()
    }
    guarded(execute, Option.MtManager) { call ->
        bind("select file manager") {
            val value = current.get(call.thisObject)
            if (value != null && activity.get(value) != null) service.get(call.thisObject)?.let { select(value, it) }
        }
        call.proceed()
    }
    deoptimize(execute)
}
