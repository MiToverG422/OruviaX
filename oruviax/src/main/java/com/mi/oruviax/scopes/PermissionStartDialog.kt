package com.mi.oruviax.scopes

import android.app.Activity
import android.app.AppOpsManager
import android.content.Context
import android.content.ContextWrapper
import android.content.DialogInterface
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.UserHandle
import com.mi.oruviax.launcher.icons.method
import com.mi.oruviax.launcher.icons.methodsNamed
import java.lang.reflect.Method
import java.lang.reflect.Modifier

private const val CONFIRM = "com.oplusos.securitypermission.permission.ui.AppStartConfirmDialogActivity"
private const val PERMISSION_GROUPS = "com.oplusos.securitypermission.permission.PermissionGroupsActivity"
private const val ECM_FLAGS = "com.android.internal.hidden_from_bootclasspath.android.permission.flags.Flags"
private const val VERSION = "activity_start_confirm_version"
private const val SERVICE = "android.os.ISecurityPermissionService"
private const val MANAGER = "android.content.pm.OplusPermissionManager"
private const val OEM_MANAGER = "com.oplusos.securitypermission.permission.utils.OplusPermissionManager"

internal fun AppHost.permissionStartDialog() {
    group("app launch dialog layout", Option.PermissionOld) {
        val activity = require(CONFIRM)
        val create = activity.getDeclaredMethod("onCreate", Bundle::class.java)
        guarded(create, Option.PermissionOld) { call ->
            val owner = call.thisObject as? Activity
            owner?.intent?.let { owner.intent = Intent(it).putExtra(VERSION, 0) }
            call.proceed()
        }
        activity.declares("onNewIntent", UNIT, Intent::class.java)?.let { method ->
            guarded(method, Option.PermissionOld) { call ->
                val intent = call.getArg(0) as? Intent ?: return@guarded call.proceed()
                call.proceed(arrayOf(Intent(intent).putExtra(VERSION, 0)))
            }
        }
    }
    group("app launch remembered choice", Option.PermissionAlways) {
        installRememberedChoice()
    }
    group("restricted settings unlock", Option.PermissionUnlockRestricted) {
        installRestrictedSettingsUnlock()
    }
}

private fun AppHost.installRestrictedSettingsUnlock() {
    val activityClass = require(PERMISSION_GROUPS)
    val create = activityClass.getDeclaredMethod("onCreate", Bundle::class.java)
    val asUser = Context::class.java.method("createContextAsUser", UserHandle::class.java, INT)
    val flagsClass = type(ECM_FLAGS)
    val ecmFlag = flagsClass?.declares("enhancedConfirmationModeApisEnabled", BOOL)
    val setMode = AppOpsManager::class.java.method("setMode", INT, INT, TEXT, INT)
    val opRestrictedField = runCatching {
        AppOpsManager::class.java.getDeclaredField("OP_ACCESS_RESTRICTED_SETTINGS").apply { isAccessible = true }
    }.getOrNull()

    guarded(create, Option.PermissionUnlockRestricted) { call ->
        val activity = call.thisObject as? Activity
        val intent = activity?.intent
        val pkg = intent?.getStringExtra("packageName")?.takeIf { it.isNotBlank() }
            ?: intent?.getStringExtra("mPackageName")?.takeIf { it.isNotBlank() }
        if (activity != null && intent != null && pkg != null) {
            bind("unlock restricted settings") {
                @Suppress("DEPRECATION")
                val user = intent.getParcelableExtra<UserHandle>(Intent.EXTRA_USER)
                val targetContext = if (user != null && asUser != null) {
                    asUser.invoke(activity, user, 0) as Context
                } else {
                    activity
                }
                val ecmEnabled = ecmFlag != null && runCatching { ecmFlag.invoke(null) == true }.getOrDefault(false)
                if (ecmEnabled) {
                    val manager = targetContext.getSystemService("ecm_enhanced_confirmation") ?: return@bind
                    val cls = manager.javaClass
                    val isRestricted = cls.method("isRestricted", TEXT, TEXT)
                    val isClearAllowed = cls.method("isClearRestrictionAllowed", TEXT)
                    val setClearAllowed = cls.method("setClearRestrictionAllowed", TEXT)
                    val clearRestriction = cls.method("clearRestriction", TEXT) ?: return@bind
                    val restricted = isRestricted != null && (
                        isRestricted.invoke(manager, pkg, "android:bind_accessibility_service") == true ||
                            isRestricted.invoke(manager, pkg, "android:access_notifications") == true
                        )
                    val clearAllowed = isClearAllowed?.invoke(manager, pkg) == true
                    val opBlocked = runCatching {
                        val appOps = targetContext.getSystemService(AppOpsManager::class.java) ?: return@runCatching false
                        @Suppress("DEPRECATION")
                        val uid = targetContext.packageManager.getApplicationInfo(pkg, 0).uid
                        appOps.unsafeCheckOpNoThrow("android:access_restricted_settings", uid, pkg) != AppOpsManager.MODE_ALLOWED
                    }.getOrDefault(false)
                    if (!restricted && !clearAllowed && !opBlocked) return@bind
                    if (!clearAllowed) setClearAllowed?.invoke(manager, pkg)
                    clearRestriction.invoke(manager, pkg)
                } else {
                    val appOps = targetContext.getSystemService(AppOpsManager::class.java) ?: return@bind
                    @Suppress("DEPRECATION")
                    val uid = targetContext.packageManager.getApplicationInfo(pkg, 0).uid
                    val op = opRestrictedField?.getInt(null) ?: 119
                    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        appOps.unsafeCheckOpNoThrow("android:access_restricted_settings", uid, pkg)
                    } else {
                        @Suppress("DEPRECATION")
                        appOps.checkOpNoThrow("android:access_restricted_settings", uid, pkg)
                    }
                    if (mode == AppOpsManager.MODE_ALLOWED || mode == AppOpsManager.MODE_DEFAULT) return@bind
                    setMode?.invoke(appOps, op, uid, pkg, AppOpsManager.MODE_ALLOWED)
                }
            }
        }
        call.proceed()
    }
}

