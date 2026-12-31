package com.mi.oruviax.scopes

import com.mi.oruviax.launcher.layout.LayoutSymbols
import org.luckypray.dexkit.result.MethodData

private const val CONTEXT_TYPE = "android.content.Context"

internal data class LocalUpdateTargets(val gate: MethodData, val picker: MethodData, val preflight: MethodData?)

internal fun LayoutSymbols.updaterRootTarget(): MethodData =
    find("device is root from su binary file:").single {
        it.returnTypeName == "boolean" && it.paramTypeNames == listOf(CONTEXT_TYPE)
    }

internal fun LayoutSymbols.updaterBootloaderGuardTarget(): MethodData =
    find("verity state=", " device state=").single {
        it.returnTypeName == "boolean" && it.paramCount == 0
    }

internal fun LayoutSymbols.updaterBootloaderReportTarget(gate: MethodData? = null): MethodData {
    val matches = find("ro.boot.vbmeta.device_state", "locked").filter {
        it.returnTypeName == "boolean" && it.paramCount == 0 &&
            it.descriptor != gate?.descriptor &&
            "verity state=" !in it.usingStrings
    }
    return matches.singleOrNull()
        ?: gate?.let { guard -> matches.singleOrNull { it.className == guard.className } }
        ?: matches.single()
}

internal fun LayoutSymbols.updaterRequestTarget(): MethodData =
    find("RequestBuilderbuildRequest Exception.").single {
        it.paramTypeNames == listOf("org.json.JSONObject", "java.net.URI", CONTEXT_TYPE, "boolean", "java.lang.String")
    }

internal fun LayoutSymbols.localUpdateTargets(): LocalUpdateTargets {
    val gate = updaterBootloaderGuardTarget()
    val pickerMatches = find("android.intent.action.OPEN_DOCUMENT", "android.intent.category.OPENABLE").filter {
        it.returnTypeName == "boolean" && it.paramTypeNames == listOf("android.view.MenuItem")
    }
    val picker = pickerMatches.singleOrNull {
        it.invokes.any { method -> method.descriptor == gate.descriptor }
    } ?: pickerMatches.single()
    val preflightMatches = find("ota server grant this local update", "ota:check_forbid_local_update").filter {
        it.returnTypeName == "void" && it.paramCount == 0
    }
    val preflight = preflightMatches.singleOrNull {
        it.invokes.any { method -> method.descriptor == gate.descriptor } &&
            it.usingStrings.containsAll(listOf("isRooted", "isLocked"))
    } ?: preflightMatches.singleOrNull {
        it.invokes.any { method -> method.descriptor == gate.descriptor }
    } ?: preflightMatches.singleOrNull()
    return LocalUpdateTargets(gate, picker, preflight)
}
