package com.mi.oruviax.scopes

import android.app.Service
import android.app.job.JobParameters
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Message
import android.util.Log
import org.json.JSONObject
import java.lang.reflect.Modifier
import java.net.URI

private const val OTA = "com.oplus.ota."
private const val OPEX = "com.oplusos.sau.opex."
private const val CONTEXT = "android.content.Context"
private const val CHECK = "query_version_update"
private const val NO_NEW_VERSION = 2001

internal fun backgroundUpdateAction(action: String?, download: Boolean, night: Boolean): Boolean = when (action) {
    "oplus.intent.action.OTA_AUTO_DOWNLOAD", "oplus.intent.action.OTA_PUSH_AUTO_DOWNLOAD" -> download
    "oplus.intent.action.OTA_DELAY_AUTO_INSTALL" -> night
    else -> false
}

internal fun backgroundUpdateMessage(id: Int, automatic: Boolean, download: Boolean, night: Boolean): Boolean =
    when (id) {
        3001 -> download
        6001 -> night
        6002, 6003 -> automatic && night
        else -> false
    }

internal fun AppHost.updateOptions() {
    updateMenu()
    updaterSecurityOptions()
    val download = Option.NoAutoDownload
    val night = Option.NoOvernight
    group("automatic download preference", download) {
        val data = lookup("boolean", listOf(CONTEXT), "auto_download_network_type")
        constant(reflect(data), download, false)
        callers(data)
    }
    group("overnight preference", night) {
        val data = lookup("boolean", listOf(CONTEXT), "isNightUpdateEnabledByUserAndServer context null")
        constant(reflect(data), night, false)
        callers(data)
    }
    group("automatic download job", download) {
        constant(exact(OTA + "download.AutoDownloadJobService", "onStartJob", BOOL, JobParameters::class.java),
            download, false)
    }
    group("updater service", download, night) {
        val command = exact(OTA + "service.OTAService", "onStartCommand", INT, Intent::class.java, INT, INT)
        around(command) { call ->
            val action = (call.getArg(0) as? Intent)?.action
            if (backgroundUpdateAction(action, enabled(download), enabled(night))) Service.START_NOT_STICKY
            else call.proceed()
        }
        check(installed(command))
    }
    group("update messages", Option.StopVersions, download, night) {
        val worker = lookup("void", listOf("android.os.Message"),
            "MSG_OTA_START_INSTALL", "MSG_OTA_START_AUTO_DOWNLOAD , state = ")
        val method = reflect(worker)
        check(Handler::class.java.isAssignableFrom(method.declaringClass))
        around(method) { call ->
            val msg = call.getArg(0) as? Message ?: return@around call.proceed()
            val handler = call.thisObject as? Handler ?: return@around call.proceed()
            when {
                msg.what == 1004 && enabled(Option.StopVersions) &&
                    handler.sendEmptyMessage(NO_NEW_VERSION) -> null
                backgroundUpdateMessage(msg.what, msg.peekData()?.getBoolean("is_night_install") == true,
                    enabled(download), enabled(night)) -> null
                else -> call.proceed()
            }
        }
        check(installed(method))
        callers(worker)
    }
    group("system version checks", Option.StopVersions) {
        val query = lookup("void", emptyList(), "ota has shelfOTA version!", CHECK)
        val method = reflect(query)
        check(Runnable::class.java.isAssignableFrom(method.declaringClass))
        val fields = method.declaringClass.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }
        val handler = fields.single { Handler::class.java.isAssignableFrom(it.type) }.apply { isAccessible = true }
        val request = fields.single { it.type == TEXT && Modifier.isFinal(it.modifiers) }.apply { isAccessible = true }
        guarded(method, Option.StopVersions) { call ->
            val callback = handler.get(call.thisObject) as? Handler
            if (request.get(call.thisObject) == CHECK && callback?.sendEmptyMessage(NO_NEW_VERSION) == true)
                null else call.proceed()
        }
        callers(query)
    }
    group("system version response", Option.StopVersions) {
        val data = symbols.find("QueryOTAUpdateRunnableisDisableMajorvu value is true, abandon OSCrossUpgrade or AndroidCrossUpgrade")
            .single { it.returnTypeName == "int" && it.paramCount == 2 && it.paramTypeNames.last() == "java.lang.String" }
        val method = reflect(data)
        check(Runnable::class.java.isAssignableFrom(method.declaringClass))
        guarded(method, Option.StopVersions) { if (it.getArg(1) == CHECK) 5 else it.proceed() }
        callers(data)
    }
    fun dialog(key: Option, vararg anchors: String) {
        group("updater notice " + anchors.first(), key) {
            val data = lookup("void", listOf(CONTEXT), *anchors)
            val method = reflect(data)
            check(!Modifier.isStatic(method.modifiers))
            constant(method, key, null)
            callers(data, 2)
        }
    }
    dialog(Option.NoAutoPrompt, "dataType = ", "OTA_NoticeAlertDialog")
    dialog(Option.NoAutoPrompt, "Is manualDownloaded no need to showNoticeAutoInstallDialog.")
    dialog(Option.NoUpdatePrompt, "sellMode has disable showNotifyDownloadDialog")
    updateFiles()
}

