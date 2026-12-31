package com.mi.oruviax.launcher

import android.util.Log
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Executable
import java.util.concurrent.ConcurrentHashMap

// Optional launcher callbacks can run on every frame. Report each failed operation
// once per process, without interrupting the host or the remaining cleanup steps.
private val reported = ConcurrentHashMap.newKeySet<String>()

internal fun reportLauncherFailure(operation: String, cause: Throwable? = null) {
    if (reported.add(operation)) Log.w("OruviaX-Launcher", "Could not $operation", cause)
}

internal inline fun tryLauncherAction(operation: String, action: () -> Unit) {
    runCatching(action).onFailure { reportLauncherFailure(operation, it) }
}

internal fun XposedInterface.tryDeoptimize(member: Executable) {
    val result = runCatching { deoptimize(member) }
    if (!result.getOrDefault(false)) {
        reportLauncherFailure("deoptimize ${member.declaringClass.name}.${member.name}", result.exceptionOrNull())
    }
}
