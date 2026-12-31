package com.mi.oruviax.scopes

import android.view.View
import android.widget.TextView
import com.mi.oruviax.launcher.icons.field
import com.mi.oruviax.launcher.icons.method
import com.mi.oruviax.launcher.icons.methodsNamed
import java.lang.reflect.Method

private const val SIM = "com.android.simsettings.activity."
private const val MASK = "••••••••"
private val entrySwitches = mapOf(
    "ai_link_boost" to Option.LinkBoost,
    "roaming_service" to Option.RoamingService,
    "tsts_roaming_card" to Option.RoamingService,
    "data_sim_card_service" to Option.DataSim,
)

internal fun AppHost.mobileNetworkOptions() {
    if (name != Hosts.Telephony) return
    group("mobile network entries", Option.LinkBoost, Option.RoamingService, Option.DataSim) { mobileEntries() }
    group("SIM number privacy", Option.MobileNumber) {
        bind("SIM cards") {
            maskSimRows(require(SIM + "preference.SimSettingInfoPreferenceNoTraffic"), inline = false)
        }
        bind("inline SIM cards") {
            val adapter = type("st2")?.takeIf { owner -> owner.declaredConstructors.any {
                it.parameterTypes.firstOrNull()?.name == "com.android.simsettings.inlineview.widget.SimSettingsInlineLayout"
            } } ?: type("n6.d")?.takeIf { it.methodsNamed("onBindViewHolder").isNotEmpty() }
                ?: symbols.owner("SimSettingsInlineLayout", "onBindViewHolder dataSet:", result = UNIT)
            maskSimRows(adapter, inline = true)
        }
        bind("SIM detail number") {
            val coui = require("com.coui.appcompat.preference.COUIPreference")
            val key = checkNotNull(coui.method("getKey"))
            val assignment = coui.declares("setAssignment", UNIT, CharSequence::class.java)
                ?: coui.declaredMethods.single { it.returnType == UNIT && it.parameterTypes.singleOrNull() == CharSequence::class.java }
            guarded(assignment, Option.MobileNumber) { call ->
                if (key.invoke(call.thisObject) == "sim_number" && looksLikeSimNumber(call.getArg(0) as? CharSequence))
                    call.proceed(arrayOf(MASK))
                else call.proceed()
            }
        }
    }
    group("carrier settings visibility", Option.CarrierOptions) {
        for (page in listOf("OPSimInfoActivity", "OplusSimInfoActivity")) {
            val fragment = type(SIM + page + "\$a") ?: continue
            bind(page) { carrierVisibility(fragment) }
        }
    }
}

private fun AppHost.mobileEntries() {
    val preference = require("androidx.preference.Preference")
    val key = checkNotNull(preference.method("getKey"))
    val visible = checkNotNull(preference.declares("setVisible", UNIT, BOOL))
    fun hidden(row: Any?): Boolean = row != null && entrySwitches[key.invoke(row) as? String]?.let(::enabled) == true
    around(visible) { call ->
        if (call.getArg(0) == true && hidden(call.thisObject)) call.proceed(arrayOf(false)) else call.proceed()
    }
    // The roaming and data services can be added asynchronously, after onResume.
    val group = require("androidx.preference.PreferenceGroup")
    val add = group.declares("addPreference", BOOL, preference) ?: group.declares("e", BOOL, preference)
    if (add != null) after(add) { call, _ ->
        val row = call.getArg(0)
        if (hidden(row)) visible.invoke(row, false)
    }
    val fragment = require(SIM + "OplusSimSettingsActivity\$a")
    val find = checkNotNull(fragment.method("findPreference", CharSequence::class.java))
    for (method in fragment.methodsNamed("onCreate", "onResume")) {
        after(method) { call, _ ->
            for ((id, option) in entrySwitches) if (enabled(option)) {
                find.invoke(call.thisObject, id)?.let { visible.invoke(it, false) }
            }
        }
    }
}

internal fun looksLikeSimNumber(value: CharSequence?): Boolean {
    if (value == null || value.count(Char::isDigit) < 5) return false
    return value.all {
        it.isDigit() || it.isWhitespace() || it in "+-()[]./*#•" || it.category == CharCategory.FORMAT
    }
}

private fun AppHost.maskSimRows(owner: Class<*>, inline: Boolean) {
    val binding = owner.methodsNamed("onBindViewHolder").filter { it.returnType == UNIT && it.parameterCount in 1..2 }
    check(binding.isNotEmpty())
    for (method in binding) {
        val item = method.parameterTypes.first().field("itemView") ?: continue
        after(method) { call, _ ->
            if (!enabled(Option.MobileNumber)) return@after
            val view = item.get(call.getArg(0)) as? View ?: return@after
            fun child(id: String): View? {
                val res = view.resources.getIdentifier(id, "id", view.context.packageName)
                return if (res == 0) null else view.findViewById(res)
            }
            for (slot in 1..(if (inline) 1 else 2)) {
                val label = child(if (inline) "sim_number" else "simsetting_summary$slot") as? TextView ?: continue
                if (!looksLikeSimNumber(label.text)) continue
                label.text = MASK
                label.contentDescription = MASK
                if (!inline) {
                    // The parent has a second, concatenated copy for TalkBack.
                    child("sim_info_slot_$slot")?.contentDescription = (child("simsetting_title$slot") as? TextView)?.text
                }
            }
        }
    }
}

// The same short names refer to unrelated SIM actions across builds. Match the entire
// typed callback family or derive each callback independently from its diagnostic string.
private val carrierActions = listOf("VilteSwitch", "5gSwitch", "4point5gSwitch", "Vo5gSwitch", "Allow2gSwitch",
    "VowifiSwitch", "VolteSwitch", "NetworkMode")
private val carrierNames = listOf(
    listOf("u", "K", "L", "s", "a", "C", "g", "p"), // TeleService 17.13
    listOf("B", "v", "y", "z", "a", "e", "j", "w"),
)

private fun AppHost.carrierVisibility(fragment: Class<*>) {
    fun resolve(action: String, name: String): Method? =
        if (action in setOf("VowifiSwitch", "VolteSwitch", "NetworkMode")) fragment.declares(name, UNIT, INT, TEXT, BOOL)
        else fragment.declares(name, UNIT, INT, BOOL)
    val profile = carrierNames.firstNotNullOfOrNull { names ->
        carrierActions.mapIndexedNotNull { index, action -> resolve(action, names[index])?.let { action to it } }
            .takeIf { it.size == carrierActions.size }?.toMap()
    } ?: carrierActions.mapNotNull { action ->
        val target = symbols.find("change${action}Config type:").singleOrNull { it.className == fragment.name } ?: return@mapNotNull null
        resolve(action, target.name)?.let { action to it }
    }.toMap()
    check(profile.isNotEmpty())
    val nr = profile["Vo5gSwitch"]
    for ((action, method) in profile) guarded(method, Option.CarrierOptions) { call ->
        // Type 1 controls visibility. Leave enabled state, radio settings and switch values to TeleService.
        if (call.getArg(0) != 1) return@guarded call.proceed()
        val result = call.proceed(call.args.toTypedArray().apply { this[lastIndex] = true })
        if (action == "VolteSwitch" && nr != null) {
            // VoLTE refresh removes both rows. Reuse the OEM callback to select VoNR or Vo5G for this SIM.
            bind("refresh voice over NR") { nr.invoke(call.thisObject, 1, true) }
        }
        result
    }
}
