package com.mi.oruviax.scopes

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.FeatureInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.os.UserManager
import android.provider.Settings
import android.util.ArrayMap
import android.util.Log
import android.view.WindowManager
import com.highcapable.yukihookapi.hook.factory.preferences
import com.mi.oruviax.diagnostics.ConfigTools
import com.mi.oruviax.launcher.icons.LauncherHost
import com.mi.oruviax.launcher.icons.field
import com.mi.oruviax.launcher.icons.method
import com.mi.oruviax.launcher.icons.methodsNamed
import com.mi.oruviax.launcher.icons.slot
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val regionalServiceFlags = setOf("cn.google.services", "com.google.android.feature.services_updater")

internal object SystemRootDetectionRules {
    private const val HEIMDALL = "com.android.server.oplus.heimdall"
    const val SERVICE = "$HEIMDALL.HeimdallService"
    const val ROOT_SERVICE = "$HEIMDALL.service.RootService"
    const val DETECTOR = "$HEIMDALL.root.RootDetector"
    const val CALLBACK = "$HEIMDALL.root.ICheckRootCallback"

    fun isInstanceMethod(method: Method, returnType: Class<*>, vararg parameters: Class<*>): Boolean =
        !Modifier.isStatic(method.modifiers) && !Modifier.isAbstract(method.modifiers) &&
            method.returnType == returnType && method.parameterTypes.contentEquals(parameters)

    inline fun query(enabled: Boolean, original: () -> Any?): Any? =
        if (enabled) false else original()

    inline fun check(enabled: Boolean, reportStatus: (Boolean) -> Unit, original: () -> Any?): Any? {
        if (!enabled) return original()
        // Preserve completion semantics even though the actual probes are skipped.
        reportStatus(false)
        return null
    }
}

/** Only remove an application's window flag, not device-policy or sensitive-content protection. */
internal object ScreenCaptureRules {
    fun canOverride(enabled: Boolean, flags: Int, policyAllows: Boolean, sensitive: Boolean): Boolean =
        enabled && (flags and WindowManager.LayoutParams.FLAG_SECURE) != 0 && policyAllows && !sensitive
}

internal fun AppHost.maliciousAppIntercept() = group("malicious app-start intercept", Option.PermissionNoMalicious) {
    val owner = require("com.android.server.wm.OplusAppStartConfirmManager")
    val methods = owner.declaredMethods.filter {
        !it.isBridge && it.name == "checkMaliciousIntercept" && it.returnType.name == "android.util.Pair"
    }
    check(methods.isNotEmpty())
    for (method in methods) {
        // Returning null signals no malicious interception while keeping normal confirmation checks intact.
        constant(method, Option.PermissionNoMalicious, null)
        deoptimize(method)
    }
}

internal fun AppHost.systemRootDetection() = group("system root detection", Option.SystemBlockRoot) {
    val root = require(SystemRootDetectionRules.ROOT_SERVICE)
    val detector = require(SystemRootDetectionRules.DETECTOR)
    val callback = require(SystemRootDetectionRules.CALLBACK)
    val query = root.getDeclaredMethod("isRoot", TEXT)
    val checkMethod = detector.getDeclaredMethod("checkDeviceRootStatus", callback)
    val notify = callback.getDeclaredMethod("notifyRootStatus", BOOL).apply { isAccessible = true }
    check(SystemRootDetectionRules.isInstanceMethod(query, BOOL, TEXT))
    check(SystemRootDetectionRules.isInstanceMethod(checkMethod, UNIT, callback))
    check(callback.isInterface && notify.returnType == UNIT)

    // Older releases lack HeimdallService.isRootEnable; probe its contract instead of checking OS version.
    val facadeQuery = type(SystemRootDetectionRules.SERVICE)?.declaredMethods?.singleOrNull {
        !it.isBridge && it.name == "isRootEnable" && SystemRootDetectionRules.isInstanceMethod(it, BOOL)
    }
    for (target in listOfNotNull(query, facadeQuery)) {
        guarded(target, Option.SystemBlockRoot) { call ->
            SystemRootDetectionRules.query(true) { call.proceed() }
        }
        deoptimize(target)
    }
    guarded(checkMethod, Option.SystemBlockRoot) { call ->
        SystemRootDetectionRules.check(
            enabled = true,
            reportStatus = { rooted ->
                val receiver = call.getArg(0)
                if (receiver != null) runCatching { notify.invoke(receiver, rooted) }
                    .onFailure { Log.w("OruviaX-SystemRoot", "Unable to deliver not-rooted status", it) }
            },
            original = { call.proceed() },
        )
    }
    deoptimize(checkMethod)
}

