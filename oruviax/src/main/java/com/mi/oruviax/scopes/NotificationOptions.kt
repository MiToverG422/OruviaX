package com.mi.oruviax.scopes

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.view.Display
import com.mi.oruviax.launcher.icons.*
import java.lang.reflect.Modifier

internal fun AppHost.phoneManager() {
    if (enabled(Option.Countdown)) bindFeature("allow-list dialog", Option.Countdown) {
        val owner = require("com.oplus.phonemanager.common.DialogCrossActivity")
        val data = require("com.oplus.phonemanager.common.entity.DialogCrossData")
        fun candidates(cls: Class<*>?) = cls?.takeIf { timer ->
            timer.superclass == CountDownTimer::class.java &&
                timer.declaredFields.any { it.type == owner && !Modifier.isStatic(it.modifiers) } &&
                timer.declaredConstructors.any { it.parameterTypes.containsAllTypes(owner, data) } &&
                timer.declares("onFinish", UNIT) != null
        }?.declares("onTick", UNIT, java.lang.Long.TYPE)
        val tick = candidates(type(owner.name + "\$initCountdown\$2")) ?: candidates(type("oj1"))
            ?: owner.declaredMethods.filter { it.returnType == UNIT && it.parameterTypes.singleOrNull() == data }
                .flatMap { symbols.data(it).invokes }.filter { it.name == "<init>" }
                .mapNotNull { candidates(type(it.className)) }.distinct().single()
        around(tick) { call ->
            val timer = call.thisObject as? CountDownTimer
            if (timer == null || !enabled(Option.Countdown)) return@around call.proceed()
            // The stock completion only enables the confirmation button. Do not confirm the action.
            if (runCatching { timer.onFinish() }.isFailure) return@around call.proceed()
            timer.cancel()
            null
        }
    }
    if (enabled(Option.PhoneCard)) bindFeature("risk notification presentation", Option.PhoneCard) { normalRiskNotification() }
}

private fun Array<Class<*>>.containsAllTypes(a: Class<*>, b: Class<*>) = a in this && b in this

private fun AppHost.normalRiskNotification() {
    val helper = "com.oplus.phonemanager.virusdetect.riskapptips.RiskAppTipsCardHelperKt"
    val data = symbols.find("showRiskTips: no display context, fallback to notification").single {
        it.name == "invokeSuspend" && it.className.startsWith(helper + "\$showRiskTips\$")
    }
    val caller = data.getMethodInstance(loader)
    val context = caller.declaringClass.field("\$context")?.takeIf { it.type == Context::class.java }
    val native = type(helper)?.declares("getVisualContext", Context::class.java, Context::class.java)
    val presenting = ThreadLocal<Any>()
    val contexts = if (native != null && data.invokes.any { it.name == native.name && it.className == helper })
        listOf(native) else {
        check(context != null && data.invokes.any { it.name == "createDisplayContext" })
        listOfNotNull(ContextWrapper::class.java, type("android.app.ContextImpl")).mapNotNull {
            it.declares("createDisplayContext", Context::class.java, Display::class.java)
        }
    }
    check(contexts.isNotEmpty())
    for (method in contexts) around(method) { call ->
        val active = presenting.get()
        if (active != null && (method == native || call.thisObject === active)) null else call.proceed()
    }
    around(caller) { call ->
        if (!enabled(Option.PhoneCard)) return@around call.proceed()
        val owner = context?.get(call.thisObject) ?: call.thisObject ?: return@around call.proceed()
        val previous = presenting.get()
        presenting.set(owner)
        try { call.proceed() } finally { if (previous == null) presenting.remove() else presenting.set(previous) }
    }
    deoptimize(caller)
}

internal fun AppHost.paymentNotifications() {
    bind("payment card only") {
        val original = "com.oplus.securepay.scan.ui.ScanUIFluidCloud"
        val named = type(original)
        val data = symbols.find("[showRiskCard]").single {
            it.paramTypeNames == listOf("java.util.List") && it.returnTypeName == "void" &&
                (if (named != null) it.className == original else "ScanUIFluidCloud" in it.usingStrings)
        }
        val method = data.getMethodInstance(loader)
        check(!Modifier.isStatic(method.modifiers))
        around(method) { if (enabled(Option.PayCard)) null else it.proceed() }
        data.callers.filter { it.isMethod }.distinctBy { it.descriptor }.forEach {
            bind("payment card caller") { deoptimize(it.getMethodInstance(loader)) }
        }
    }
    bind("payment notification style") {
        val entry = NotificationManager::class.java.getDeclaredMethod(
            "notify", TEXT, INT, Notification::class.java)
        around(entry) { call ->
            val source = call.getArg(2) as? Notification
            if (!enabled(Option.PayCard) || source?.channelId != "secure_pay_live_update")
                return@around call.proceed()
            val normal = source.clone()
            normal.extras = Bundle(source.extras ?: Bundle()).apply {
                remove("oplus.livealert.card")
                remove("oplus.livealert.capsule")
                remove("oplusLiveAlertAppConfig")
                putBoolean("android.requestPromotedOngoing", false)
            }
            if (Build.VERSION.SDK_INT >= 36) normal.flags = normal.flags and Notification.FLAG_PROMOTED_ONGOING.inv()
            call.proceed(call.args.toTypedArray().also { it[2] = normal })
        }
        deoptimize(NotificationManager::class.java.getDeclaredMethod("notify", INT, Notification::class.java))
    }
}
