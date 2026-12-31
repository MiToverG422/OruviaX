package com.mi.oruviax.scopes

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.service.quicksettings.Tile
import com.mi.oruviax.launcher.icons.*
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier

private const val EVENTS = "com.oplus.screenrecorder.common.event."

/** Defer an explicit tile click to the standard unlock flow. Do not alter global keyguard
 * state, projection consent, secure layers or the system's independent stop policy. */
internal fun AppHost.recordingTile() {
    val tile = require("com.oplus.systemui.qs.tiles.ScreenRecorderTile")
    val click = tile.methodsNamed("handleClick").single { it.returnType == UNIT && it.parameterCount == 1 &&
        it.parameterTypes[0].name in listOf("com.android.systemui.animation.Expandable", "android.view.View") }
    val context = tile.slot("mContext")
    val currentState = tile.slot("mState")
    val stateCode = currentState.type.slot("state")
    check(stateCode.type == INT)
    fun idle(owner: Any) = runCatching {
        stateCode.getInt(currentState.get(owner)) == Tile.STATE_INACTIVE
    }.getOrDefault(false)
    val starter = tile.slot("mActivityStarter")
    val afterUnlock = checkNotNull(starter.type.method("postQSRunnableDismissingKeyguard", Runnable::class.java))
    val queued = java.util.concurrent.atomic.AtomicLong()
    around(click) { call ->
        val owner = call.thisObject ?: return@around call.proceed()
        val ctx = context.get(owner) as? Context ?: return@around call.proceed()
        val lock = ctx.getSystemService(KeyguardManager::class.java)
        val token = queued.incrementAndGet()
        // Stopping an existing recording always goes straight to the stock handler.
        if (!enabled(Option.Recording) || lock?.isKeyguardLocked != true || !idle(owner))
            return@around call.proceed()
        val before = android.os.SystemClock.elapsedRealtime()
        val tileRef = WeakReference(owner)
        val source = WeakReference(call.getArg(0))
        val deferred = Runnable {
            val tileObject = tileRef.get() ?: return@Runnable
            if (queued.get() != token || !enabled(Option.Recording) || lock.isKeyguardLocked ||
                android.os.SystemClock.elapsedRealtime() - before > 20_000L || !idle(tileObject)) return@Runnable
            bind("tile after unlock") { click.invoke(tileObject, source.get()) }
        }
        if (runCatching { afterUnlock.invoke(starter.get(owner), deferred) }.isSuccess) null else call.proceed()
    }
}

/** Only the recorder application's own screen-off pause and timeout are optional. A real
 * shutdown, emergency, low storage, user stop and revocation must still reach the recorder. */
internal fun AppHost.recorderEvents() {
    val eventType = require(EVENTS + "RecordEventType")
    check(eventType.isEnum)
    val base = listOf("f", "b", "g", "j").mapNotNull { type(EVENTS + it) }.singleOrNull {
        it.declaredConstructors.any { constructor -> constructor.parameterTypes.singleOrNull() == eventType } &&
            it.declaredFields.count { field -> field.type == eventType } == 1
    } ?: symbols.dex.findMethod {
        matcher { name = "<init>"; paramTypes(eventType.name) }
    }.map { it.className }.distinct().filter { it.startsWith(EVENTS) }.map(::require).single {
        it.declaredFields.count { field -> field.type == eventType } == 1
    }
    val typeField = base.onlyField(eventType)
    val handler = runCatching {
        val callbacks = symbols.find("onEvent SCREEN_OFF_TIME_OUT").filter {
            it.paramTypeNames == listOf(base.name) && it.returnTypeName == "void"
        }
        callbacks.single().getMethodInstance(loader)
    }.getOrNull() ?: run {
        val bus = symbols.dex.findMethod { matcher { paramTypes(base.name); returnType = "void" } }
            .filter { it.className.startsWith(EVENTS) && it.isMethod }
            .map { it.getMethodInstance(loader) }.filter { method ->
                method.declaringClass.declaredFields.any { Map::class.java.isAssignableFrom(it.type) }
            }
        bus.single()
    }
    check(!Modifier.isStatic(handler.modifiers))
    around(handler) { call ->
        if (!enabled(Option.Recording)) return@around call.proceed()
        val event = call.getArg(0) ?: return@around call.proceed()
        when ((typeField.get(event) as? Enum<*>)?.name) {
            "SCREEN_OFF_TIME_OUT" -> null
            "POWER_OFF", "SCREEN_OFF_OR_SHUT_DOWN" -> {
                val action = event.javaClass.declaredFields.singleOrNull {
                    it.type == TEXT && !Modifier.isStatic(it.modifiers)
                }?.apply { isAccessible = true }?.get(event)
                if (action == Intent.ACTION_SCREEN_OFF) null else call.proceed()
            }
            else -> call.proceed()
        }
    }
    deoptimize(handler)
}
