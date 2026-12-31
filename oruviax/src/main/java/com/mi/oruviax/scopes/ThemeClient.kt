package com.mi.oruviax.scopes

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Client-side adapters only; no network requests or account/resource writes. */
internal object ThemeClientRules {
    private val expiryActions = setOf(
        "THEME_TRIAL_EXPIRE", "FONT_TRIAL_EXPIRE", "LIVE_WP_TRIAL_EXPIRE",
        "SKU_SYSTEMUI_TRIAL_EXPIRE", "SKU_LOCKSCREEN_TRIAL_EXPIRE", "RESOURCE_EXPIRE", "VIP_EXPIRE",
    ).mapTo(hashSetOf()) { "com.nearme.themespace.action.$it" }

    fun skipExpiry(enabled: Boolean, action: String?) = enabled && action in expiryActions

    fun numericValue(type: Class<*>, value: Int): Any? = when (type) {
        Int::class.javaPrimitiveType, Int::class.javaObjectType -> value
        Long::class.javaPrimitiveType, Long::class.javaObjectType -> value.toLong()
        Float::class.javaPrimitiveType, Float::class.javaObjectType -> value.toFloat()
        Double::class.javaPrimitiveType, Double::class.javaObjectType -> value.toDouble()
        else -> null
    }

    fun instanceMethod(method: Method) = !method.isBridge && !method.isSynthetic &&
        !Modifier.isStatic(method.modifiers) && !Modifier.isAbstract(method.modifiers)
}

private data class ClientValue(val owner: String, val getter: String, val value: Int)

// Explicit legacy contracts. Do not guess obfuscated names or hook unrelated numeric getters.
private val clientValues = listOf(
    ClientValue("com.oppo.cdo.card.theme.dto.vip.VipUserDto", "getVipStatus", 1),
    ClientValue("com.oppo.cdo.card.theme.dto.vip.VipUserDto", "getVipDays", 999),
    ClientValue("com.oppo.cdo.card.theme.dto.page.WeatherPageResponseDto", "getVipStatus", 1),
    ClientValue("com.oppo.cdo.theme.domain.dto.response.ResourceItemDto", "getIsVip", 1),
    ClientValue("com.oppo.cdo.theme.domain.dto.response.ResourceItemDto", "getIsVipAvailable", 1),
    ClientValue("com.oppo.cdo.theme.domain.dto.response.PublishProductItemDto", "getPrice", 0),
    ClientValue("com.oppo.cdo.theme.domain.dto.response.PublishProductItemDto", "getIsVipAvailable", 1),
)

internal fun AppHost.themeClient() {
    if ((name != Hosts.Theme && name != Hosts.ThemeAlt) || !enabled(Option.Vip)) return
    var count = 0
    for (spec in clientValues) bind("theme client ${spec.owner}.${spec.getter}") {
        val owner = type(spec.owner) ?: return@bind
        val read = owner.declaredMethods.singleOrNull {
            it.name == spec.getter && it.parameterCount == 0 && ThemeClientRules.instanceMethod(it) &&
                ThemeClientRules.numericValue(it.returnType, spec.value) != null
        } ?: return@bind
        val replacement = ThemeClientRules.numericValue(read.returnType, spec.value) ?: return@bind
        read.isAccessible = true
        around(read) { call -> if (enabled(Option.Vip)) replacement else call.proceed() }
        if (installed(read)) count++
    }

    bind("theme client expiry receiver") {
        val receiver = type("com.nearme.themespace.trial.ThemeTrialExpireReceiver") ?: return@bind
        if (!BroadcastReceiver::class.java.isAssignableFrom(receiver)) return@bind
        val receive = receiver.declares("onReceive", UNIT, Context::class.java, Intent::class.java)
            ?.takeIf(ThemeClientRules::instanceMethod) ?: return@bind
        around(receive) { call ->
            if (ThemeClientRules.skipExpiry(enabled(Option.Vip), (call.getArg(1) as? Intent)?.action))
                null else call.proceed()
        }
        if (installed(receive)) count++
    }
    // Registration is not evidence that a particular resource or server-side benefit is available.
    Log.i("OruviaX-Theme", "Client adapters registered: $count/${clientValues.size + 1}")
}
