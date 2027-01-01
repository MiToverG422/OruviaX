package com.mi.oruviax.scopes

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.Application
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Process
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.util.Log
import com.mi.oruviax.launcher.icons.field
import com.mi.oruviax.launcher.icons.method
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

private const val ASSIST_TAG = "OruviaX-Assistant"
private const val GOOGLE_ASSISTANT_APP_FEATURE = "com.android.systemui.google_assistant_supported"
private const val CONTEXTUAL_SEARCH_SYSTEM_FEATURE = "com.google.android.feature.CONTEXTUAL_SEARCH"
private const val BREENO_SPEECH_FEATURE = "oplus.software.speech_assist_for_breeno"
private const val LONG_PRESS_POWER_SHUTDOWN_FEATURE = "oplus.software.long_press_powerkey_shutdown"
private const val SHORT_PRESS_POWER_SHUTDOWN_FEATURE = "oplus.software.short_press_powerkey_shutdown"
private const val SECURE_ASSISTANT = "assistant"
private const val SECURE_VOICE_INTERACTION_SERVICE = "voice_interaction_service"
private const val SECURE_DISABLE_GOOGLE_ASSIST_POWER_WAKEUP = "disable_google_asssist_power_wakeup"
private const val SYSTEM_QUICK_TURN_ON_VOICE_ASSISTANT = "quick_turn_on_voice_assistant"
private const val SECURE_ASSISTANT_TUTORIAL_STARTED = "op_assist_started"
private const val SECURE_GESTURE_CIRCLE_TO_SEARCH_ENABLED = "circle_to_search_enable_navi"
private const val SECURE_GESTURE_CORNER_ASSISTANT_ENABLED = "circle_to_search_corner_assist_enable_navi"
private const val ASSISTANT_ROLE = "android.app.role.ASSISTANT"
private const val VOICE_INTERACTION_SERVICE_ACTION = "android.service.voice.VoiceInteractionService"
private const val BIND_VOICE_INTERACTION_PERMISSION = "android.permission.BIND_VOICE_INTERACTION"
private const val MSG_POWER_LONG_PRESS_FOR_SPEECH = 0x3F3
private const val INVOCATION_CORNER = 1
private const val INVOCATION_POWER = 6
private const val INVOCATION_CIRCLE = 8
private const val INVOCATION_CIRCLE_ALT = 1000
private const val SHOW_SOURCE_ASSIST_GESTURE = 4
private const val PERMISSION_GRANTED = 0

internal object OkGoogleHotwordRules {
    val allowedPermissions = setOf(
        "android.permission.MANAGE_VOICE_KEYPHRASES",
        "android.permission.MANAGE_SOUND_TRIGGER",
        "android.permission.CAPTURE_AUDIO_HOTWORD",
        "android.permission.MANAGE_HOTWORD_DETECTION",
    )

    fun isAllowedPermission(permission: String?): Boolean = permission in allowedPermissions
}

internal object AssistantRules {
    fun shouldInterceptInvocation(
        invocationType: Int,
        nativePower: Boolean,
        nativeCircle: Boolean,
        powerSettingEnabled: Boolean,
        circleSettingEnabled: Boolean,
        cornerSettingEnabled: Boolean,
    ): Boolean = when (invocationType) {
        INVOCATION_POWER -> nativePower && powerSettingEnabled
        INVOCATION_CORNER -> nativeCircle && cornerSettingEnabled
        INVOCATION_CIRCLE, INVOCATION_CIRCLE_ALT -> nativeCircle && circleSettingEnabled
        else -> false
    }

    fun powerChoiceFromSettings(internationalState: Int, domesticState: Int): Boolean = when (internationalState) {
        1 -> false
        0 -> true
        else -> domesticState != 0
    }
}

internal data class LauncherHiddenCircleTargets(
    val circleSupport: Method?,
    val hiddenSupport: Method?,
    val handleSupport: Method,
    val navigationClass: Class<*>,
    val navigationPredicates: List<Method>,
    val deoptClasses: List<Class<*>>,
)

internal object AssistantLauncherResolver {
    fun resolve(dex: DexKitBridge, loader: ClassLoader): LauncherHiddenCircleTargets? {
        val controller = runCatching {
            loader.loadClass("com.android.launcher3.circlesearch.OplusHideNavHandleController")
        }.getOrNull() ?: return null
        val instance = runCatching {
            loader.loadClass("${controller.name}\$INSTANCE")
        }.getOrNull() ?: return null
        val handleSupport = instance.declaredMethods.firstOrNull {
            !it.isBridge && it.name == "isSupportCircleToSearchHandle" &&
                it.returnType == BOOL && it.parameterCount == 0 && Modifier.isStatic(it.modifiers)
        } ?: return null

        val legacyFeatures = runCatching { loader.loadClass("com.android.common.config.FeatureOption") }.getOrNull()
        val circleFromLegacy = legacyFeatures?.declaredMethods?.firstOrNull {
            !it.isBridge && it.name == "isSupportCircleToSearch" && it.returnType == BOOL && it.parameterCount == 0
        }
        val hiddenFromLegacy = legacyFeatures?.declaredMethods?.firstOrNull {
            !it.isBridge && it.name == "isSupportCircleToSearchNavbarHidden" &&
                it.returnType == BOOL && it.parameterCount == 0
        }

        val handleData = dex.getMethodData(handleSupport)
        val hiddenFromDex = if (hiddenFromLegacy != null) null else {
            handleData?.invokes?.distinctBy { it.descriptor }?.singleOrNull {
                it.isMethod && Modifier.isStatic(it.modifiers) &&
                    it.returnTypeName == "boolean" && it.paramCount == 0 &&
                    it.className != instance.name
            }?.let { runCatching { it.getMethodInstance(loader) }.getOrNull() }
        }
        val circleFromDex = if (circleFromLegacy != null) null else {
            dex.findMethod { matcher { usingStrings("startCircleToSearch, type: ") } }.firstOrNull()
                ?.invokes?.distinctBy { it.descriptor }?.singleOrNull {
                    it.isMethod && Modifier.isStatic(it.modifiers) &&
                        it.returnTypeName == "boolean" && it.paramCount == 0
                }?.let { runCatching { it.getMethodInstance(loader) }.getOrNull() }
        }

        val navClass = runCatching { loader.loadClass("com.oplus.quickstep.navigation.a") }.getOrNull()
            ?: return null
        val navPredicates = handleData?.invokes?.distinctBy { it.descriptor }
            ?.filter {
                it.isMethod && !Modifier.isStatic(it.modifiers) &&
                    it.className == navClass.name && it.returnTypeName == "boolean" && it.paramCount == 0
            }
            ?.mapNotNull { runCatching { it.getMethodInstance(loader).apply { isAccessible = true } }.getOrNull() }
            .orEmpty()
            .ifEmpty {
                listOf("E", "w", "q").mapNotNull { name ->
                    runCatching {
                        navClass.getDeclaredMethod(name).takeIf {
                            it.returnType == BOOL && !Modifier.isStatic(it.modifiers)
                        }?.apply { isAccessible = true }
                    }.getOrNull()
                }
            }
        if (navPredicates.size < 3) return null

        val deoptClasses = listOfNotNull(
            controller,
            instance,
            runCatching { loader.loadClass("com.android.quickstep.inputconsumers.OplusCuiInputConsumer") }.getOrNull(),
            runCatching { loader.loadClass("com.android.quickstep.inputconsumers.OplusCuiInputConsumer\$Companion") }.getOrNull(),
            runCatching { loader.loadClass("com.android.quickstep.inputconsumers.a") }.getOrNull(),
            runCatching { loader.loadClass("com.android.quickstep.OplusBaseTouchInteractionService") }.getOrNull(),
        )
        return LauncherHiddenCircleTargets(
            circleSupport = circleFromLegacy ?: circleFromDex,
            hiddenSupport = hiddenFromLegacy ?: hiddenFromDex,
            handleSupport = handleSupport,
            navigationClass = navClass,
            navigationPredicates = navPredicates,
            deoptClasses = deoptClasses,
        )
    }
}

