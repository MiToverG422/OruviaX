package com.mi.oruviax.scopes

import android.util.Log
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

private const val CURRENT_TAG = "OruviaX-Theme"
private const val VIP_DTO = "com.oppo.cdo.card.theme.dto.vip."

// Keep the legacy implementation intact. This list only locates already-installed
// getters whose callers may have inlined the original implementation.
private val currentClientReads = mapOf(
    VIP_DTO + "VipUserDto" to listOf("getVipStatus", "getVipDays"),
    "com.oppo.cdo.card.theme.dto.page.WeatherPageResponseDto" to listOf("getVipStatus"),
    "com.oppo.cdo.theme.domain.dto.response.ResourceItemDto" to listOf("getIsVip", "getIsVipAvailable"),
    "com.oppo.cdo.theme.domain.dto.response.PublishProductItemDto" to listOf("getPrice", "getIsVipAvailable"),
)

/** Additional local snapshot reader observed in 17.27.00beta2. No account/token
 * mutation, network operation or fabricated DTO; unknown shapes retain native behavior. */
internal fun AppHost.themeClientCurrent() {
    if ((name != Hosts.Theme && name != Hosts.ThemeAlt) || !enabled(Option.Vip)) return
    val ownerName = symbols.find("VipObserverSlice(vipUser=").filter {
        it.className.startsWith("com.nearme.themespace.account.") &&
            it.name == "toString" && it.paramCount == 0 && it.returnTypeName == "java.lang.String"
    }.map { it.className }.distinct().singleOrNull() ?: return
    val owner = type(ownerName) ?: return
    val expected = listOf("VipUserDto", "VipConfigDto", "VipRightDto", "VipLeadInfoDto")
        .map { VIP_DTO + it }
    val fields = owner.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }
    if (fields.size != expected.size || fields.map { it.type.name }.toSet() != expected.toSet() ||
        owner.declaredConstructors.none { it.parameterTypes.map { type -> type.name } == expected }) return
    val read = owner.declaredMethods.singleOrNull {
        it.parameterCount == 0 && it.returnType == BOOL && ThemeClientRules.instanceMethod(it)
    } ?: return
    if (symbols.data(read).invokes.none {
        it.className == expected.first() && it.name == "getVipStatus" &&
            it.paramCount == 0 && it.returnTypeName == "int"
    }) return

    val user = fields.single { it.type.name == expected.first() }.apply { isAccessible = true }
    read.isAccessible = true
    val reached = AtomicBoolean()
    around(read) { call ->
        if (!enabled(Option.Vip) || call.thisObject == null ||
            !runCatching { user.get(call.thisObject) != null }.getOrDefault(false)) {
            call.proceed()
        } else {
            if (reached.compareAndSet(false, true)) Log.i(CURRENT_TAG, "Current VIP snapshot reader reached")
            true
        }
    }

    val targets = linkedSetOf<Method>()
    if (installed(read)) targets += read
    for ((name, getters) in currentClientReads) bind("VIP caller targets $name") {
        val type = type(name) ?: return@bind
        for (getter in getters) {
            val method = type.declaredMethods.singleOrNull {
                it.name == getter && it.parameterCount == 0 && ThemeClientRules.instanceMethod(it) &&
                    ThemeClientRules.numericValue(it.returnType, 0) != null
            } ?: continue
            if (installed(method)) targets += method
        }
    }

    var requested = 0
    val seen = hashSetOf<String>()
    for (target in targets) bind("VIP callers ${target.toGenericString()}") {
        for (caller in symbols.data(target).callers) {
            if (!caller.isMethod || !seen.add(caller.descriptor)) continue
            bind("VIP caller ${caller.descriptor}") {
                val method = caller.getMethodInstance(loader)
                if (method !in targets && !Modifier.isAbstract(method.modifiers) &&
                    !Modifier.isNative(method.modifiers)) {
                    deoptimize(method)
                    requested++
                }
            }
        }
    }
    // Requests/registration are diagnostics, not evidence that a resource works.
    Log.i(CURRENT_TAG, "Current VIP snapshot registered: ${installed(read)}; caller deopt requests: $requested")
}