private fun AppHost.choiceButtons(): List<Method> = listOf(
    "com.coui.appcompat.dialog.COUIAlertDialogBuilder", "com.coui.appcompat.dialog.e", "fk",
).flatMap { name ->
    val owner = type(name) ?: return@flatMap emptyList()
    val context = runCatching { owner.getMethod("getContext") }.getOrNull()
    if (context == null || !Context::class.java.isAssignableFrom(context.returnType)) return@flatMap emptyList()
    owner.declaredMethods.filter {
        !Modifier.isStatic(it.modifiers) && !it.isBridge &&
            it.parameterTypes.contentEquals(arrayOf(INT, DialogInterface.OnClickListener::class.java, BOOL)) &&
            (name != "fk" || (it.name == "o" && it.returnType == UNIT))
    }
}

private fun AppHost.choiceWriters(): List<Method> = mapOf(
    MANAGER to "putActivityStartWhiteList", OEM_MANAGER to "putActivityStartWhiteList",
    "s9.d" to "d", "jb1" to "c",
).flatMap { (name, method) ->
    val owner = type(name) ?: return@flatMap emptyList()
    if (name != MANAGER && name != OEM_MANAGER && owner.declaredFields.none { it.type.name == SERVICE })
        return@flatMap emptyList()
    owner.methodsNamed(method).filter { it.parameterTypes.singleOrNull() == Bundle::class.java }
}

private fun Context.isStartConfirmation(): Boolean {
    if (packageName != Hosts.Permission) return false
    var context: Context = this
    repeat(12) {
        if (context.javaClass.name == CONFIRM) return true
        context = (context as? ContextWrapper)?.baseContext ?: return false
    }
    return false
}

/** Each explicit tap may only affect the single pair recorded by its own native listener. */
internal class ConfirmedStart {
    private var consumed = false
    fun accept(pair: List<String>?, expiring: Boolean, dismissed: Boolean): Boolean {
        if (consumed || !expiring || dismissed || pair?.size != 2 || pair.any { it.isBlank() }) return false
        consumed = true
        return true
    }
}

private fun AppHost.installRememberedChoice() {
    val buttons = choiceButtons()
    val writers = choiceWriters()
    check(buttons.isNotEmpty() && writers.isNotEmpty())
    val selected = ThreadLocal<ConfirmedStart>()
    fun available() = enabled(Option.PermissionAlways) && !enabled(Option.PermissionOld)

    // Resolve and attach the writer before changing any text in the confirmation window.
    // A normal 30-day click, a dismissal or an unrelated background write has no token.
    for (writer in writers) {
        guarded(writer, Option.PermissionAlways) { call ->
            val confirmation = selected.get() ?: return@guarded call.proceed()
            val record = call.getArg(0) as? Bundle ?: return@guarded call.proceed()
            if (!available() || !confirmation.accept(record.getStringArrayList("src_and_dst"),
                    record.containsKey("valid_time"), record.containsKey("ignored_activity"))) {
                return@guarded call.proceed()
            }
            call.proceed(arrayOf(Bundle(record).apply { remove("valid_time") }))
        }
        if (writer.declaringClass.classLoader === loader) bind("app launch choice writer callers") {
            callers(symbols.data(writer))
        }
    }
    for (button in buttons) {
        val getContext = button.declaringClass.getMethod("getContext")
        guarded(button, Option.PermissionAlways) { call ->
            if (!available()) return@guarded call.proceed()
            val context = getContext.invoke(call.thisObject) as? Context ?: return@guarded call.proceed()
            if (!context.isStartConfirmation()) return@guarded call.proceed()
            fun title(key: String) = context.resources.getIdentifier(key, "string", Hosts.Permission)
            val temporary = title("app_start_dialog_allow_30")
            if (temporary == 0 || call.getArg(0) != temporary) return@guarded call.proceed()
            val permanent = title("app_start_dialog_always_allow")
            val listener = call.getArg(1) as? DialogInterface.OnClickListener ?: return@guarded call.proceed()
            if (permanent == 0) return@guarded call.proceed()
            val onClick = DialogInterface.OnClickListener { dialog, which ->
                if (available()) selected.during(ConfirmedStart()) { listener.onClick(dialog, which) }
                else listener.onClick(dialog, which)
            }
            call.proceed(arrayOf(permanent, onClick, call.getArg(2)))
        }
        bind("app launch choice button callers") { callers(symbols.data(button)) }
    }
}