private val assistantHandler by lazy { Handler(Looper.getMainLooper()) }
private var assistantExecutor: ExecutorService? = null
private val assistantLaunchInProgress = AtomicBoolean(false)
private val nativeAssistantRouteDepth = ThreadLocal<Int>()
private val nativeAssistantRouteFrames = ThreadLocal<ArrayDeque<Boolean>>()
private val googleUidCache = ConcurrentHashMap<Int, Boolean>()

@Volatile private var assistantSystemContext: Context? = null
@Volatile private var assistantVimsStub: Any? = null
@Volatile private var assistantLastPowerChoice: Boolean? = null
@Volatile private var assistantPowerObserversRegistered = false
@Volatile private var assistantLastPowerInterceptAt = 0L
@Volatile private var assistantContextualSearchConfigId: Int? = null

internal fun AppHost.assistantSystem() {
    group(
        "assistant system routes",
        Option.AssistantNativePower,
        Option.AssistantNativeCircle,
        Option.AssistantPowerLegacy,
        Option.AssistantGestureLegacy,
    ) {
        hookSystemContextCapture()
        if (enabled(Option.AssistantNativeCircle) || enabled(Option.AssistantGestureLegacy)) {
            hookContextualSearchSystem()
        }
        if (enabled(Option.AssistantNativePower)) {
            hookNativeFeatureConfig(isSystem = true)
            hookInternationalPowerStrategy()
            hookNativePowerLongPress()
            hookVoiceInteractionRepair()
        } else {
            if (enabled(Option.AssistantNativeCircle)) {
                type("com.android.server.voiceinteraction.VoiceInteractionManagerService\$VoiceInteractionManagerServiceStub")
                    ?.let { hookSessionRecovery(it) }
            }
            if (enabled(Option.AssistantPowerLegacy)) {
                hookLegacyPowerLongPress()
                hookLegacyOriginalAssistantBlock()
            }
        }
    }

    group("ok google hotword system", Option.AssistantOkGoogle) {
        hookOkGoogleSystemPermissions()
    }
}

internal fun AppHost.assistantSystemUi() {
    group(
        "assistant systemui routes",
        Option.AssistantNativePower,
        Option.AssistantNativeCircle,
        Option.AssistantGestureLegacy,
    ) {
        hookSystemUiAttachRetry()
        installSystemUiRoutes(loader)
        if (enabled(Option.AssistantGestureLegacy) && !enabled(Option.AssistantNativeCircle)) {
            hookLegacyGestureBar(loader)
        }
    }
}

internal fun AppHost.assistantLauncher() {
    group("assistant launcher routes", Option.AssistantNativeCircle) {
        hookContextualSearchSystemFeature(isSystem = false)
        hookLauncherAssistantAvailability()

        val legacyFeatures = type("com.android.common.config.FeatureOption")
        if (legacyFeatures != null) {
            listOf("isSupportCircleToSearch", "isSupportGemini").forEach { name ->
                legacyFeatures.declaredMethods.filter { !it.isBridge && it.name == name }.forEach { method ->
                    guarded(method, Option.AssistantNativeCircle) { true }
                }
            }
        }

        val resolved = runCatching { AssistantLauncherResolver.resolve(symbols.dex, loader) }.getOrNull()
        if (resolved != null) {
            resolved.circleSupport?.let { method ->
                guarded(method, Option.AssistantNativeCircle) { true }
            }
            resolved.hiddenSupport?.let { method ->
                guarded(method, Option.AssistantNativeCircle) { true }
            }
            val holderField = resolved.navigationClass.field("u0")
            val holderGet = holderField?.type?.method("get")
            if (holderField != null && holderGet != null && Modifier.isStatic(holderField.modifiers)) {
                guarded(resolved.handleSupport, Option.AssistantNativeCircle) {
                    runCatching {
                        val nav = holderGet.invoke(holderField.get(null)) ?: return@runCatching false
                        resolved.navigationPredicates.all { it.invoke(nav) == true }
                    }.getOrDefault(false)
                }
            }
            resolved.deoptClasses.forEach { cls ->
                cls.declaredMethods.filter {
                    !it.isBridge && !Modifier.isNative(it.modifiers) && !Modifier.isAbstract(it.modifiers)
                }.forEach(::deoptimize)
            }
            Log.i(ASSIST_TAG, "Enabled launcher native Circle to Search and hidden-handle route")
        } else {
            hookLauncherFallbackCircleEntry()
        }
    }
}

internal fun AppHost.assistantSettings() {
    group("assistant settings routes", Option.AssistantNativePower, Option.AssistantNativeCircle) {
        if (enabled(Option.AssistantNativeCircle)) {
            hookContextualSearchSystemFeature(isSystem = false)
            type("com.oplus.settings.utils.CustomizeFeatureUtils")?.let { utils ->
                utils.declaredMethods.filter {
                    !it.isBridge && it.name in setOf("isSupportCircleToSearch", "isSupportCircleToSearchNavbarHidden")
                }.forEach { method ->
                    guarded(method, Option.AssistantNativeCircle) { true }
                }
            }
            type("com.oplus.settings.feature.navbar.NavigationBarSettingsFragment")?.let { fragment ->
                fragment.declaredMethods.filter {
                    !it.isBridge && !Modifier.isAbstract(it.modifiers) &&
                        (it.name.startsWith("needShow") || it.name.startsWith("lambda\$"))
                }.forEach(::deoptimize)
            }
        }
        hookNativeFeatureConfig(isSystem = false)
        type("com.oplus.settings.utils.FeatureUtils")?.declaredMethods
            ?.filter { !it.isBridge && it.name == "isSupportSpeechAssist" }
            ?.forEach { method ->
                around(method) { call ->
                    if (enabled(Option.AssistantNativePower) || enabled(Option.AssistantNativeCircle)) false
                    else call.proceed()
                }
            }
        if (enabled(Option.AssistantNativePower)) {
            hookSettingsPowerMenuDetails()
        }
    }
}

internal fun AppHost.assistantGoogleApp() {
    group("ok google app identity", Option.AssistantOkGoogle) {
        val apm = type("android.app.ApplicationPackageManager") ?: return@group
        apm.declaredMethods.filter { method ->
            !method.isBridge &&
                method.name in setOf("getApplicationInfo", "getPackageInfo") &&
                method.parameterTypes.firstOrNull() == TEXT &&
                (ApplicationInfo::class.java.isAssignableFrom(method.returnType) ||
                    PackageInfo::class.java.isAssignableFrom(method.returnType))
        }.forEach { method ->
            after(method) { call, result ->
                if (call.args.firstOrNull() != Hosts.GoogleApp) return@after
                when (result) {
                    is ApplicationInfo -> result.flags = result.flags or ApplicationInfo.FLAG_SYSTEM
                    is PackageInfo -> result.applicationInfo?.let { it.flags = it.flags or ApplicationInfo.FLAG_SYSTEM }
                }
            }
        }
    }

    group("google lens ai eligibility", Option.AssistantNativeCircle) {
        val create = type("ctwn")?.declaredMethods?.singleOrNull {
            !it.isBridge && it.name == "c" && it.returnType == BOOL && it.parameterCount == 0 && !Modifier.isStatic(it.modifiers)
        } ?: return@group
        val talk = type("dsky")?.declaredMethods?.singleOrNull {
            !it.isBridge && it.name == "f" && it.returnType == BOOL && it.parameterCount == 0 && !Modifier.isStatic(it.modifiers)
        } ?: return@group
        val callerSpec = listOf(
            "dvwm" to setOf("K", "V"),
            "dsky" to setOf("c", "e"),
            "dupk" to setOf("af"),
            "dwcj" to setOf("af"),
            "dwax" to setOf("accept"),
            "dwbp" to setOf("a"),
            "dwbs" to setOf("a"),
        )
        val callers = mutableListOf<Method>()
        for ((className, names) in callerSpec) {
            val owner = type(className) ?: return@group
            val matched = owner.declaredMethods.filter {
                !it.isBridge && it.name in names && !Modifier.isAbstract(it.modifiers) && !Modifier.isNative(it.modifiers)
            }
            if (!names.all { expected -> matched.any { it.name == expected } }) return@group
            callers += matched
        }
        guarded(create, Option.AssistantNativeCircle) { true }
        guarded(talk, Option.AssistantNativeCircle) { true }
        callers.forEach(::deoptimize)
    }
}

