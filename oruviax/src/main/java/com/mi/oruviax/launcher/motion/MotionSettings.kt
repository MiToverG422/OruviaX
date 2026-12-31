package com.mi.oruviax.launcher.motion

import android.content.SharedPreferences

internal enum class MotionSwitch(val key: String, val initial: Boolean = true) {
    Enabled("launcher_ios_motion", false),
    Bend("launcher_ios_motion_genie"),
    Open("launcher_ios_motion_opening_apps"),
    Close("launcher_ios_motion_closing_apps"),
    Corners("launcher_ios_motion_droplet_corners"),
    Bounce("launcher_ios_motion_bounce"),
    Widgets("launcher_ios_motion_widgets"),
    Wallpaper("launcher_ios_motion_static_wallpaper"),
}

internal enum class MotionAmount(val key: String, val range: IntRange) {
    Bend("launcher_ios_bend", 0..200),
    Open("launcher_ios_open_speed", 50..200),
    Close("launcher_ios_close_speed", 50..200),
    Bounce("launcher_ios_bounce_strength", 0..100),
    Time("launcher_ios_slow_motion", 100..500),
}

/** A captured transition keeps its own timing even if a slider changes mid-flight. */
@ConsistentCopyVisibility
internal data class MotionSettings private constructor(
    private val changed: Set<MotionSwitch>,
    private val amounts: Map<MotionAmount, Int>
) {
    constructor() : this(emptySet(), emptyMap())

    val enabled get() = get(MotionSwitch.Enabled)
    operator fun get(flag: MotionSwitch) = flag.initial != (flag in changed)
    operator fun get(amount: MotionAmount) = amounts[amount] ?: 100
    fun with(flag: MotionSwitch, on: Boolean) =
        copy(changed = if (flag.initial == on) changed - flag else changed + flag)
    fun with(amount: MotionAmount, value: Int): MotionSettings {
        val next = value.coerceIn(amount.range)
        return copy(amounts = if (next == 100) amounts - amount else amounts + (amount to next))
    }

    fun writeChanges(old: MotionSettings, edit: SharedPreferences.Editor): Boolean {
        for (flag in MotionSwitch.entries) if (old[flag] != get(flag)) {
            if (get(flag) == flag.initial) edit.remove(flag.key) else edit.putBoolean(flag.key, get(flag))
        }
        for (amount in MotionAmount.entries) if (old[amount] != get(amount)) {
            if (get(amount) == 100) edit.remove(amount.key) else edit.putInt(amount.key, get(amount))
        }
        return edit.commit()
    }

    companion object {
        fun read(values: Map<String, *>) = MotionSettings(
            MotionSwitch.entries.filterTo(mutableSetOf()) { values[it.key] == !it.initial },
            buildMap {
                for (amount in MotionAmount.entries) {
                    val value = (values[amount.key] as? Int)?.coerceIn(amount.range) ?: continue
                    if (value != 100) put(amount, value)
                }
            }
        )
    }
}
