package com.mi.oruviax.diagnostics

/** Only a successful hook registration counts as a match. No per-call logging. */
internal object FeatureProbe {
    private class Attempt {
        var installed = false
        var failed = false
    }

    private val active = ThreadLocal<Attempt>()
    private val emitted = mutableSetOf<Pair<String, String>>()

    fun installed() { active.get()?.installed = true }

    fun rolledBack() {
        active.get()?.let { it.installed = false; it.failed = true }
    }

    fun failed(error: Throwable) {
        val attempt = active.get() ?: return
        if (error !is ClassNotFoundException && error !is NoSuchMethodException &&
            error !is NoSuchFieldException && error !is NoSuchElementException &&
            error !is IllegalStateException) attempt.failed = true
    }

    fun record(vararg keys: String, install: () -> Unit) {
        val previous = active.get()
        val attempt = Attempt()
        active.set(attempt)
        try {
            install()
        } catch (error: Throwable) {
            failed(error)
            throw error
        } finally {
            if (previous == null) active.remove() else active.set(previous)
            val state = when {
                attempt.installed -> "bound"
                attempt.failed -> "failed"
                else -> "unmatched"
            }
            for (key in keys) runCatching {
                if (synchronized(emitted) { (key to "bound") !in emitted && emitted.add(key to state) })
                    DiagnosticData.event("feature_init", key, state)
            }.getOrNull()
        }
    }
}
