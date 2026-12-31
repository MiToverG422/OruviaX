package com.mi.oruviax.launcher.recents

import android.content.SharedPreferences

private val packageName = Regex("[a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z][a-zA-Z0-9_]*)*")
internal fun validRecentPackage(value: String) =
    value.length in 1..255 && ('.' in value || value == "android") && packageName.matches(value)

private const val HIDE = "launcher_hide_recent_apps_enabled"
private const val PACKAGES = "launcher_hide_recent_apps_packages"
private const val SIMPLIFY = "launcher_simplify_swipe_top"
private const val WIDTH = "launcher_swipe_float_width"
private const val MEMORY = "launcher_recent_memory"
private const val FOCUS = "launcher_disable_previous_task_auto_focus"
private const val DETAILS = "launcher_recent_icon_app_details"
private const val OLD_CLEAR = "launcher_old_clear_button"
private const val HIDE_CLEAR = "launcher_hide_clear_button"
private const val RADIUS = "recent_task_radius_enabled"
private const val SIZE = "recent_task_radius_dp"

internal data class RecentSettings(
    val hideApps: Boolean = false,
    val packages: Set<String> = emptySet(),
    val simplify: Boolean = false,
    val width: Int = 100,
    val memory: Boolean = false,
    val disableAutoFocus: Boolean = false,
    val iconDetails: Boolean = false,
    val oldClear: Boolean = false,
    val hideClear: Boolean = false,
    val radiusEnabled: Boolean = false,
    val radiusDp: Int = -1,
) {
    val hidden get() = if (hideApps) packages else emptySet()
    val customRadius get() = if (radiusEnabled) radiusDp else -1

    companion object {
        fun read(values: Map<String, *>) = RecentSettings(
            hideApps = values[HIDE] == true,
            packages = (values[PACKAGES] as? Set<*>)?.filterIsInstance<String>()
                ?.filterTo(linkedSetOf(), ::validRecentPackage).orEmpty(),
            simplify = values[SIMPLIFY] == true,
            width = (values[WIDTH] as? Int)?.coerceIn(50, 100) ?: 100,
            memory = values[MEMORY] == true,
            disableAutoFocus = values[FOCUS] == true,
            iconDetails = values[DETAILS] == true,
            oldClear = values[OLD_CLEAR] == true,
            hideClear = values[HIDE_CLEAR] == true,
            radiusEnabled = values[RADIUS] == true,
            radiusDp = (values[SIZE] as? Int)?.takeIf { it in 0..260 } ?: -1,
        )
    }

    // Write one delta to the module's private group. Keep the selection and sliders when disabled.
    fun writeChanges(previous: RecentSettings, editor: SharedPreferences.Editor): Boolean {
        fun flag(key: String, old: Boolean, new: Boolean) {
            if (old != new) {
                if (new) editor.putBoolean(key, true) else editor.remove(key)
            }
        }
        flag(HIDE, previous.hideApps, hideApps)
        if (packages != previous.packages) {
            if (packages.isEmpty()) editor.remove(PACKAGES) else editor.putStringSet(PACKAGES, packages.toSet())
        }
        flag(SIMPLIFY, previous.simplify, simplify)
        if (width != previous.width) {
            if (width == 100) editor.remove(WIDTH) else editor.putInt(WIDTH, width.coerceIn(50, 100))
        }
        flag(MEMORY, previous.memory, memory)
        flag(FOCUS, previous.disableAutoFocus, disableAutoFocus)
        flag(DETAILS, previous.iconDetails, iconDetails)
        flag(OLD_CLEAR, previous.oldClear, oldClear)
        flag(HIDE_CLEAR, previous.hideClear, hideClear)
        flag(RADIUS, previous.radiusEnabled, radiusEnabled)
        if (radiusDp != previous.radiusDp) {
            if (radiusDp == -1) editor.remove(SIZE) else editor.putInt(SIZE, radiusDp.coerceIn(0, 260))
        }
        return editor.commit()
    }
}