private fun AppHost.hookOkGoogleSystemPermissions() {
    val classes = listOf(
        "com.android.server.pm.permission.PermissionManagerService",
        "com.android.server.pm.permission.PermissionManagerServiceImpl",
        "com.android.server.pm.permission.PermissionManagerService\$PermissionCheckerService",
    )
    for (className in classes) {
        val owner = type(className) ?: continue
        owner.declaredMethods.filter { method ->
            !method.isBridge && method.returnType == INT &&
                method.name in setOf("checkPermission", "checkUidPermission") &&
                method.parameterTypes.any { it == TEXT }
        }.forEach { method ->
            around(method) { call ->
                val permission = call.args.filterIsInstance<String>()
                    .firstOrNull(OkGoogleHotwordRules::isAllowedPermission)
                    ?: return@around call.proceed()
                rememberAssistantContext(call.thisObject)
                val matchesGoogle = call.args.any { it == Hosts.GoogleApp } ||
                    call.args.any(::hasGooglePackageName) ||
                    call.args.filterIsInstance<Int>().any(::isGoogleUid)
                if (matchesGoogle) {
                    Log.d(ASSIST_TAG, "Allowed hotword permission check $permission for Google App")
                    PERMISSION_GRANTED
                } else {
                    call.proceed()
                }
            }
        }
    }
}

private fun AppHost.hookNativeFeatureConfig(isSystem: Boolean) {
    val classes = listOf(
        "com.oplus.content.OplusFeatureConfigManager",
        "com.android.server.content.OplusFeatureConfigManagerService",
    )
    for (className in classes) {
        val owner = type(className) ?: continue
        owner.declaredMethods.filter {
            !it.isBridge && it.name in setOf("hasFeature", "hasFeatureMap") &&
                it.returnType == BOOL && it.parameterTypes.firstOrNull() == TEXT
        }.forEach { method ->
            around(method) { call ->
                val feature = call.args.firstOrNull() as? String ?: return@around call.proceed()
                val suppressBreeno = enabled(Option.AssistantNativePower) ||
                    (name == Hosts.Settings && enabled(Option.AssistantNativeCircle))
                if (suppressBreeno && feature == BREENO_SPEECH_FEATURE) return@around false
                if (isSystem && enabled(Option.AssistantNativePower) && enabled(Option.AssistantPowerChord) &&
                    feature in setOf(LONG_PRESS_POWER_SHUTDOWN_FEATURE, SHORT_PRESS_POWER_SHUTDOWN_FEATURE)
                ) return@around false
                call.proceed()
            }
        }
    }
}

private fun AppHost.hookContextualSearchSystemFeature(isSystem: Boolean) {
    val classes = buildList {
        add("android.app.ApplicationPackageManager")
        if (isSystem) {
            add("com.android.server.pm.PackageManagerService")
            add("com.android.server.pm.PackageManagerService\$IPackageManagerImpl")
            add("com.android.server.pm.ComputerEngine")
        }
    }
    for (className in classes) {
        val owner = type(className) ?: continue
        owner.declaredMethods.filter {
            !it.isBridge && it.name == "hasSystemFeature" &&
                it.returnType == BOOL && it.parameterTypes.firstOrNull() == TEXT
        }.forEach { method ->
            around(method) { call ->
                if (enabled(Option.AssistantNativeCircle) &&
                    call.args.firstOrNull() == CONTEXTUAL_SEARCH_SYSTEM_FEATURE
                ) true else call.proceed()
            }
        }
    }
}

private fun AppHost.hookContextualSearchSystem() {
    if (enabled(Option.AssistantNativeCircle)) {
        hookContextualSearchSystemFeature(isSystem = true)
    }
    if (assistantContextualSearchConfigId == null) {
        assistantContextualSearchConfigId = runCatching {
            type("com.android.internal.R\$string")?.field("config_defaultContextualSearchPackageName")?.getInt(null)
        }.getOrNull()
    }
    type("com.android.server.SystemServer")?.method("deviceHasConfigString", Context::class.java, INT)?.let { method ->
        around(method) { call ->
            val anyCircle = enabled(Option.AssistantNativeCircle) || enabled(Option.AssistantGestureLegacy)
            if (anyCircle && call.args.getOrNull(1) == assistantContextualSearchConfigId) true else call.proceed()
        }
    }
    type("com.android.server.contextualsearch.ContextualSearchManagerService")?.let { service ->
        (listOf(service) + service.declaredClasses).forEach { cls ->
            cls.declaredMethods.filter { !it.isBridge && it.name == "getContextualSearchPackageName" }.forEach { method ->
                around(method) { call ->
                    if (enabled(Option.AssistantNativeCircle) || enabled(Option.AssistantGestureLegacy)) Hosts.GoogleApp
                    else call.proceed()
                }
            }
            cls.declaredMethods.filter { !it.isBridge && it.name == "enforcePermission" }.forEach { method ->
                around(method) { call ->
                    if ((enabled(Option.AssistantNativeCircle) || enabled(Option.AssistantGestureLegacy)) &&
                        isTrustedContextualSearchCaller()
                    ) null else call.proceed()
                }
            }
            cls.declaredMethods.filter { !it.isBridge && it.name == "startContextualSearch" }.forEach { method ->
                around(method) { call ->
                    if (!(enabled(Option.AssistantNativeCircle) || enabled(Option.AssistantGestureLegacy)) ||
                        !isTrustedContextualSearchCaller()
                    ) return@around call.proceed()
                    val identity = Binder.clearCallingIdentity()
                    try { call.proceed() } finally { Binder.restoreCallingIdentity(identity) }
                }
            }
        }
    }
}

private fun AppHost.hookSystemContextCapture() {
    val service = type("com.android.server.SystemService") ?: return
    service.declaredMethods.filter { !it.isBridge && it.name == "getContext" && it.parameterCount == 0 }.forEach { method ->
        after(method) { _, result ->
            val ctx = result as? Context ?: return@after
            if (assistantSystemContext == null) assistantSystemContext = ctx
        }
    }
}

private fun AppHost.hookInternationalPowerStrategy() {
    val strategy = type("com.android.server.policy.StrategyShutdown") ?: return
    val byPower = strategy.field("mShutdownByPowerEnabled")
    val byLongPress = strategy.field("mShutDownByLongPressPowerEnabled")
    strategy.declaredMethods.filter { !it.isBridge && it.name == "refreshShutdownStyle" }.forEach { method ->
        around(method) { call ->
            if (enabled(Option.AssistantNativePower) && enabled(Option.AssistantPowerChord)) {
                call.thisObject?.let { target ->
                    runCatching {
                        byPower?.setBoolean(target, false)
                        byLongPress?.setBoolean(target, false)
                    }
                }
            }
            call.proceed()
        }
    }
}

