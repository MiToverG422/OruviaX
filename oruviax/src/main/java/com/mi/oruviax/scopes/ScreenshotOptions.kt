package com.mi.oruviax.scopes

import android.app.Service
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Display
import android.view.SurfaceControl
import com.mi.oruviax.launcher.icons.*
import java.lang.reflect.Method
import java.lang.reflect.Modifier

private const val SCREENSHOT = "com.oplus.screenshot."

/** Enable the OEM power + volume-down handler only at policy initialization. No synthetic
 * input, capture request, permission override or screenshot storage is provided here. */
internal fun AppHost.installAodKeys() {
    val manager = require("com.android.server.policy.OplusAODScreenshotManager")
    val policy = require("com.android.server.policy.PhoneWindowManager")
    val type = require(manager.name + "\$PolicyHandler")
    check(Handler::class.java.isAssignableFrom(type))
    val create = type.getDeclaredConstructor(manager, Looper::class.java).apply { isAccessible = true }
    val init = checkNotNull(manager.declares("init", UNIT, policy, HandlerThread::class.java))
    val supported = manager.slot("mAODScreenshotEnabled")
    val parent = manager.slot("mPWManager")
    val worker = manager.slot("mHandler")
    check(supported.type == BOOL && parent.type == policy && worker.type.isAssignableFrom(type))
    check(listOf(supported, parent, worker).none { Modifier.isStatic(it.modifiers) || Modifier.isFinal(it.modifiers) })
    after(init) { call, _ ->
        val owner = call.thisObject ?: return@after
        val pwm = call.getArg(0) ?: return@after
        val thread = call.getArg(1) as? HandlerThread ?: return@after
        if (supported.getBoolean(owner) || !thread.isAlive) return@after
        val handler = worker.get(owner) ?: create.newInstance(owner, thread.looper ?: return@after)
        val previous = parent.get(owner)
        if (previous != null && previous !== pwm || !type.isInstance(handler)) return@after
        parent.set(owner, pwm)
        worker.set(owner, handler)
        supported.setBoolean(owner, true)
    }
}

internal fun AppHost.screenshot() {
    if (enabled(Option.HideWindows)) bindFeature("exclude floating windows", Option.HideWindows) { excludeWindows() }
    if (enabled(Option.DozeShot)) bindFeature("AOD hardware capture", Option.DozeShot) { hardwareCapture() }
}

private fun AppHost.excludeWindows() {
    val info = require("com.oplus.app.OplusWindowInfo")
    val surface = info.getField("mSurfaceControl")
    val mode = info.getField("windowingMode")
    val kind = info.getField("type")
    val app = info.getField("packageName")
    fun excluded(item: Any?): SurfaceControl? {
        if (!info.isInstance(item)) return null
        val type = kind.getInt(item)
        val pkg = app.get(item) as? String
        val floating = type in 1..1999 && when (mode.getInt(item)) { 2, 5, 100 -> true; else -> false }
        val overlay = type == 2038 && !pkg.isNullOrBlank() && pkg != "android" && pkg != Hosts.Ui &&
            pkg !in Target.Shot.names
        if (!floating && !overlay) return null
        return (surface.get(item) as? SurfaceControl)?.takeIf { it.isValid }
    }
    val utils = type(SCREENSHOT + "common.util.WindowExcludeUtils")
    val collect = utils?.declares("f", Array<SurfaceControl>::class.java, TEXT, List::class.java)
    if (collect != null && Modifier.isStatic(collect.modifiers)) {
        around(collect) { call ->
            val stock = call.proceed()
            if (!enabled(Option.HideWindows) || stock !is Array<*>) return@around stock
            val all = call.getArg(1) as? List<*> ?: return@around stock
            val additional = linkedSetOf<SurfaceControl>()
            for (window in all) {
                val layer = excluded(window) ?: continue
                if (stock.none { it === layer }) additional.add(layer)
            }
            if (additional.isEmpty()) stock else Array(stock.size + additional.size) { index ->
                if (index < stock.size) stock[index] as? SurfaceControl else additional.elementAt(index - stock.size)
            }
        }
        type("k6.e")?.methodsNamed("n")?.forEach(::deoptimize)
        return
    }
    val sender = checkNotNull(require("fl2").declares("o", Bitmap::class.java,
        require("sm2"), INT, List::class.java, Rect::class.java))
    val filters = symbols.data(sender).invokes.filter {
        it.name == "<init>" && it.paramTypeNames == listOf("boolean", "boolean", "boolean", "boolean")
    }.mapNotNull { type(it.className)?.declares("invoke", Any::class.java, Any::class.java) }.distinct()
    val filter = filters.singleOrNull() ?: error("No unique window exclusion filter")
    around(filter) { call ->
        val native = call.proceed()
        if (native == false && enabled(Option.HideWindows) && excluded(call.getArg(0)) != null) true else native
    }
    deoptimize(sender)
}

