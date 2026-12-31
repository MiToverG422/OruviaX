package com.mi.oruviax.scopes

import android.content.Context
import android.provider.Settings
import java.util.UUID

internal const val DENSITY_REQUEST = "system_display_density_request"
private val densityKeys = listOf(Option.Density, Option.DensityValue, Option.DensityKeep)

internal fun densityResultKey(user: Int) = "oruviax_display_density_$user"
internal fun Context.densityUser() = applicationInfo.uid / 100_000
internal fun Context.densityBoot() = Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1)

/** Written atomically with a single option in AppSettingsStore. A master toggle starts
 * or closes a session. Enabling never changes the current display density by itself. */
internal fun densityRequest(context: Context, option: Option): String? {
    if (option !in densityKeys) return null
    val boot = context.densityBoot()
    check(boot >= 0)
    return "${context.densityUser()}|$boot|${option.key}|${UUID.randomUUID()}"
}

internal data class DensityRequest(val user: Int, val boot: Int, val action: Option, val id: String) {
    companion object {
        fun decode(raw: String?): DensityRequest? {
            val fields = raw?.split('|', limit = 5)?.takeIf { it.size == 4 } ?: return null
            val option = densityKeys.firstOrNull { it.key == fields[2] } ?: return null
            return DensityRequest(fields[0].toIntOrNull()?.takeIf { it >= 0 } ?: return null,
                fields[1].toIntOrNull()?.takeIf { it >= 0 } ?: return null, option,
                fields[3].takeIf { it.length == 36 } ?: return null)
        }
    }
}

/** Original and target are overrides, with zero meaning the physical device density. */
internal data class DensityStatus(
    val boot: Int, val physical: Int, val id: String = "", val original: Int = 0,
    val target: Int = 0, val active: Boolean = false, val success: Boolean = true,
) {
    fun encode() = "$boot|$physical|$id|$original|$target|$active|$success"

    companion object {
        fun decode(raw: String?): DensityStatus? {
            val f = raw?.split('|', limit = 8)?.takeIf { it.size == 7 } ?: return null
            fun dpi(index: Int) = f[index].toIntOrNull()?.takeIf { it == 0 || it in Option.DensityValue.range }
            return DensityStatus(f[0].toIntOrNull()?.takeIf { it >= 0 } ?: return null,
                dpi(1)?.takeIf { it > 0 } ?: return null, f[2], dpi(3) ?: return null, dpi(4) ?: return null,
                f[5].toBooleanStrictOrNull() ?: return null, f[6].toBooleanStrictOrNull() ?: return null)
        }
    }
}

internal fun Context.densityStatus(): DensityStatus? = runCatching {
    DensityStatus.decode(Settings.Global.getString(contentResolver, densityResultKey(densityUser())))
        ?.takeIf { it.boot == densityBoot() }
}.getOrNull()

internal fun userOptions(context: Context, values: Map<String, *>): Options {
    val options = Options.read(values)
    if (!options.on(Option.Density)) return options
    val request = DensityRequest.decode(values[DENSITY_REQUEST] as? String)
    if (request != null && request.user == context.densityUser() &&
        (request.boot == context.densityBoot() || options.on(Option.DensityKeep))) {
        val status = context.densityStatus()
        if (status == null || status.id != request.id || status.active) return options
    }
    return densityKeys.fold(options) { old, option -> old.change(option, 0) }
}

internal data class DensityPlan(val status: DensityStatus, val write: Int? = null)

/** Never restore over a change made outside the module. A ROM may reset its density
 * to the physical value on boot, so recognize that case only for a live saved session. */
internal fun densityPlan(
    previous: DensityStatus?, request: DensityRequest?, boot: Int, physical: Int, effective: Int, options: Options,
): DensityPlan? {
    val ready = DensityStatus(boot, physical)
    if (request == null || request.boot > boot) return if (previous == ready) null else DensityPlan(ready)
    if (previous?.id == request.id && previous.boot == boot) return null
    val now = effective.takeUnless { it == physical } ?: 0
    val active = previous?.takeIf { it.active && it.success }
    val priorTarget = active?.target?.takeUnless { it == physical } ?: 0
    val original = active?.original?.takeUnless { it == physical } ?: 0
    val enabled = options.on(Option.Density)
    val result = ready.copy(id = request.id)
    fun change(target: Int, keep: Boolean, saved: Int) =
        DensityPlan(result.copy(original = saved, target = target, active = keep), target.takeIf { it != now })
    if (request.boot < boot) {
        if (active == null || active.id != request.id ||
            (now != priorTarget && now != original && now != 0)) return DensityPlan(result)
        val keep = enabled && options.on(Option.DensityKeep)
        return change(if (keep) priorTarget else original, keep, original)
    }
    if (!enabled) return if (active != null && now == priorTarget) change(original, false, original)
        else DensityPlan(result)
    val saved = if (active != null && now == priorTarget) original else now
    if (request.action != Option.DensityValue) return change(now, true, saved)
    val desired = options[Option.DensityValue].takeUnless { it == physical } ?: 0
    return change(desired, true, saved)
}
