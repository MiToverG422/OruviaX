package com.mi.oruviax.scopes

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.content.res.TypedArray
import android.os.Bundle
import com.mi.oruviax.launcher.icons.*
import java.lang.reflect.Modifier

private const val SHARE = "com.oplus.oshare."
private const val TIMEOUT = "oplus.action.oshare.switch.timeout"
private val duration = Regex("""\s*[（(][^（）()]*10[^（）()]*[）)]\s*$""")

internal fun AppHost.shareVisibility() {
    val receiver = require(SHARE + "device.TimeoutReceiver")
    check(BroadcastReceiver::class.java.isAssignableFrom(receiver))
    val receive = checkNotNull(receiver.declares("onReceive", UNIT, Context::class.java, Intent::class.java))
    around(receive) { call ->
        if (enabled(Option.Visible) && (call.getArg(1) as? Intent)?.action == TIMEOUT) null else call.proceed()
    }
    check(installed(receive))
    // These two UIs have independent timers. An absent inline panel must not disable Settings.
    bind("visibility in settings") { visibilityTimer("ui.ShareSettingsFragment", "d", "Y") }
    bind("visibility in quick panel") { visibilityTimer("OShareSysUiInlineViewService", "f", "R") }
    bind("visibility duration") {
        val ids = listOf("a0", "x", "R\$string").flatMap { owner ->
            val strings = type(SHARE + owner) ?: return@flatMap emptyList()
            listOf("reception_range_all", "os_low_range_all").mapNotNull { key ->
                strings.field(key)?.takeIf { it.type == INT && Modifier.isStatic(it.modifiers) }?.getInt(null)
            }
        }.filter { it != 0 }.toSet()
        check(ids.isNotEmpty())
        for (owner in listOf(Resources::class.java, TypedArray::class.java)) {
            for (method in owner.methodsNamed("getText", "getString").filter { it.parameterTypes.singleOrNull() == INT }) {
                around(method) { call ->
                    val result = call.proceed()
                    if (result !is CharSequence || !enabled(Option.Visible)) return@around result
                    val index = call.getArg(0) as Int
                    val array = call.thisObject as? TypedArray
                    val id = array?.getResourceId(index, 0) ?: index
                    if (id !in ids) return@around result
                    val resources = array?.resources ?: call.thisObject as Resources
                    if (resources.getResourcePackageName(id) != name) return@around result
                    val trimmed = duration.replace(result, "").trim()
                    if (trimmed.isBlank() || trimmed.length == result.length) result else trimmed
                }
            }
        }
    }
}

private fun AppHost.visibilityTimer(ownerName: String, suffix: String, clearName: String) {
    val owner = require(SHARE + ownerName)
    val runnable = require(owner.name + "$" + suffix)
    check(Runnable::class.java.isAssignableFrom(runnable))
    val parent = runnable.onlyField(owner)
    val callback = checkNotNull(runnable.declares("run", UNIT))
    val clear = owner.declares(clearName, UNIT)?.takeUnless { Modifier.isStatic(it.modifiers) }
    around(callback) { call ->
        if (!enabled(Option.Visible)) return@around call.proceed()
        if (clear != null) bind("clear visibility countdown") { clear.invoke(parent.get(call.thisObject)) }
        null
    }
}

private val pickerActions = mapOf(
    "android.provider.action.PICK_IMAGES" to "PhotoPickerActivity",
    Intent.ACTION_GET_CONTENT to "PhotoPickerGetContentActivity",
    "android.provider.action.USER_SELECT_IMAGES_FOR_APP" to "PhotoPickerUserSelectActivity"
)

internal fun AppHost.photoPicker() {
    val owner = listOf(name, Hosts.Picker).distinct().firstNotNullOf { type("$it.MainActivity") }
    check(Activity::class.java.isAssignableFrom(owner))
    val create = checkNotNull(owner.declares("onCreate", UNIT, Bundle::class.java))
    after(create) { call, _ ->
        val activity = call.thisObject as? Activity ?: return@after
        if (!enabled(Option.Picker) || activity.isFinishing || activity.isDestroyed) return@after
        val input = activity.intent ?: return@after
        val action = pickerActions[input.action] ?: return@after
        val providers = listOf("com.android.providers.media.module", "com.google.android.providers.media.module")
        for (pkg in if (name == Hosts.PickerAlt) providers.reversed() else providers) {
            val destination = ComponentName(pkg, "com.android.providers.media.photopicker.$action")
            val info = runCatching { activity.packageManager.getActivityInfo(destination, 0) }.getOrNull() ?: continue
            if (!info.enabled || !info.exported || !info.applicationInfo.enabled ||
                info.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM == 0) continue
            // Preserve MIME filters, maximum count, the caller and the native result grant.
            val request = Intent(input).apply {
                selector = null
                setPackage(pkg)
                setComponent(destination)
                addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT)
            }
            if (runCatching { activity.startActivity(request) }.isSuccess) {
                activity.finish()
                break
            }
        }
    }
}
