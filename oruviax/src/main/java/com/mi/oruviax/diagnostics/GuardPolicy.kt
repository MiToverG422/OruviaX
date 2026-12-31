package com.mi.oruviax.diagnostics

/** A crash streak is local to one process, user and boot. Elapsed time is immune to wall clock edits. */
internal object GuardPolicy {
    const val LIMIT = 3
    private const val WINDOW = 120_000L

    fun scope(process: String, system: Boolean): String? = when {
        system -> "system"
        process == "com.android.systemui" || process == "com.android.phone" -> process
        process == "com.android.launcher" || process == "com.android.launcher3" ||
            process == "com.oplus.launcher" || process == "com.oneplus.launcher" -> process
        else -> null
    }

    data class State(val boot: String, val crashes: List<Long> = emptyList()) {
        val blocked get() = crashes.size >= LIMIT
        fun record(now: Long): State {
            if (blocked) return this
            return copy(crashes = crashes.filter { it in 0..now && now - it <= WINDOW } + now)
        }
    }

    fun forBoot(previous: State?, boot: String): State =
        previous?.takeIf { it.boot == boot } ?: State(boot)
}