internal fun AppHost.screenCaptureUnrestricted() = group("unrestricted screen capture", Option.ScreenCapture) {
    val window = require("com.android.server.wm.WindowState")
    val secure = window.getDeclaredMethod("isSecureLocked").apply { isAccessible = true }
    val attrs = window.slot("mAttrs")
    val user = window.slot("mShowUserId")
    val wmField = window.slot("mWmService")
    val ownerMethod = checkNotNull(window.method("getOwningPackage"))
    val uidMethod = checkNotNull(window.method("getOwningUid"))
    val tokenMethod = checkNotNull(window.method("getWindowToken"))

    val policy = require("android.app.admin.DevicePolicyCache")
    val getPolicy = policy.getDeclaredMethod("getInstance").apply { isAccessible = true }
    val allowed = policy.getDeclaredMethod("isScreenCaptureAllowed", INT).apply { isAccessible = true }

    // SensitiveContentPackages exists on Android 15+; keep older platforms compatible when absent.
    val sensitiveMethod = type("com.android.server.wm.SensitiveContentPackages")
        ?.declares("shouldBlockScreenCaptureForApp", BOOL, TEXT, INT, IBinder::class.java)
    val sensitiveField = if (sensitiveMethod != null) wmField.type.field("mSensitiveContentPackages") else null
    val loggedFailure = AtomicBoolean()

    guarded(secure, Option.ScreenCapture) { call ->
        val original = call.proceed()
        if (original != true) return@guarded original
        runCatching {
            val target = requireNotNull(call.thisObject)
            val flags = (attrs.get(target) as WindowManager.LayoutParams).flags
            if (flags and WindowManager.LayoutParams.FLAG_SECURE == 0) return@runCatching original
            val policyAllows = allowed.invoke(getPolicy.invoke(null), user.getInt(target)) == true
            val blocked = if (sensitiveMethod != null && sensitiveField != null) {
                val wm = requireNotNull(wmField.get(target))
                val packages = requireNotNull(sensitiveField.get(wm))
                sensitiveMethod.invoke(packages, ownerMethod.invoke(target), uidMethod.invoke(target), tokenMethod.invoke(target)) != false
            } else {
                false
            }
            if (ScreenCaptureRules.canOverride(true, flags, policyAllows, blocked)) false else original
        }.getOrElse {
            if (loggedFailure.compareAndSet(false, true)) {
                Log.w("OruviaX-Capture", "Keeping secure window policy after compatibility failure", it)
            }
            original
        }
    }
    deoptimize(secure)
}

internal fun AppHost.googleServiceFeatures() {
    group("Google services feature list", Option.GmsRegion) {
        type("com.android.server.SystemConfig")?.methodsNamed("getAvailableFeatures")
            ?.filter { it.parameterCount == 0 }?.forEach { method ->
                guarded(method, Option.GmsRegion) { chain ->
                    val original = chain.proceed()
                    if (original !is Map<*, *> || !method.returnType.isAssignableFrom(ArrayMap::class.java)) original
                    else ArrayMap<Any?, Any?>().apply {
                        original.forEach { (key, value) -> if (key !in regionalServiceFlags) put(key, value) }
                    }
                }
            }
        val owner = "com.android.server.pm.PackageManagerService"
        for (name in listOf(owner, "$owner\$IPackageManagerImpl")) {
            val manager = type(name) ?: continue
            manager.methodsNamed("hasSystemFeature").filter {
                it.returnType == BOOL && it.parameterTypes.firstOrNull() == TEXT
            }.forEach { method ->
                guarded(method, Option.GmsRegion) { chain ->
                    val result = chain.proceed()
                    if (chain.args.firstOrNull() in regionalServiceFlags) false else result
                }
            }
            manager.methodsNamed("getSystemAvailableFeatures").filter { it.parameterCount == 0 }.forEach { method ->
                guarded(method, Option.GmsRegion) { chain ->
                    val original = chain.proceed() ?: return@guarded null
                    runCatching {
                        fun keep(item: Any?) = (item as? FeatureInfo)?.name !in regionalServiceFlags
                        when (original) {
                            is Array<*> -> original.filterIsInstance<FeatureInfo>().filter(::keep).toTypedArray()
                            is List<*> -> original.filter(::keep)
                            else -> {
                                val items = original.javaClass.getMethod("getList").invoke(original) as List<*>
                                original.javaClass.getConstructor(List::class.java).newInstance(items.filter(::keep))
                            }
                        }.takeIf(method.returnType::isInstance) ?: original
                    }.getOrDefault(original)
                }
            }
        }
    }
}

