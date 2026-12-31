package com.mi.oruviax.scopes

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Process
import com.mi.oruviax.launcher.icons.methodsNamed
import java.lang.reflect.Modifier

internal const val POWER_UI = "com.oplus.powermanager.fuelgaue."
private const val CTX_NAME = "android.content.Context"
private const val IDLE_HELPER = "com.android.server.OplusDeviceIdleHelper"
private val restorePasses = setOf("reconfirmWhiteAppSinceBoot", "reconfirmWhiteList", "whiteListChangedHandle")

internal fun AppHost.batteryApp() {
    if (Application.getProcessName() != Hosts.SharedPower)
        group("battery information", *healthItems) { installHealthRows() }
    group("battery assistant", Option.BatteryAgent) {
        val legacy = symbols.find("oplus_battery_agent_debug_force_entry").singleOrNull {
            it.returnTypeName == "boolean" && it.paramTypeNames == listOf(CTX_NAME)
        }
        val gate = if (legacy != null) legacy.callers.single {
            it.className == legacy.className && it.returnTypeName == "boolean" && it.paramTypeNames == listOf(CTX_NAME)
        } else {
            val index = exact(POWER_UI + "PowerSearchIndexablesProvider", "agentAvailable", BOOL, Context::class.java)
            symbols.data(index).invokes.distinctBy { it.descriptor }.single {
                it.className.startsWith("com.oplus.agent.") && it.returnTypeName == "boolean" &&
                    it.paramTypeNames == listOf(CTX_NAME) && it.callers.any { caller ->
                        caller.className == POWER_UI + "PowerConsumptionActivity" && caller.name == "onCreate"
                    }
            }
        }
        guarded(reflect(gate), Option.BatteryAgent) { call ->
            if (call.getArg(0) != null && Process.myUid() / 100_000 == 0) true else call.proceed()
        }
        callers(gate)
    }
    group("automatic super power saving", Option.LowPower) {
        // 1.3.7 changed the event method from d to c and made z public.
        // Verify the relation to the evaluator, not the visibility of z.
        val evaluate = symbols.find("AutoSwitchCenter", "handleMode").singleOrNull {
            it.paramCount == 0 && it.returnTypeName == "void"
        }
        val owner = require(evaluate?.className ?: "ba.e")
        val mode = evaluate?.let(::reflect) ?: checkNotNull(owner.declares("v", UNIT))
        check(owner.declares("w", UNIT, Handler::class.java) != null &&
            listOf("c", "d").any { owner.declares(it, UNIT, INT, Intent::class.java) != null })
        val gate = checkNotNull(owner.declares("z", BOOL))
        check(!Modifier.isStatic(gate.modifiers) && symbols.data(mode).invokes.any {
            it.className == owner.name && it.name == gate.name && it.returnTypeName == "boolean" && it.paramCount == 0
        })
        constant(gate, Option.LowPower, false)
        deoptimize(mode)
    }
    group("battery restriction plugin", Option.RestrictPlugin) {
        val load = symbols.find("loadRestrictPlugin").filter {
            it.paramCount == 0 && it.returnTypeName == "void" &&
                it.usingStrings.any { value -> value == "loadRestrictPlugin" }
        }.filter { candidate ->
            val type = require(candidate.className)
            val embedded = type.declaredFields.any {
                it.type.name == "com.oplus.battery.restrictdynamicfeature.RestrictApplication"
            } && type.declaredFields.any { it.type == Context::class.java }
            embedded || symbols.dex.findClass {
                matcher {
                    className = candidate.className
                    usingStrings("loadRestrictPlugin", "loadConfigPlugin", "onPluginConnected")
                }
            }.size == 1
        }.single()
        val loader = reflect(load)
        check(!Modifier.isStatic(loader.modifiers))
        constant(loader, Option.RestrictPlugin, null)
        callers(load)
    }
    group("battery automatic idle reset", Option.KeepIdle) {
        val reset = lookup("void", listOf("android.os.IDeviceIdleController", "java.lang.String", CTX_NAME),
            "restoreDftDozeWhiteList: listDftDozeWL=", "restoreDftDozeWhiteList: isDftWL=")
        val method = reflect(reset)
        check(Modifier.isStatic(method.modifiers))
        constant(method, Option.KeepIdle, null)
        callers(reset, 2)
    }
}

internal fun idleDefaults(source: List<*>?, customize: (ArrayList<String>) -> Unit): ArrayList<String>? {
    if (source.isNullOrEmpty() || source.any { it !is String }) return null
    val staged = source.filterIsInstanceTo<String, ArrayList<String>>(arrayListOf())
    customize(staged)
    return staged
}

internal fun AppHost.batteryFramework() {
    group("framework idle defaults", Option.DefaultIdle) {
        val helper = require(IDLE_HELPER)
        val list = ArrayList::class.java
        val builder = listOf("getNewWhiteList", "getNewWhiteListLocked").firstNotNullOf {
            helper.declares(it, UNIT, list)
        }
        val defaults = helper.getDeclaredField("mDefaultWhitelist").apply { isAccessible = true }
        val customize = checkNotNull(helper.declares("getCustomizeWhiteList", UNIT, list))
        val felica = checkNotNull(helper.declares("addNfcJapanFelica", UNIT, list))
        guarded(builder, Option.DefaultIdle) { call ->
            val owner = call.thisObject ?: return@guarded call.proceed()
            @Suppress("UNCHECKED_CAST")
            val out = call.getArg(0) as? ArrayList<String> ?: return@guarded call.proceed()
            // Keep the caller's list intact if the ROM's extensions fail.
            val staged = runCatching {
                idleDefaults(defaults.get(owner) as? List<*>) {
                    customize.invoke(owner, it)
                    felica.invoke(owner, it)
                }
            }.getOrNull() ?: return@guarded call.proceed()
            out.clear()
            out.addAll(staged)
            null
        }
        deopt(IDLE_HELPER, "updateWhiteList")
    }
    group("framework idle reconciliation", Option.KeepIdle) {
        val controller = require("com.android.server.DeviceIdleController")
        val add = checkNotNull(controller.declares("addPowerSaveWhitelistAppsInternal", INT, List::class.java))
        val remove = checkNotNull(controller.declares("removePowerSaveWhitelistAppInternal", BOOL, TEXT))
        val routines = require(IDLE_HELPER).methodsNamed(*restorePasses.toTypedArray())
        check(routines.isNotEmpty())
        val automatic = ThreadLocal<Boolean>()
        // Scope suppression to the OEM's reconciliation call stack. Manual
        // changes and other callers keep their original behavior.
        guarded(add, Option.KeepIdle) { if (automatic.get() == true) 0 else it.proceed() }
        guarded(remove, Option.KeepIdle) { if (automatic.get() == true) false else it.proceed() }
        routines.forEach { method ->
            guarded(method, Option.KeepIdle) { call -> automatic.during(true) { call.proceed() } }
            deoptimize(method)
        }
        controller.declaredClasses.filter { "Wrapper" in it.simpleName }
            .flatMap { it.methodsNamed(add.name, remove.name) }.forEach(::deoptimize)
    }
}
