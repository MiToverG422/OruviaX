package com.mi.oruviax.scopes

import com.mi.oruviax.launcher.icons.Call
import com.mi.oruviax.diagnostics.FeatureProbe
import org.luckypray.dexkit.result.MethodData
import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal fun AppHost.exact(owner: String, name: String, result: Class<*>, vararg args: Class<*>): Method =
    checkNotNull(require(owner).declares(name, result, *args)) { "$owner.$name" }

internal fun AppHost.guarded(target: Method, switch: Option, block: (Call) -> Any?) {
    check(!Modifier.isAbstract(target.modifiers))
    FeatureProbe.record(switch.key) {
        around(target) { call -> if (enabled(switch)) block(call) else call.proceed() }
        check(installed(target))
    }
}

internal fun AppHost.constant(target: Method, switch: Option, value: Any?) {
    check(when (val result = target.returnType) {
        BOOL -> value is Boolean
        INT -> value is Int
        UNIT -> value == null
        else -> !result.isPrimitive && (value == null || result.isInstance(value))
    })
    guarded(target, switch) { value }
}

internal fun AppHost.lookup(result: String, args: List<String>, vararg anchors: String): MethodData =
    symbols.find(*anchors).single { it.returnTypeName == result && it.paramTypeNames == args }

internal fun AppHost.reflect(data: MethodData): Method =
    data.getMethodInstance(loader).apply { isAccessible = true }

// Resolve only the relevant host callers while the shared DexKit session is
// open. Do not capture MethodData or retain its native bridge in a hook.
internal fun AppHost.callers(data: MethodData, depth: Int = 1) {
    bind("callers of " + data.className + "." + data.name) {
        val immediate = data.callers
        val methods = if (depth == 1) immediate else immediate + immediate.flatMap { it.callers }
        methods.distinctBy { it.descriptor }.forEach { caller ->
            if (!caller.name.startsWith("<")) runCatching { reflect(caller) }.getOrNull()?.let(::deoptimize)
        }
    }
}

internal fun <T, R> ThreadLocal<T>.during(value: T, action: () -> R): R {
    val previous = get()
    set(value)
    return try { action() } finally {
        if (previous == null) remove() else set(previous)
    }
}