private const val RESET_WINDOW = 5000L
private const val RESET_REQUEST = "permission_launch_reset_once"
private const val RESET_RESULT = "oruviax_permission_launch_result"
private var launchListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

// Only the module's own preferences can request a reset. Never replay a prior action on boot.
internal fun installLaunchReset(api: XposedInterface, loader: ClassLoader, file: SharedPreferences) {
    val host = LauncherHost(api, loader)
    host.bind("Remembered application launch choices") {
        val owner = host.require("com.android.server.am.OplusActivityStartController")
        val init = owner.declares("init", UNIT, Context::class.java) ?: return@bind
        val clear = owner.declares("onUserRemoved", UNIT, INT) ?: return@bind
        host.after(init) { call, _ ->
            val receiver = call.thisObject ?: return@after
            val context = call.args.firstOrNull() as? Context ?: return@after
            val handler = Handler((owner.field("mHandler")?.get(receiver) as? Handler)?.looper ?: Looper.getMainLooper())
            var last = file.getString(RESET_REQUEST, null)
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { source, key ->
                if (key != RESET_REQUEST) return@OnSharedPreferenceChangeListener
                handler.post {
                    val (id, target) = runCatching {
                        val raw = source.getString(RESET_REQUEST, null) ?: return@post
                        if (raw == last) return@post
                        last = raw
                        val fields = raw.split('|')
                        if (fields.size != 3 || !file.getBoolean(Option.PermissionAlways.key, false) ||
                            file.getBoolean(Option.PermissionOld.key, false)) return@post
                        val time = fields[1].toLongOrNull() ?: return@post
                        if (SystemClock.elapsedRealtime() - time !in 0L..RESET_WINDOW) return@post
                        UUID.fromString(fields.first()).toString() to fields[2]
                    }.getOrNull() ?: return@post
                    val success = runCatching {
                        val manager = context.getSystemService(UserManager::class.java)
                        val users = if (target == "all") {
                            val infos = UserManager::class.java.getMethod("getUsers").invoke(manager) as List<*>
                            infos.map { info -> checkNotNull(info).javaClass.getField("id").getInt(info) }
                        } else listOf(target.toInt())
                        check(users.isNotEmpty() && users.all { it >= 0 })
                        users.distinct().forEach { clear.invoke(receiver, it) }
                    }.isSuccess
                    runCatching { Settings.Global.putString(context.contentResolver, RESET_RESULT, "$id:$success") }
                }
            }
            launchListener?.let(file::unregisterOnSharedPreferenceChangeListener)
            launchListener = listener
            file.registerOnSharedPreferenceChangeListener(listener)
        }
    }
}

internal suspend fun clearLaunchRecords(context: Context, all: Boolean): Boolean = withContext(Dispatchers.IO) {
    val id = UUID.randomUUID().toString()
    val user = if (all) "all" else (context.applicationInfo.uid / 100000).toString()
    try {
        val sent = ConfigTools.locked {
            val file = context.preferences(APP_GROUP)
            file.isWritable && file.edit().putString(RESET_REQUEST, "$id|${SystemClock.elapsedRealtime()}|$user").commit()
        }
        if (!sent) return@withContext false
        repeat(((RESET_WINDOW + 1300) / 150).toInt()) {
            delay(150)
            when (Settings.Global.getString(context.contentResolver, RESET_RESULT)) {
                "$id:true" -> return@withContext true
                "$id:false" -> return@withContext false
            }
        }
        false
    } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
    catch (_: Exception) { false }
}
