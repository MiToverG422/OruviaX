package com.mi.oruviax.scopes

import android.util.Log
import android.view.MenuItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import org.luckypray.dexkit.result.MethodData
import java.lang.reflect.Modifier

internal const val MAX_UPDATER_REPORT_LENGTH = 2_097_152
private val protectedReportKeys = setOf("attestation", "attestationInfo", "certificate", "signature", "signedPayload")
private val unlockedReportKeys = setOf("isUnlocked", "isUnlock")

internal data class LocalEntrySite(val owner: String, val method: String) {
    fun matches(frame: StackTraceElement) = frame.className == owner && frame.methodName == method
}

/** A permit applies to one local entry check on the current thread.
 * When callers are known directly or via a 1-hop helper, nested queries through
 * unrelated gate callers remain native without spending the permit. */
internal class LocalEntryScope(private val callers: Set<LocalEntrySite>) {
    private class Frame(val allowed: Set<LocalEntrySite>?, var remaining: Boolean)
    private val frame = ThreadLocal<Frame>()

    fun <T> enter(site: LocalEntrySite, enabled: Boolean, action: () -> T): T =
        enter(setOf(site), enabled, action)

    fun <T> enter(allowed: Set<LocalEntrySite>?, enabled: Boolean, action: () -> T): T {
        val previous = frame.get()
        frame.set(Frame(allowed, enabled))
        return try { action() } finally {
            if (previous == null) frame.remove() else frame.set(previous)
        }
    }

    fun consume(stack: () -> Array<StackTraceElement>): Boolean {
        val active = frame.get() ?: return false
        if (!active.remaining) return false
        val allowed = active.allowed
        if (allowed != null) {
            val first = stack().firstNotNullOfOrNull { element -> callers.firstOrNull { it.matches(element) } }
            if (first !in allowed) return false
        }
        active.remaining = false
        return true
    }
}

internal fun maskSecurityReport(text: String, hideRoot: Boolean, hideBootloader: Boolean): String =
    rewriteUpdaterRequest(text, path = null, hideRoot = hideRoot, hideBootloader = hideBootloader, blockFiles = false)
        ?: text

/** Single-pass rewrite for updater request payloads. Returns null when nothing changes. */
internal fun rewriteUpdaterRequest(
    text: String,
    path: String?,
    hideRoot: Boolean,
    hideBootloader: Boolean,
    blockFiles: Boolean,
): String? {
    val disableOpex = blockFiles && path == "/update/v6"
    if (!hideRoot && !hideBootloader && !disableOpex) return null
    require(text.length <= MAX_UPDATER_REPORT_LENGTH)
    var remaining = 8192
    var changed = false
    fun status(item: JsonPrimitive, value: Boolean): JsonPrimitive {
        val next = when {
            item.isString && item.content in setOf("0", "1") -> JsonPrimitive(if (value) "1" else "0")
            item.isString && item.content in setOf("true", "false") -> JsonPrimitive(value.toString())
            item.booleanOrNull != null -> JsonPrimitive(value)
            !item.isString && item.content in setOf("0", "1") -> JsonPrimitive(if (value) 1 else 0)
            else -> item
        }
        if (next != item) changed = true
        return next
    }
    fun rewrite(value: JsonElement, depth: Int): JsonElement {
        require(depth <= 32 && --remaining >= 0)
        return when (value) {
            is JsonObject -> JsonObject(value.mapValues { (key, item) ->
                when {
                    key in protectedReportKeys -> item
                    hideRoot && key == "isRooted" && item is JsonPrimitive -> status(item, false)
                    hideBootloader && key == "isLocked" && item is JsonPrimitive -> status(item, true)
                    hideBootloader && key in unlockedReportKeys && item is JsonPrimitive -> status(item, false)
                    else -> rewrite(item, depth + 1)
                }
            })
            is JsonArray -> JsonArray(value.map { rewrite(it, depth + 1) })
            else -> value
        }
    }
    val parsed = Json.parseToJsonElement(text)
    var root = if (hideRoot || hideBootloader) rewrite(parsed, 0) else parsed
    if (disableOpex && root is JsonObject) {
        val opex = root["opex"] as? JsonObject
        val check = opex?.get("check") as? JsonPrimitive
        if (opex != null && check?.booleanOrNull == true) {
            changed = true
            root = JsonObject(root + ("opex" to JsonObject(opex + ("check" to JsonPrimitive(false)))))
        }
    }
    return if (changed) root.toString() else null
}

internal fun AppHost.updaterSecurityOptions() {
    group("updater root check", Option.HideRoot) {
        val data = symbols.updaterRootTarget()
        val method = reflect(data)
        check(Modifier.isStatic(method.modifiers))
        constant(method, Option.HideRoot, false)
        callers(data, 2)
    }
    group("updater bootloader report", Option.HideBootloader) {
        val gate = runCatching { symbols.updaterBootloaderGuardTarget() }.getOrNull()
        val data = symbols.updaterBootloaderReportTarget(gate)
        val method = reflect(data)
        check(Modifier.isStatic(method.modifiers))
        constant(method, Option.HideBootloader, true)
        callers(data, 2)
    }
    localUpdateEntry()
}

internal fun AppHost.localUpdateEntry() {
    group("local update entry checks", Option.HideBootloader) {
        val target = symbols.localUpdateTargets()
        val gate = reflect(target.gate)
        val picker = reflect(target.picker)
        check(Modifier.isStatic(gate.modifiers))
        check(!Modifier.isStatic(picker.modifiers) &&
            MenuItem.OnMenuItemClickListener::class.java.isAssignableFrom(picker.declaringClass))
        val sites = target.gate.callers.mapTo(linkedSetOf()) { LocalEntrySite(it.className, it.name) }
        val scope = LocalEntryScope(sites)
        around(gate) { call ->
            val entryCheck = scope.consume { Thread.currentThread().stackTrace }
            if (entryCheck && enabled(Option.HideBootloader)) {
                Log.i("OruviaX-Scope", "$name · local update entry permitted")
                false
            } else call.proceed()
        }
        check(installed(gate))
        callers(target.gate, 2)
        fun allowedCallers(entryData: MethodData, entry: java.lang.reflect.Method): Set<LocalEntrySite>? {
            val site = LocalEntrySite(entry.declaringClass.name, entry.name)
            if (site in sites) return setOf(site)
            val helpers = entryData.invokes.mapNotNullTo(linkedSetOf()) { callee ->
                LocalEntrySite(callee.className, callee.name).takeIf { it in sites }
            }
            return helpers.ifEmpty { null }
        }
        fun entry(entryData: MethodData, entry: java.lang.reflect.Method) {
            val allowed = allowedCallers(entryData, entry)
            around(entry) { call -> scope.enter(allowed, enabled(Option.HideBootloader)) { call.proceed() } }
            check(installed(entry))
            deoptimize(entry)
        }
        entry(target.picker, picker)
        // The old picker remains usable if a ROM omits or changes the
        // separate preflight task. Resolve that optional route independently.
        target.preflight?.let { data ->
            bind("local update preflight") {
                val method = reflect(data)
                check(!Modifier.isStatic(method.modifiers) && Runnable::class.java.isAssignableFrom(method.declaringClass))
                entry(data, method)
            }
        }
    }
}