@Suppress("UNCHECKED_CAST")
private fun AppHost.hookNativePowerLongPress() {
    val pwm = type("com.android.server.policy.PhoneWindowManagerExtImpl") ?: return
    val breenoField = pwm.field("mSpeechAsssistForBreeno")
    val googleField = pwm.field("mhasGoogleAssistant")
    val userField = pwm.field("mCurrentUserId")
    val mapField = pwm.field("mSpeechEnabledMap")

    fun applyNativePowerConfig(source: Any, context: Context) {
        runCatching {
            breenoField?.set(source, false)
            googleField?.set(source, resolveDefaultAssistant(context) != null)
            val state = Settings.Secure.getInt(context.contentResolver, SECURE_DISABLE_GOOGLE_ASSIST_POWER_WAKEUP, -1)
            val userId = userField?.get(source) as? Int ?: 0
            (mapField?.get(source) as? MutableMap<Any?, Any?>)?.set(userId, state)
        }
    }

    pwm.declaredMethods.filter {
        !it.isBridge && it.name == "startSpeech" &&
            it.parameterTypes.contentEquals(arrayOf(INT, INT, java.lang.Long.TYPE))
    }.forEach { method ->
        around(method) { call ->
            if (enabled(Option.AssistantNativePower)) {
                val source = call.thisObject
                val ctx = findAssistantContext(source)
                if (source != null && ctx != null) applyNativePowerConfig(source, ctx)
            }
            call.proceed()
        }
    }
    pwm.declaredMethods.filter { !it.isBridge && it.name == "isSpeechDisabled" }.forEach { method ->
        around(method) { call ->
            if (!enabled(Option.AssistantNativePower)) return@around call.proceed()
            val ctx = findAssistantContext(call.thisObject) ?: assistantSystemContext ?: return@around call.proceed()
            !isPowerAssistantEnabled(ctx)
        }
    }
    pwm.declaredMethods.filter { !it.isBridge && it.name == "registerSettingsForOplusLocked" }.forEach { method ->
        after(method) { call, _ ->
            if (!enabled(Option.AssistantNativePower)) return@after
            val source = call.thisObject ?: return@after
            val ctx = findAssistantContext(source) ?: assistantSystemContext ?: return@after
            registerPowerSettingBridge(source, ctx, ::applyNativePowerConfig)
            applyNativePowerConfig(source, ctx)
        }
    }
}

private fun AppHost.registerPowerSettingBridge(
    source: Any,
    context: Context,
    applyConfig: (Any, Context) -> Unit,
) {
    if (assistantPowerObserversRegistered) return
    synchronized(AssistantRules) {
        if (assistantPowerObserversRegistered) return
        assistantPowerObserversRegistered = true
        val resolver = context.contentResolver
        fun syncFromDomestic() {
            val domestic = Settings.System.getInt(resolver, SYSTEM_QUICK_TURN_ON_VOICE_ASSISTANT, 1)
            val assistantOn = domestic != 0
            val previous = assistantLastPowerChoice
            assistantLastPowerChoice = assistantOn
            val targetIntl = if (assistantOn) 0 else 1
            if (Settings.Secure.getInt(resolver, SECURE_DISABLE_GOOGLE_ASSIST_POWER_WAKEUP, -1) != targetIntl) {
                Settings.Secure.putInt(resolver, SECURE_DISABLE_GOOGLE_ASSIST_POWER_WAKEUP, targetIntl)
            }
            applyConfig(source, context)
            if (assistantOn && previous == false) {
                refreshLiveAssistantBinding(context, resolveCurrentUserId())
            }
        }
        fun syncFromInternational() {
            val intl = Settings.Secure.getInt(resolver, SECURE_DISABLE_GOOGLE_ASSIST_POWER_WAKEUP, -1)
            if (intl == -1) return
            val targetDomestic = if (intl == 1) 0 else 1
            if (Settings.System.getInt(resolver, SYSTEM_QUICK_TURN_ON_VOICE_ASSISTANT, 1) != targetDomestic) {
                Settings.System.putInt(resolver, SYSTEM_QUICK_TURN_ON_VOICE_ASSISTANT, targetDomestic)
            }
            applyConfig(source, context)
        }
        val domesticObserver = object : ContentObserver(assistantHandler) {
            override fun onChange(selfChange: Boolean) = syncFromDomestic()
        }
        val intlObserver = object : ContentObserver(assistantHandler) {
            override fun onChange(selfChange: Boolean) = syncFromInternational()
        }
        resolver.registerContentObserver(
            Settings.System.getUriFor(SYSTEM_QUICK_TURN_ON_VOICE_ASSISTANT),
            false,
            domesticObserver,
        )
        resolver.registerContentObserver(
            Settings.Secure.getUriFor(SECURE_DISABLE_GOOGLE_ASSIST_POWER_WAKEUP),
            false,
            intlObserver,
        )
        assistantLastPowerChoice = Settings.System.getInt(resolver, SYSTEM_QUICK_TURN_ON_VOICE_ASSISTANT, 1) != 0
        if (Settings.Secure.getInt(resolver, SECURE_DISABLE_GOOGLE_ASSIST_POWER_WAKEUP, -1) == -1) {
            syncFromDomestic()
        } else {
            syncFromInternational()
        }
    }
}

private fun AppHost.hookVoiceInteractionRepair() {
    val stubClass = type("com.android.server.voiceinteraction.VoiceInteractionManagerService\$VoiceInteractionManagerServiceStub")
        ?: return
    hookSessionRecovery(stubClass)
    stubClass.declaredMethods.filter { !it.isBridge && it.name == "systemRunning" }.forEach { method ->
        after(method) { call, _ ->
            assistantVimsStub = call.thisObject
            val ctx = assistantSystemContext ?: findAssistantContext(call.thisObject) ?: return@after
            val userId = resolveCurrentUserId()
            reconcileAssistantRoleState(ctx, userId)
            scheduleRoleReconciliation(ctx, userId)
        }
    }
    type("com.android.server.voiceinteraction.VoiceInteractionManagerService")?.declaredMethods
        ?.filter { !it.isBridge && it.name == "onUserUnlocking" }
        ?.forEach { method ->
            after(method) { call, _ ->
                val ctx = assistantSystemContext ?: findAssistantContext(call.thisObject) ?: return@after
                val userId = extractUserId(call.args.firstOrNull()) ?: resolveCurrentUserId()
                reconcileAssistantRoleState(ctx, userId)
                scheduleRoleReconciliation(ctx, userId)
            }
        }
    type("com.android.server.voiceinteraction.VoiceInteractionManagerService\$VoiceInteractionManagerServiceStub\$RoleObserver")
        ?.declaredMethods
        ?.filter { !it.isBridge && it.name == "onRoleHoldersChanged" }
        ?.forEach { method ->
            after(method) { call, _ ->
                if (call.args.firstOrNull() != ASSISTANT_ROLE) return@after
                val ctx = assistantSystemContext ?: findAssistantContext(call.thisObject) ?: return@after
                val userId = extractUserId(call.args.getOrNull(1)) ?: resolveCurrentUserId()
                reconcileAssistantRoleState(ctx, userId)
                scheduleRoleReconciliation(ctx, userId)
            }
        }
}