private class KeyShot(val context: Service, val display: Display, val source: String?) {
    fun eligible(pkg: String) = source == "KeyPress" && context.packageName == pkg &&
        display.displayId == Display.DEFAULT_DISPLAY && (display.state == Display.STATE_DOZE ||
            display.state == Display.STATE_DOZE_SUSPEND)
}

private fun AppHost.hardwareCapture() {
    val named = type(SCREENSHOT + "common.core.ScreenshotRequest")
    if (named != null) {
        val owner = require(SCREENSHOT + "screenshot.task.TaskCapture")
        val start = checkNotNull(owner.declares("e", UNIT, named))
        val active = checkNotNull(require(SCREENSHOT + "common.utils.l").declares("a", BOOL, Context::class.java))
        val service = checkNotNull(named.declares("o", Service::class.java))
        val display = checkNotNull(named.declares("t", Display::class.java))
        val source = checkNotNull(named.declares("V", TEXT))
        captureGate(start, active) { request ->
            KeyShot(service.invoke(request) as Service, display.invoke(request) as Display, source.invoke(request) as? String)
        }
        return
    }
    val request = require("sm2")
    val start = checkNotNull(require(SCREENSHOT + "screenshot.task.b").declares("d", UNIT, request))
    val session = request.slot("a")
    val service = session.type.slot("a")
    check(session.type.name == "er2" && service.type == Service::class.java)
    val updated = request.field("S")?.type == Display::class.java && request.field("m")?.type == TEXT
    val display = request.slot(if (updated) "S" else "T")
    val source = request.slot(if (updated) "m" else "n")
    check(display.type == Display::class.java && source.type == TEXT)
    val test = if (updated) require("vl3").declares("w", BOOL, Context::class.java)
        else require("xl3").declares("K", BOOL, Context::class.java)
    captureGate(start, checkNotNull(test)) { requestObject ->
        KeyShot(service.get(session.get(requestObject)) as Service, display.get(requestObject) as Display,
            source.get(requestObject) as? String)
    }
}

private fun AppHost.captureGate(start: Method, checkScreen: Method, read: (Any) -> KeyShot) {
    check(Modifier.isStatic(checkScreen.modifiers) && !Modifier.isStatic(start.modifiers))
    val pressed = ThreadLocal<KeyShot>()
    around(checkScreen) { call ->
        val on = call.proceed()
        val shot = pressed.get()
        if (on == false && shot != null && shot.context === call.getArg(0) &&
            enabled(Option.DozeShot) && shot.eligible(name)) true else on
    }
    around(start) { call ->
        val previous = pressed.get()
        val selected = if (enabled(Option.DozeShot)) runCatching {
            read(checkNotNull(call.getArg(0))).takeIf { it.eligible(name) }
        }.getOrNull() else null
        if (selected == null) pressed.remove() else pressed.set(selected)
        try { call.proceed() } finally { if (previous == null) pressed.remove() else pressed.set(previous) }
    }
    deoptimize(start)
}
