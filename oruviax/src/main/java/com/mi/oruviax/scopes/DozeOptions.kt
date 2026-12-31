package com.mi.oruviax.scopes

import android.content.Context
import android.view.MotionEvent
import com.mi.oruviax.launcher.icons.*
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.WeakHashMap

private const val AOD = "com.oplus.systemui.aod."

internal fun AppHost.aodSetting() {
    val setting = require("com.oplus.aod.util.SettingsUtils")
    val supported = checkNotNull(setting.declares("getKeyAodAllDaySupportSettings", INT, Context::class.java, INT))
    around(supported) { if (enabled(Option.AllDay)) 1 else it.proceed() }
    setting.methodsNamed("getKeyAodAllDaySupportSettings\$default").forEach(::deoptimize)
}

internal fun AppHost.doze() {
    bindFeature("initial doze level", Option.Brightness) {
        val service = require(AOD + "OplusDozeServiceExImpl")
        val first = checkNotNull(service.declares("setBrightnessBeforeDozing", INT))
        around(first) { call ->
            val native = call.proceed() as Int
            val config = prefs
            if (!config.on(Option.Brightness) || native < 0) return@around native
            val level = config[if (native < 40) Option.Dark else Option.Bright]
            if (level < 0) native else level
        }
    }
    bindFeature("ambient level", Option.Brightness) {
        val display = require(AOD + "display.BaseDisplayUtil")
        val update = checkNotNull(display.method("setDozeScreenBrightness", FLOAT, INT))
        around(update) { call ->
            val config = prefs
            val scale = config[Option.Gain]
            val nit = call.getArg(0) as Float
            val input = call.getArg(1) as Int
            if (!config.on(Option.Brightness) || scale <= 10 || !nit.isFinite() || nit < 0 || input !in 0..255)
                return@around call.proceed()
            val adjusted = nit * (scale / 10f)
            if (!adjusted.isFinite()) return@around call.proceed()
            call.proceed(arrayOf<Any>(adjusted, (input * scale / 10).coerceAtMost(255)))
        }
    }
    bindFeature("panoramic doze", Option.AllDay) { panoramic() }
    bindFeature("doze gesture", Option.IgnoreTap) { dozeGesture() }
}

private fun AppHost.panoramic() {
    val owner = require(AOD + "display.SmoothTransitionController")
    val flags = listOf("isSupportPanoramicAllDay", "isSupportPanoramicAllDayByPanelFeature").mapNotNull {
        owner.field(it)?.takeIf { f -> f.type == BOOL && !Modifier.isStatic(f.modifiers) }
    }
    check(flags.isNotEmpty())
    val changed = WeakHashMap<Any, MutableSet<Field>>()
    fun update(controller: Any, apply: Boolean) = synchronized(changed) {
        if (apply) {
            for (flag in flags) if (!flag.getBoolean(controller)) {
                flag.setBoolean(controller, true)
                changed.getOrPut(controller) { mutableSetOf() }.add(flag)
            }
        } else {
            changed.remove(controller)?.forEach { it.setBoolean(controller, false) }
        }
    }
    onOptionChange(Option.AllDay) { enabled ->
        if (!enabled) synchronized(changed) { changed.keys.toList().forEach { update(it, false) } }
    }
    for (source in listOfNotNull(owner, type(owner.name + "\$Companion"))) {
        for (getter in source.methodsNamed("getInstance").filter { it.returnType == owner })
            after(getter) { _, result -> if (result != null) update(result, enabled(Option.AllDay)) }
    }
    owner.declares("initSmoothTransitionState", UNIT)?.let { init ->
        around(init) { call ->
            val instance = call.thisObject ?: return@around call.proceed()
            update(instance, false)
            val result = call.proceed()
            update(instance, enabled(Option.AllDay))
            result
        }
    }
}

private fun AppHost.dozeGesture() {
    val callbacks = listOf("scene.AodViewSingleClickWakeUpHolder\$AodSingleClickWakeUpCallback",
        "scene.PanoramicAodSingleClickWakeUpController\$PanoramicAodSingleClickWakeUpCallback",
        "scene.PanoramicAodGestureController\$PanoramicAodGestureCallback",
        "display.OplusWakeUpController\$AodSingleClickWakeUpCallback").mapNotNull { type(AOD + it) }
    val event = type("com.android.systemui.keyguard.OplusBlackScreenGestureEvent")
    if (event != null) for (callback in callbacks) {
        callback.declares("onClick", UNIT, event)?.let { click ->
            around(click) { if (enabled(Option.IgnoreTap)) null else it.proceed() }
        }
        callback.method("isDoubleTapCompatible")?.takeIf { it.returnType == BOOL }?.let { compatible ->
            around(compatible) { call ->
                if (enabled(Option.IgnoreTap) && callbacks.any { it.isInstance(call.thisObject) }) true
                else call.proceed()
            }
        }
    }
    val listener = "com.oplus.systemui.keyguard.gesture.OplusDoubleClickSleep"
    val off = type(listener)?.declares("isNoninteractive", BOOL)?.takeIf { Modifier.isStatic(it.modifiers) }
    if (off != null) type(listener + "\$OnDoubleClickListener")
        ?.declares("onSingleTapConfirmed", BOOL, MotionEvent::class.java)?.let { method ->
            around(method) { call ->
                val tap = call.getArg(0) as? MotionEvent
                if (enabled(Option.IgnoreTap) && tap != null && tap.pointerCount == 1 &&
                    tap.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER && off.invoke(null) == true) true
                else call.proceed()
            }
        }
    type("com.android.systemui.power.domain.interactor.PowerInteractor")
        ?.declares("wakeUpIfDozing", UNIT, TEXT, INT)?.let { wake ->
            around(wake) { if (enabled(Option.IgnoreTap) && it.getArg(0) == "PULSING_SINGLE_TAP") null else it.proceed() }
        }
    type("com.android.systemui.doze.DozeTriggers")?.declares("gentleWakeUp", UNIT, INT)?.let { wake ->
        around(wake) { if (enabled(Option.IgnoreTap) && it.getArg(0) == 9) null else it.proceed() }
    }
}