private fun AppHost.hookSessionRecovery(stubClass: Class<*>) {
    stubClass.declaredMethods.filter {
        !it.isBridge && it.name == "showSessionForActiveService" && it.parameterCount == 5
    }.forEach { method ->
        around(method) { call ->
            val stub = call.thisObject ?: return@around call.proceed()
            val args = call.args.toTypedArray()
            AssistantSessionRecovery.prepare(stub, method, args) { type ->
                when (type) {
                    INVOCATION_POWER -> enabled(Option.AssistantNativePower)
                    INVOCATION_CORNER -> enabled(Option.AssistantNativeCircle)
                    else -> false
                }
            }
            var error: Throwable? = null
            var result: Any? = null
            try {
                result = call.proceed(args)
            } catch (t: Throwable) {
                error = t
            }
            AssistantSessionRecovery.finishRequest(args[3], result == true, error)
            if (error != null) throw error
            result
        }
    }
    type("com.android.server.voiceinteraction.VoiceInteractionManagerServiceImpl")?.declaredMethods
        ?.filter { !it.isBridge && it.name == "showSessionLocked" }
        ?.forEach { method ->
            around(method) { call ->
                call.thisObject?.let { impl ->
                    AssistantSessionRecovery.prepareCornerSession(
                        impl,
                        call.args.firstOrNull() as? Bundle,
                        enabled(Option.AssistantNativeCircle),
                    )
                }
                call.proceed()
            }
        }
    listOf("hideCurrentSession", "hideSessionFromSession", "finish").forEach { name ->
        stubClass.declaredMethods.filter { !it.isBridge && it.name == name }.forEach { method ->
            around(method) { call ->
                if (name == "hideCurrentSession") {
                    AssistantSessionRecovery.cancel()
                } else {
                    call.thisObject?.let { AssistantSessionRecovery.cancelSession(it, call.args.firstOrNull()) }
                }
                call.proceed()
            }
        }
    }
}

private fun AppHost.scheduleRoleReconciliation(context: Context, userId: Int) {
    listOf(1_000L, 5_000L, 15_000L, 30_000L).forEach { delayMs ->
        assistantHandler.postDelayed({ reconcileAssistantRoleState(context, userId) }, delayMs)
    }
}

private fun AppHost.refreshLiveAssistantBinding(context: Context, userId: Int) {
    assistantHandler.post {
        reconcileAssistantRoleState(context, userId)
        val stub = assistantVimsStub ?: return@post
        runCatching { stub.javaClass.method("switchImplementationIfNeeded", BOOL)?.invoke(stub, true) }
    }
}

@Suppress("UNCHECKED_CAST")
private fun AppHost.reconcileAssistantRoleState(context: Context, userId: Int): Boolean {
    if (!enabled(Option.AssistantNativePower)) return false
    val token = Binder.clearCallingIdentity()
    return runCatching {
        val userHandleClass = Class.forName("android.os.UserHandle")
        val user = userHandleClass.getMethod("of", INT).invoke(null, userId)
        val userContext = Context::class.java.getMethod("createContextAsUser", userHandleClass, INT)
            .invoke(context, user, 0) as Context
        val roleManager = context.getSystemService(RoleManager::class.java) ?: return@runCatching false
        if (!roleManager.isRoleAvailable(ASSISTANT_ROLE)) return@runCatching false
        val holders = roleManager.javaClass.getMethod("getRoleHoldersAsUser", TEXT, userHandleClass)
            .invoke(roleManager, ASSISTANT_ROLE, user) as? List<String> ?: emptyList()
        val (targetAssist, targetVoice) = if (holders.isEmpty()) {
            "" to ""
        } else {
            resolveRoleAssistantState(userContext, holders.first()) ?: return@runCatching false
        }
        val resolver = userContext.contentResolver
        val oldAssist = Settings.Secure.getString(resolver, SECURE_ASSISTANT).orEmpty()
        val oldVoice = Settings.Secure.getString(resolver, SECURE_VOICE_INTERACTION_SERVICE).orEmpty()
        val okA = oldAssist == targetAssist || Settings.Secure.putString(resolver, SECURE_ASSISTANT, targetAssist)
        val okV = oldVoice == targetVoice || Settings.Secure.putString(resolver, SECURE_VOICE_INTERACTION_SERVICE, targetVoice)
        okA && okV
    }.also { Binder.restoreCallingIdentity(token) }.getOrDefault(false)
}

private fun resolveRoleAssistantState(userContext: Context, packageName: String): Pair<String, String>? {
    val pm = userContext.packageManager
    val services = pm.queryIntentServices(Intent(VOICE_INTERACTION_SERVICE_ACTION).setPackage(packageName), 0x000C0080)
    for (info in services) {
        val si = info.serviceInfo ?: continue
        if (si.permission != BIND_VOICE_INTERACTION_PERMISSION) continue
        val cap = inspectVoiceInteraction(pm, si) ?: continue
        if (!cap.first) continue
        val flat = if (cap.second) ComponentName(si.packageName, si.name).flattenToShortString() else ""
        return flat to flat
    }
    val activity = pm.queryIntentActivities(Intent(Intent.ACTION_ASSIST).setPackage(packageName), 0x000D0000)
        .firstOrNull()?.activityInfo ?: return null
    return ComponentName(activity.packageName, activity.name).flattenToShortString() to ""
}

private fun inspectVoiceInteraction(pm: PackageManager, serviceInfo: ServiceInfo): Pair<Boolean, Boolean>? = runCatching {
    val cls = Class.forName("android.service.voice.VoiceInteractionServiceInfo")
    val instance = cls.getConstructor(PackageManager::class.java, ServiceInfo::class.java).newInstance(pm, serviceInfo)
    val supportsAssist = cls.getMethod("getSupportsAssist").invoke(instance) == true
    val hasRecognition = cls.getMethod("getRecognitionService").invoke(instance) != null
    supportsAssist to hasRecognition
}.getOrNull()

private fun AppHost.hookSystemUiAttachRetry() {
    val attach = Application::class.java.method("attach", Context::class.java) ?: return
    after(attach) { call, _ ->
        val ctx = call.args.firstOrNull() as? Context ?: return@after
        if (assistantSystemContext == null) assistantSystemContext = ctx.applicationContext ?: ctx
        listOfNotNull(ctx.classLoader, call.thisObject?.javaClass?.classLoader).distinct().forEach { cl ->
            installSystemUiRoutes(cl)
            if (enabled(Option.AssistantGestureLegacy) && !enabled(Option.AssistantNativeCircle)) {
                hookLegacyGestureBar(cl)
            }
        }
    }
}