// OPEX discovery can run independently via SAU or as part of a version query.
// Leave downloads, installation, signatures and the state of an active job intact.
private fun AppHost.updateFiles() {
    group("updater request body", Option.HideRoot, Option.HideBootloader, Option.StopFiles) {
        val builder = symbols.updaterRequestTarget()
        val method = reflect(builder)
        check(Modifier.isStatic(method.modifiers))
        around(method) { call ->
            val hideRoot = enabled(Option.HideRoot)
            val hideBootloader = enabled(Option.HideBootloader)
            val stopFiles = enabled(Option.StopFiles)
            val uri = call.getArg(1) as? URI
            val disableOpex = stopFiles && uri?.path == "/update/v6"
            if (!hideRoot && !hideBootloader && !disableOpex) return@around call.proceed()
            val source = call.getArg(0) as? JSONObject ?: return@around call.proceed()
            val copy = runCatching {
                val rewritten = rewriteUpdaterRequest(source.toString(), uri?.path, hideRoot, hideBootloader, stopFiles)
                    ?: return@runCatching null
                JSONObject(rewritten)
            }.onFailure {
                Log.w("OruviaX-Scope", "$name · updater request rewrite failed", it)
            }.getOrNull() ?: return@around call.proceed()
            call.proceed(call.args.toTypedArray().also { it[0] = copy })
        }
        check(installed(method))
        callers(builder, 2)
    }
    group("merged system file checks", Option.StopFiles) {
        val model = OTA + "db.PackageListInfo"
        val data = lookup(OTA + "opex.OpexPackageHelper\$OpexIdCompareResult", listOf(model, "java.lang.String"),
            "lastRecordOpexIdSet ", "opexPackage")
        val method = reflect(data)
        val noChange = checkNotNull(method.returnType.enumConstants).single { (it as Enum<*>).name == "IS_SAME_LIST" }
        constant(method, Option.StopFiles, noChange)
        callers(data)
    }
    group("system file information", Option.StopFiles) {
        val data = lookup("android.os.Bundle", listOf(CONTEXT, "java.lang.String"), "OpexRequest", "client is null.")
        filterFileStatus(reflect(data), 1)
        callers(data)
    }
}

private fun AppHost.filterFileStatus(method: java.lang.reflect.Method, index: Int) {
    guarded(method, Option.StopFiles) { call ->
        val original = call.proceed()
        if (call.getArg(index) != "getOpexUpdateInfo" || original !is Bundle ||
            !original.containsKey("opexStatus") || original.getInt("opexStatus") !in -1..0) original
        else Bundle(original).apply {
            putInt("opexStatus", -1)
            putString("opexExtraData", "{}")
        }
    }
}

internal fun AppHost.systemFileOptions() {
    group("system file discovery", Option.StopFiles) {
        val task = lookup("void", listOf(OPEX + "service.OpexWorkService", "int", "android.os.Bundle"),
            "can not handle this task: ")
        val method = reflect(task)
        check(Modifier.isStatic(method.modifiers))
        guarded(method, Option.StopFiles) { if (it.getArg(1) == 10) null else it.proceed() }
        callers(task, 2)
    }
    group("system file provider", Option.StopFiles) {
        filterFileStatus(exact(OPEX + "db.OpexProvider", "call", Bundle::class.java, TEXT, TEXT, Bundle::class.java), 0)
    }
}
