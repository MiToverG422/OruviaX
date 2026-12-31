package com.mi.oruviax.launcher.recents

import android.content.res.Resources
import com.mi.oruviax.launcher.LAUNCHER_PACKAGE
import com.mi.oruviax.launcher.tryDeoptimize
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import kotlin.math.roundToInt

internal const val TASK_RADIUS = "recent_task_view_radius"

internal fun installTaskRadius(api: XposedInterface, loader: ClassLoader, settings: () -> RecentSettings) {
    val base = runCatching {
        loader.loadClass("com.android.launcher3.util.SmoothRoundedProperties")
            .getDeclaredMethod("getTaskViewRadius")
    }.getOrNull()?.takeIf { !Modifier.isStatic(it.modifiers) && it.returnType == Float::class.javaPrimitiveType }
    if (base != null) {
        // Override the base measurement only. The manager applies its own smooth-v2 multiplier
        // for drawing, entering overview and launching a card, including on configuration changes.
        recentHook(api, base) { chain ->
            val dp = settings().customRadius
            if (dp < 0) chain.proceed() else (dp * Resources.getSystem().displayMetrics.density).roundToInt().toFloat()
        }
        val caller = runCatching {
            loader.loadClass("com.android.launcher3.util.SmoothRoundedManager")
                .getDeclaredMethod("getTaskViewRadius")
        }.getOrNull()
        if (caller != null) api.tryDeoptimize(caller)
        return
    }

    // Older versions read dimensions directly. Restrict this fallback to the launcher's
    // own resources in its main process. Other packages can reuse the same numeric IDs.
    val names = arrayOf(TASK_RADIUS, "task_view_radius_20", "task_view_radius_22")
    val cache = WeakHashMap<Resources, IntArray>()
    val pixelSize = Resources::class.java.getDeclaredMethod("getDimensionPixelSize", Integer.TYPE)
    recentHook(api, pixelSize) { chain ->
        val dp = settings().customRadius
        val res = chain.thisObject as? Resources
        val id = chain.getArg(0) as Int
        if (dp < 0 || res == null || id ushr 24 != 0x7f) return@recentHook chain.proceed()
        val match = synchronized(cache) {
            cache.getOrPut(res) {
                IntArray(names.size) { res.getIdentifier(names[it], "dimen", LAUNCHER_PACKAGE) }
            }.contains(id)
        }
        if (match) (dp * res.displayMetrics.density).roundToInt() else chain.proceed()
    }
}
