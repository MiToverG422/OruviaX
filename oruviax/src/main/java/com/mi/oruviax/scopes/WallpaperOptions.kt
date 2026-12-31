package com.mi.oruviax.scopes

import android.database.MatrixCursor
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.os.Build
import com.mi.oruviax.launcher.icons.method
import com.mi.oruviax.launcher.icons.methodsNamed
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

private const val WP = "com.oplus.wallpapers."
private const val VFX = "com.oplus.vfxsdk.naive.coe.engine."

internal fun AppHost.wallpaperOptions() {
    if (name == Hosts.Wallpapers || name == Hosts.ColorEngine) {
        group("wallpaper gyroscope", Option.WallpaperMotion, Option.WallpaperPercent) { motionEngine() }
        if (name == Hosts.ColorEngine) return
        group("3D wallpaper entry", Option.Wallpaper3D) { wallpaperDepth() }
        group("red hour entry", Option.WallpaperRed) { redClockEntry() }
    } else if (!Build.BRAND.equals("OnePlus", ignoreCase = true)) {
        group("red hour clocks", Option.WallpaperRed) { wallpaperClocks() }
    }
}

private fun AppHost.wallpaperDepth() {
    val pkg = WP + "rely.utils."
    val original = type(pkg + "AppFeatureUtil")
    val method = if (original != null) {
        // 17.05.0013 exposes the lazy three-dimensional feature via q0().
        checkNotNull(original.declares("q0", BOOL))
    } else {
        // 17.05.0016 obfuscates the owner and reuses q0 for a different feature.
        val renamed = require(pkg + "l")
        val provider = require(pkg + "l\$v0")
        check(provider.declares("invoke", Boolean::class.javaObjectType) != null)
        check(renamed.getDeclaredField("C").type.name == "kotlin.Lazy")
        checkNotNull(renamed.declares("A0", BOOL))
    }
    check(Modifier.isStatic(method.modifiers))
    constant(method, Option.Wallpaper3D, true)
}

private fun AppHost.redClockEntry() {
    val owner = require(WP + "business.personalize.viewmodel.MoreNewPersonalViewModel")
    val card = owner.methodsNamed("r", "n").singleOrNull { it.parameterCount == 0 && it.returnType == BOOL }
        ?: reflect(symbols.find("oplus_red_one").single { it.className == owner.name }
            .invokes.distinctBy { it.descriptor }.single {
                it.className == owner.name && it.paramCount == 0 && it.returnTypeName == "boolean"
            })
    constant(card, Option.WallpaperRed, true)
    if (Build.BRAND.equals("OnePlus", ignoreCase = true)) return
    for (source in listOf("WallpapersSearchIndexablesProvider", "business.personalize.PersonalSearchIndexProvider")) {
        val provider = type(WP + source) ?: continue
        val add = provider.declares("addRedOneClockItem", UNIT, MatrixCursor::class.java) ?: continue
        val query = provider.method("queryRawData", Array<String>::class.java) ?: continue
        if (query.declaringClass != provider) continue
        // Some regional builds already add the row even when the card is hidden.
        val added = ThreadLocal<Boolean>()
        after(add) { _, _ -> if (added.get() != null) added.set(true) }
        guarded(query, Option.WallpaperRed) { call ->
            added.during(false) {
                val cursor = call.proceed()
                if (cursor is MatrixCursor && added.get() != true) bind("red clock index") {
                    add.invoke(call.thisObject, cursor)
                }
                cursor
            }
        }
        deoptimize(query)
    }
}

/** Sensor callbacks are shared. Copy the event only for engines which loaded a depth mesh. */
private fun AppHost.motionEngine() {
    val engine = require(VFX + "NativeEngine")
    val message = require(VFX + "Message")
    val getName = message.getMethod("getName")
    val handle = java.lang.Long.TYPE
    val send = checkNotNull(engine.declares("nativeSendMessage", UNIT, handle, message))
    val destroy = checkNotNull(engine.declares("nativeDestroyEngine", UNIT, handle))
    val input = checkNotNull(engine.declares("nativeSensorEvent", UNIT, handle, SensorEvent::class.java))
    val copyEvent = SensorEvent::class.java.getDeclaredConstructor(INT).apply { isAccessible = true }
    val fields = SensorEvent::class.java.fields.filter {
        !Modifier.isStatic(it.modifiers) && !Modifier.isFinal(it.modifiers) && it.name != "values"
    }
    val active = ConcurrentHashMap.newKeySet<Long>()
    after(send) { call, _ ->
        val id = call.getArg(0) as? Long ?: return@after
        if (id != 0L) when (getName.invoke(call.getArg(1))) {
            "loadWallpaper3DData", "loadWallpaper3DDataMeshDepth" -> active.add(id)
        }
    }
    around(destroy) { call ->
        (call.getArg(0) as? Long)?.let(active::remove)
        call.proceed()
    }
    check(installed(send, destroy))
    guarded(input, Option.WallpaperMotion) { call ->
        val percent = prefs[Option.WallpaperPercent]
        if (percent == 100 || percent !in 50..200) return@guarded call.proceed()
        val id = call.getArg(0) as? Long ?: return@guarded call.proceed()
        val event = call.getArg(1) as? SensorEvent ?: return@guarded call.proceed()
        if (id !in active || event.sensor?.type != Sensor.TYPE_GYROSCOPE || event.values.size < 3)
            return@guarded call.proceed()
        val copy = runCatching {
            copyEvent.newInstance(event.values.size).also { out ->
                fields.forEach { it.set(out, it.get(event)) }
                event.values.copyInto(out.values)
                val scale = percent / 100f
                for (axis in 0..2) {
                    val value = event.values[axis] * scale
                    if (value.isFinite()) out.values[axis] = value
                }
            }
        }.getOrNull() ?: return@guarded call.proceed()
        call.proceed(arrayOf<Any>(id, copy))
    }
}