private fun AppHost.installSystemUiRoutes(targetLoader: ClassLoader) {
    fun load(name: String) = runCatching { targetLoader.loadClass(name) }.getOrNull()
    val nativePower = enabled(Option.AssistantNativePower)
    val nativeCircle = enabled(Option.AssistantNativeCircle)

    if (nativePower) {
        hookNativeFeatureConfig(isSystem = false)
        load("com.oplusos.systemui.common.feature.ShutdownFeatureOption")?.declaredMethods
            ?.filter { !it.isBridge && it.name == "isBreenoAsVoiceAssistant" }
            ?.forEach { guarded(it, Option.AssistantNativePower) { false } }
        load("com.oplus.coreapp.appfeature.AppFeatureProviderUtils")?.declaredMethods
            ?.filter {
                !it.isBridge && it.returnType == BOOL &&
                    it.name in setOf("getBoolean", "isFeatureSupport") &&
                    it.parameterTypes.any { p -> p == TEXT }
            }
            ?.forEach { method ->
                around(method) { call ->
                    if (enabled(Option.AssistantNativePower) && call.args.any { it == GOOGLE_ASSISTANT_APP_FEATURE }) true
                    else call.proceed()
                }
            }
        load("com.oplusos.systemui.common.feature.QSFeatureOption")?.let { qs ->
            setStaticBoolean(qs, "isGoogleAssistantSupport", true)
            qs.declaredMethods.filter { !it.isBridge && it.name == "loadAppFeature" }.forEach { method ->
                after(method) { _, _ ->
                    if (enabled(Option.AssistantNativePower)) setStaticBoolean(qs, "isGoogleAssistantSupport", true)
                }
            }
        }
        load("com.oplus.systemui.shutdown.observer.AssistSettingObserver")?.declaredMethods
            ?.filter { !it.isBridge && it.name == "onChange" }
            ?.forEach { guarded(it, Option.AssistantNativePower) { null } }
        load("com.oplus.systemui.shutdown.AssistManagerImpl")?.declaredConstructors?.forEach { ctor ->
            after(ctor) { call, _ ->
                if (!enabled(Option.AssistantNativePower)) return@after
                val ctx = call.args.firstOrNull() as? Context ?: findAssistantContext(call.thisObject) ?: return@after
                val resolver = ctx.contentResolver
                if (Settings.Secure.getString(resolver, SECURE_ASSISTANT_TUTORIAL_STARTED) == "0" &&
                    Settings.System.getInt(resolver, SYSTEM_QUICK_TURN_ON_VOICE_ASSISTANT, 1) != 0 &&
                    resolveDefaultAssistant(ctx) != null
                ) {
                    Settings.Secure.putInt(resolver, SECURE_ASSISTANT_TUTORIAL_STARTED, 1)
                }
            }
        }
    }

    if (nativeCircle) {
        hookContextualSearchSystemFeature(isSystem = false)
        val customize = load("com.oplusos.systemui.common.feature.CustomizeFeatureOption")
        val feature = load("com.oplusos.systemui.common.feature.FeatureOption")
        if (customize != null) setStaticBoolean(customize, "sIsSupportCircleToSearch", true)
        if (feature != null && customize != null) {
            feature.declaredMethods.filter { !it.isBridge && it.name == "init" }.forEach { method ->
                after(method) { _, _ ->
                    if (enabled(Option.AssistantNativeCircle)) setStaticBoolean(customize, "sIsSupportCircleToSearch", true)
                }
            }
        }
        listOf(
            "com.oplus.systemui.navigationbar.gesture.otherbusiness.SpeedChassistMainBusiness",
            "com.oplus.systemui.navigationbar.ocrscreen.OplusOcrScreenBusiness",
        ).mapNotNull(::load).forEach { business ->
            business.declaredMethods.filter { !it.isBridge && it.name == "onLongPressed" }.forEach { method ->
                around(method) { call ->
                    if (!enabled(Option.AssistantNativeCircle)) return@around call.proceed()
                    val ctx = findAssistantContext(call.thisObject) ?: assistantSystemContext
                    if (!isGestureCircleToSearchEnabled(ctx)) return@around call.proceed()
                    if (dispatchSystemUiNativeAssistant(targetLoader, INVOCATION_CIRCLE)) null else call.proceed()
                }
            }
        }
        load("com.android.systemui.navigationbar.otherbusiness.circlesearch.OplusCircleToSearchManagerEx")
            ?.declaredMethods?.filter { !it.isBridge && it.name == "interceptStartAssistInternal" }
            ?.forEach { method ->
                around(method) { call ->
                    if (!enabled(Option.AssistantNativeCircle)) return@around call.proceed()
                    val ctx = findAssistantContext(call.thisObject) ?: assistantSystemContext
                    if (!isGestureCircleToSearchEnabled(ctx)) return@around call.proceed()
                    val invocation = (call.args.firstOrNull() as? Bundle)?.getInt("invocation_type", 0) ?: 0
                    if (invocation != INVOCATION_CIRCLE && invocation != INVOCATION_CIRCLE_ALT) return@around call.proceed()
                    if (triggerCircleToSearchC17()) true else call.proceed()
                }
            }
    }

    if (nativePower || nativeCircle) {
        load("com.android.systemui.assist.AssistManager")?.declaredMethods
            ?.filter { !it.isBridge && it.name == "startAssist\$1" }
            ?.forEach { method ->
                around(method) { call ->
                    val invocation = (call.args.firstOrNull() as? Bundle)?.getInt("invocation_type", 0) ?: 0
                    val ctx = assistantSystemContext ?: findSystemContext()
                    val match = AssistantRules.shouldInterceptInvocation(
                        invocationType = invocation,
                        nativePower = enabled(Option.AssistantNativePower),
                        nativeCircle = enabled(Option.AssistantNativeCircle),
                        powerSettingEnabled = isPowerAssistantEnabled(ctx),
                        circleSettingEnabled = isGestureCircleToSearchEnabled(ctx),
                        cornerSettingEnabled = isGestureCornerAssistantEnabled(ctx),
                    )
                    val frames = nativeAssistantRouteFrames.get() ?: ArrayDeque<Boolean>().also(nativeAssistantRouteFrames::set)
                    frames.addLast(match)
                    if (match) nativeAssistantRouteDepth.set((nativeAssistantRouteDepth.get() ?: 0) + 1)
                    try {
                        call.proceed()
                    } finally {
                        val popped = frames.pollLast() ?: false
                        if (frames.isEmpty()) nativeAssistantRouteFrames.remove()
                        if (popped) {
                            val next = (nativeAssistantRouteDepth.get() ?: 1) - 1
                            if (next > 0) nativeAssistantRouteDepth.set(next) else nativeAssistantRouteDepth.remove()
                        }
                    }
                }
            }
        load("com.oplusos.systemui.common.feature.FeatureOption")?.declaredMethods
            ?.filter { !it.isBridge && it.name == "isExpRegion" }
            ?.forEach { method ->
                around(method) { call ->
                    if ((nativeAssistantRouteDepth.get() ?: 0) > 0) true else call.proceed()
                }
            }
    }
}

private fun AppHost.hookLegacyGestureBar(targetLoader: ClassLoader) {
    listOf(
        "com.oplus.systemui.navigationbar.ocrscreen.OplusOcrScreenBusiness",
        "com.oplus.systemui.navigationbar.gesture.otherbusiness.SpeedChassistMainBusiness",
    ).mapNotNull { runCatching { targetLoader.loadClass(it) }.getOrNull() }.forEach { cls ->
        cls.declaredMethods.filter { !it.isBridge && it.name == "onLongPressed" }.forEach { method ->
            around(method) { call ->
                if (!enabled(Option.AssistantGestureLegacy) || enabled(Option.AssistantNativeCircle)) {
                    return@around call.proceed()
                }
                findAssistantContext(call.thisObject)?.let(::performAssistantHaptic)
                if (triggerCircleToSearchC17()) null else call.proceed()
            }
        }
    }
}

private fun AppHost.hookLauncherAssistantAvailability() {
    val service = type("com.android.quickstep.TouchInteractionService") ?: return
    (listOf(service) + service.declaredClasses).flatMap { it.declaredMethods.toList() }
        .filter { !it.isBridge && it.name == "onAssistantAvailable" && it.parameterCount == 2 && it.parameterTypes[0] == BOOL }
        .forEach { method ->
            around(method) { call ->
                if (!enabled(Option.AssistantNativeCircle)) return@around call.proceed()
                val ctx = findAssistantContext(call.thisObject) ?: return@around call.proceed()
                if (!isGestureCornerAssistantEnabled(ctx) || resolveDefaultAssistant(ctx) == null) {
                    return@around call.proceed()
                }
                val args = call.args.toTypedArray()
                args[0] = true
                call.proceed(args)
            }
        }
}

private fun AppHost.hookLauncherFallbackCircleEntry() {
    val companion = type("com.android.quickstep.inputconsumers.OplusCuiInputConsumer\$Companion") ?: return
    companion.declaredMethods.filter {
        !it.isBridge && it.name == "e" && it.returnType == UNIT &&
            it.parameterCount == 2 && it.parameterTypes[0] == INT &&
            Context::class.java.isAssignableFrom(it.parameterTypes[1])
    }.forEach { method ->
        around(method) { call ->
            if (!enabled(Option.AssistantNativeCircle)) return@around call.proceed()
            val startType = call.args[0] as? Int ?: return@around call.proceed()
            val ctx = call.args[1] as? Context ?: return@around call.proceed()
            if (!isGestureCircleToSearchEnabled(ctx)) return@around call.proceed()
            val invocation = if (startType == 93) INVOCATION_CIRCLE else INVOCATION_CIRCLE_ALT
            runCatching {
                val proxyClass = loader.loadClass("com.android.quickstep.pb")
                val holder = proxyClass.getDeclaredField("T").apply { isAccessible = true }.get(null)
                val proxy = holder.javaClass.method("get", Context::class.java)?.invoke(holder, ctx)
                val bundle = Bundle().apply { putInt("invocation_type", invocation) }
                proxy?.javaClass?.method("startAssistant", Bundle::class.java)?.invoke(proxy, bundle)
            }
            null
        }
    }
}

private fun AppHost.hookSettingsPowerMenuDetails() {
    type("com.oplus.settings.feature.convenient.PowerMenuPreferenceController")?.declaredMethods
        ?.filter { !it.isBridge && it.name == "lambda\$displayPreference\$0" }
        ?.forEach { method ->
            around(method) { call ->
                if (!enabled(Option.AssistantNativePower)) return@around call.proceed()
                val ctx = findAssistantContext(call.thisObject) ?: return@around call.proceed()
                val intent = Intent().apply {
                    component = ComponentName(Hosts.Settings, "com.android.settings.SubSettings")
                    putExtra(":settings:show_fragment", "com.android.settings.gestures.PowerMenuSettings")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(intent)
                null
            }
        }
    val utils = type("com.android.settings.gestures.PowerMenuSettingsUtils") ?: return
    listOf(
        "isLongPressPowerSettingAvailable",
        "isLongPressPowerForAssistantEnabled",
        "setLongPressPowerForAssistant",
        "setLongPressPowerForPowerMenu",
    ).forEach { name ->
        utils.declaredMethods.filter { !it.isBridge && it.name == name }.forEach { method ->
            around(method) { call ->
                if (!enabled(Option.AssistantNativePower)) return@around call.proceed()
                val ctx = call.args.firstOrNull() as? Context ?: return@around call.proceed()
                when (name) {
                    "isLongPressPowerSettingAvailable" -> true
                    "isLongPressPowerForAssistantEnabled" -> isPowerAssistantEnabled(ctx)
                    "setLongPressPowerForAssistant" -> { writeNativePowerChoice(ctx, assistant = true); true }
                    "setLongPressPowerForPowerMenu" -> { writeNativePowerChoice(ctx, assistant = false); true }
                    else -> call.proceed()
                }
            }
        }
    }
}

private fun AppHost.hookLegacyPowerLongPress() {
    type("com.android.server.policy.PhoneWindowManagerExtImpl\$OplusSpeechHandler")
        ?.method("handleMessage", Message::class.java)
        ?.let { method ->
            around(method) { call ->
                val msg = call.args.firstOrNull() as? Message
                if (msg?.what == MSG_POWER_LONG_PRESS_FOR_SPEECH && interceptLegacyPowerLongPress(call.thisObject)) null
                else call.proceed()
            }
        }
    type("com.android.server.policy.PhoneWindowManager")?.declaredMethods
        ?.filter { !it.isBridge && it.name == "powerLongPress" }
        ?.forEach { method ->
            around(method) { call ->
                if (interceptLegacyPowerLongPress(call.thisObject)) null else call.proceed()
            }
        }
}

private fun AppHost.hookLegacyOriginalAssistantBlock() {
    listOf(
        "com.oplus.voiceassistant.service.BrenoServiceProxy",
        "com.oplus.voiceassistant.BrenoService",
        "com.heytap.voiceassistant.service.VoiceAssistantService",
    ).mapNotNull(::type).forEach { cls ->
        cls.declaredMethods.filter { !it.isBridge && it.name.startsWith("start", ignoreCase = true) }.forEach { method ->
            around(method) { call ->
                if (!enabled(Option.AssistantNativePower) && enabled(Option.AssistantPowerLegacy)) null
                else call.proceed()
            }
        }
    }
}

private fun AppHost.interceptLegacyPowerLongPress(source: Any?): Boolean {
    if (enabled(Option.AssistantNativePower) || !enabled(Option.AssistantPowerLegacy)) return false
    val now = SystemClock.elapsedRealtime()
    if (now - assistantLastPowerInterceptAt < 1_000L) return true
    assistantLastPowerInterceptAt = now
    val ctx = findAssistantContext(source) ?: assistantSystemContext ?: findSystemContext()
    ctx?.let(::performAssistantHaptic)
    launchDefaultAssistantAsync(ctx)
    return true
}

private fun launchDefaultAssistantAsync(context: Context?) {
    if (!assistantLaunchInProgress.compareAndSet(false, true)) return
    val safeContext = context?.applicationContext ?: context
    runCatching {
        val executor = synchronized(AssistantRules) {
            assistantExecutor?.takeUnless { it.isShutdown } ?: Executors.newSingleThreadExecutor { runnable ->
                Thread(runnable, "OruviaX-Assistant").apply { isDaemon = true }
            }.also { assistantExecutor = it }
        }
        executor.execute {
            try {
                if (safeContext != null) triggerDefaultAssistant(safeContext)
            } finally {
                assistantLaunchInProgress.set(false)
            }
        }
    }.onFailure { assistantLaunchInProgress.set(false) }
}

private fun triggerDefaultAssistant(context: Context): Boolean {
    val (component, isVoice) = resolveDefaultAssistant(context) ?: return false
    val token = Binder.clearCallingIdentity()
    return runCatching {
        if (isVoice) {
            warmUpVoiceService(context, component, aggressive = false)
            if (tryShowSessionViaVims()) return@runCatching true
            warmUpVoiceService(context, component, aggressive = true)
            if (tryShowSessionViaVims()) return@runCatching true
        } else {
            val explicit = Intent(Intent.ACTION_ASSIST).setComponent(component)
                .putExtras(newInvocationBundle()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(explicit); true }.getOrDefault(false)) return@runCatching true
        }
        val pkgAssist = Intent(Intent.ACTION_ASSIST).setPackage(component.packageName)
            .putExtras(newInvocationBundle()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(pkgAssist); true }.getOrDefault(false)) return@runCatching true
        val voiceCmd = Intent(Intent.ACTION_VOICE_COMMAND).setPackage(component.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(voiceCmd); true }.getOrDefault(false)
    }.also { Binder.restoreCallingIdentity(token) }.getOrDefault(false)
}

private fun warmUpVoiceService(context: Context, component: ComponentName, aggressive: Boolean) {
    val intent = Intent(VOICE_INTERACTION_SERVICE_ACTION).setComponent(component)
    val latch = CountDownLatch(1)
    val connected = AtomicBoolean(false)
    val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) { connected.set(true); latch.countDown() }
        override fun onServiceDisconnected(name: ComponentName) = Unit
        override fun onBindingDied(name: ComponentName) = latch.countDown()
        override fun onNullBinding(name: ComponentName) { connected.set(true); latch.countDown() }
    }
    if (!runCatching { context.bindService(intent, conn, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT) }.getOrDefault(false)) {
        return
    }
    try {
        if (latch.await(if (aggressive) 1_000L else 600L, TimeUnit.MILLISECONDS) && connected.get()) {
            try { Thread.sleep(if (aggressive) 250L else 120L) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
        }
    } finally {
        runCatching { context.unbindService(conn) }
    }
}

private fun tryShowSessionViaVims(): Boolean = runCatching {
    val binder = getServiceBinder("voiceinteraction") ?: return@runCatching false
    val stub = Class.forName("com.android.internal.app.IVoiceInteractionManagerService\$Stub")
    val service = stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder) ?: return@runCatching false
    val method = service.javaClass.methods.firstOrNull { it.name == "showSessionForActiveService" }
        ?: service.javaClass.methods.firstOrNull { it.name == "showSessionFromSession" }
        ?: return@runCatching false
    method.isAccessible = true
    val bundle = newInvocationBundle()
    val args = method.parameterTypes.map { type ->
        when {
            type == Bundle::class.java -> bundle
            type == INT -> SHOW_SOURCE_ASSIST_GESTURE
            type == BOOL -> true
            else -> null
        }
    }.toTypedArray()
    val result = method.invoke(service, *args)
    when (method.returnType) {
        UNIT -> true
        BOOL -> result == true
        else -> result != java.lang.Boolean.FALSE
    }
}.getOrDefault(false)

private fun newInvocationBundle(): Bundle = Bundle().apply {
    putInt("invocation_type", INVOCATION_POWER)
    putLong("invocation_time_ms", SystemClock.uptimeMillis())
    putInt("invocation_phone_state", 0)
    putLong(Intent.EXTRA_TIME, SystemClock.uptimeMillis())
    putInt(Intent.EXTRA_ASSIST_INPUT_DEVICE_ID, -1)
    putBoolean("xiaobu_trigger", true)
}

private fun dispatchSystemUiNativeAssistant(targetLoader: ClassLoader, invocationType: Int): Boolean = runCatching {
    val dependencyClass = targetLoader.loadClass("com.android.systemui.Dependency")
    val assistManagerClass = targetLoader.loadClass("com.android.systemui.assist.AssistManager")
    val dependency = dependencyClass.getDeclaredField("sDependency").apply { isAccessible = true }.get(null)
    val assistManager = dependency.javaClass.method("getDependencyInner", Class::class.java)
        ?.invoke(dependency, assistManagerClass) ?: return@runCatching false
    val bundle = Bundle().apply { putInt("invocation_type", invocationType) }
    assistManager.javaClass.method("startAssist\$1", Bundle::class.java)?.invoke(assistManager, bundle)
    true
}.getOrDefault(false)

private fun triggerCircleToSearchC17(): Boolean {
    val token = Binder.clearCallingIdentity()
    return runCatching {
        val binder = getServiceBinder("contextual_search") ?: return@runCatching false
        val stub = Class.forName("android.app.contextualsearch.IContextualSearchManager\$Stub")
        val service = stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder) ?: return@runCatching false
        val method = service.javaClass.methods.firstOrNull {
            it.name == "startContextualSearch" && it.parameterCount == 2
        } ?: return@runCatching false
        method.invoke(service, 1, null)
        true
    }.also { Binder.restoreCallingIdentity(token) }.getOrDefault(false)
}

private fun getServiceBinder(name: String): IBinder? = runCatching {
    Class.forName("android.os.ServiceManager").getMethod("getService", TEXT).invoke(null, name) as? IBinder
}.getOrNull()

private fun writeNativePowerChoice(context: Context, assistant: Boolean) {
    val resolver = context.contentResolver
    Settings.System.putInt(resolver, SYSTEM_QUICK_TURN_ON_VOICE_ASSISTANT, if (assistant) 1 else 0)
    Settings.Secure.putInt(resolver, SECURE_DISABLE_GOOGLE_ASSIST_POWER_WAKEUP, if (assistant) 0 else 1)
    Settings.Global.putInt(resolver, "power_button_long_press", if (assistant) 5 else 1)
    if (assistant) Settings.Global.putInt(resolver, "key_chord_power_volume_up", 2)
}

private fun isPowerAssistantEnabled(context: Context?): Boolean {
    context ?: return false
    val resolver = context.contentResolver
    return AssistantRules.powerChoiceFromSettings(
        Settings.Secure.getInt(resolver, SECURE_DISABLE_GOOGLE_ASSIST_POWER_WAKEUP, -1),
        Settings.System.getInt(resolver, SYSTEM_QUICK_TURN_ON_VOICE_ASSISTANT, 1),
    )
}

private fun isGestureCircleToSearchEnabled(context: Context?): Boolean =
    context != null && Settings.Secure.getInt(context.contentResolver, SECURE_GESTURE_CIRCLE_TO_SEARCH_ENABLED, 1) == 1

private fun isGestureCornerAssistantEnabled(context: Context?): Boolean =
    context != null && Settings.Secure.getInt(context.contentResolver, SECURE_GESTURE_CORNER_ASSISTANT_ENABLED, 1) == 1

private fun resolveDefaultAssistant(context: Context): Pair<ComponentName, Boolean>? {
    val resolver = context.contentResolver
    val assist = Settings.Secure.getString(resolver, SECURE_ASSISTANT)?.takeIf(String::isNotBlank)
        ?.let(ComponentName::unflattenFromString)
    val voice = Settings.Secure.getString(resolver, SECURE_VOICE_INTERACTION_SERVICE)?.takeIf(String::isNotBlank)
        ?.let(ComponentName::unflattenFromString)
    val selected = assist ?: voice ?: return null
    return selected to (selected == voice)
}

private fun isTrustedContextualSearchCaller(): Boolean {
    val uid = Binder.getCallingUid()
    if (uid == Process.SYSTEM_UID) return true
    val ctx = assistantSystemContext ?: findSystemContext() ?: return false
    return runCatching { ctx.packageManager.getPackagesForUid(uid)?.contains(Hosts.Ui) == true }.getOrDefault(false)
}

private fun isGoogleUid(uid: Int): Boolean {
    if (uid <= 0) return false
    return googleUidCache.getOrPut(uid) {
        val ctx = assistantSystemContext ?: findSystemContext() ?: return@getOrPut false
        ctx.packageManager.getPackagesForUid(uid)?.contains(Hosts.GoogleApp) == true
    }
}

private fun hasGooglePackageName(value: Any?): Boolean {
    if (value == null || value is String) return false
    runCatching { value.javaClass.method("getPackageName")?.invoke(value) as? String }.getOrNull()
        ?.let { return it == Hosts.GoogleApp }
    return runCatching { value.javaClass.field("packageName")?.get(value) as? String }.getOrNull() == Hosts.GoogleApp
}

private fun rememberAssistantContext(owner: Any?) {
    if (assistantSystemContext != null || owner == null) return
    val ctx = runCatching { owner.javaClass.field("mContext")?.get(owner) as? Context }.getOrNull() ?: return
    assistantSystemContext = ctx.applicationContext ?: ctx
}

private fun findAssistantContext(source: Any?, depth: Int = 0): Context? {
    if (source == null || depth > 2) return findSystemContext()
    if (source is Context) return source
    var owner: Class<*>? = source.javaClass
    while (owner != null && owner != Any::class.java) {
        for (field in owner.declaredFields) {
            val value = runCatching { field.isAccessible = true; field.get(source) }.getOrNull()
            if (value is Context) return value
            if (field.name == "this\$0") findAssistantContext(value, depth + 1)?.let { return it }
        }
        owner = owner.superclass
    }
    return findSystemContext()
}

private fun findSystemContext(): Context? {
    assistantSystemContext?.let { return it }
    return runCatching {
        val at = Class.forName("android.app.ActivityThread")
        val thread = at.getMethod("currentActivityThread").invoke(null) ?: return@runCatching null
        at.getMethod("getSystemContext").invoke(thread) as? Context
    }.onSuccess { if (it != null) assistantSystemContext = it }.getOrNull()
}

private fun resolveCurrentUserId(): Int = runCatching {
    ActivityManager::class.java.getDeclaredMethod("getCurrentUser").apply { isAccessible = true }.invoke(null) as Int
}.getOrDefault(Process.myUid() / 100_000)

private fun extractUserId(value: Any?): Int? {
    value ?: return null
    for (name in listOf("getUserIdentifier", "getIdentifier")) {
        runCatching { value.javaClass.getMethod(name).invoke(value) as? Int }.getOrNull()?.let { return it }
    }
    return runCatching {
        val handle = value.javaClass.getMethod("getUserHandle").invoke(value) ?: return@runCatching null
        handle.javaClass.getMethod("getIdentifier").invoke(handle) as? Int
    }.getOrNull()
}

private fun setStaticBoolean(cls: Class<*>, fieldName: String, value: Boolean) {
    runCatching { cls.getDeclaredField(fieldName).apply { isAccessible = true }.setBoolean(null, value) }
}

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
private fun performAssistantHaptic(context: Context) {
    runCatching {
        val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (!vibrator.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
        } else {
            vibrator.vibrate(20L)
        }
    }
}
